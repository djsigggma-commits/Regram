// re:gram: the original SOCKS WS pool is not used by the MTProto frontend.
package main

import (
	"context"
	"sync"
	"time"
)

// Only unused sockets, never a stream that carried a Telegram handshake. Bound
// BOTH pending dials and idle sockets across DCs. No periodic background refill.
type mtPoolKey struct {
	ip, host, path string
	plain          bool
}

type mtSpare struct {
	key mtPoolKey
	ws  *RawWebSocket
	ttl *time.Timer
}

type mtPool struct {
	sync.Mutex
	generation uint64
	limit      int
	cancel     context.CancelFunc
	ctx        context.Context
	entries    map[*mtSpare]bool
}

var mtIdle mtPool

func (p *mtPool) reset(generation uint64, size int) {
	p.Lock()
	defer p.Unlock()
	if p.cancel != nil {
		p.cancel()
	}
	for slot := range p.entries {
		if slot.ws != nil {
			slot.ttl.Stop()
			go slot.ws.Close()
		}
	}
	p.generation, p.limit = generation, size
	p.entries, p.ctx, p.cancel = nil, nil, nil
	if size > 0 {
		p.entries = make(map[*mtSpare]bool, size)
		p.ctx, p.cancel = context.WithCancel(context.Background())
	}
}

func (p *mtPool) take(generation uint64, key mtPoolKey) mtProtoFrameSocket {
	p.Lock()
	if generation == p.generation {
		for slot := range p.entries {
			if slot.key == key && slot.ws != nil {
				delete(p.entries, slot)
				slot.ttl.Stop()
				p.Unlock()
				if workerWebSocketReusable(slot.ws) {
					return slot.ws
				}
				go slot.ws.Close()
				return nil
			}
		}
	}
	p.Unlock()
	return nil
}

func (p *mtPool) expire(slot *mtSpare) {
	p.Lock()
	owned := p.entries[slot]
	delete(p.entries, slot)
	p.Unlock()
	if owned {
		slot.ws.Close()
	}
}

// Grow by at most one spare per successful foreground connection.
func (p *mtPool) prepare(generation uint64, key mtPoolKey, dial func(context.Context) (mtProtoFrameSocket, error)) {
	p.Lock()
	defer p.Unlock()
	if generation != p.generation || len(p.entries) >= p.limit {
		return
	}
	slot := &mtSpare{key: key}
	p.entries[slot] = true
	ctx, cancel := context.WithTimeout(p.ctx, 12*time.Second)
	go func() {
		defer cancel()
		socket, err := dial(ctx)
		ws, ok := socket.(*RawWebSocket)
		p.Lock()
		defer p.Unlock()
		if err != nil || ctx.Err() != nil || !p.entries[slot] || ws == nil {
			delete(p.entries, slot)
			if ws != nil {
				go ws.Close()
			} else if !ok && socket != nil {
				go socket.Close()
			}
			return
		}
		slot.ws = ws
		slot.ttl = time.AfterFunc(30*time.Second, func() { p.expire(slot) })
	}()
}
