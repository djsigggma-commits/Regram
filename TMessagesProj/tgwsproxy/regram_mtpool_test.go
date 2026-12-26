package main

import (
	"bufio"
	"context"
	"net"
	"testing"
	"time"
)

func TestRegramPoolBoundAndStop(t *testing.T) {
	var p mtPool
	key := mtPoolKey{host: "test.example", path: "/apiws"}
	started := make(chan struct{}, 10)
	stopped := make(chan struct{}, 10)
	dial := func(ctx context.Context) (mtProtoFrameSocket, error) {
		started <- struct{}{}
		<-ctx.Done()
		stopped <- struct{}{}
		return nil, ctx.Err()
	}
	p.reset(1, 0)
	p.prepare(1, key, dial)
	p.reset(2, 4)
	p.prepare(1, key, dial)
	for i := 0; i < 8; i++ {
		p.prepare(2, key, dial)
	}
	for i := 0; i < 4; i++ {
		select {
		case <-started:
		case <-time.After(time.Second):
			t.Fatal("missing dial")
		}
	}
	p.reset(3, 0)
	for i := 0; i < 4; i++ {
		select {
		case <-stopped:
		case <-time.After(time.Second):
			t.Fatal("reset did not cancel spare")
		}
	}
	if len(started) != 0 {
		t.Fatal("capacity exceeded")
	}
}

func TestRegramPoolSingleUseAndIsolation(t *testing.T) {
	var p mtPool
	p.reset(1, 4)
	defer p.reset(0, 0)
	key := mtPoolKey{host: "test.example", path: "/apiws"}
	a, b := net.Pipe()
	defer a.Close()
	defer b.Close()
	ws := &RawWebSocket{conn: a, bufReader: bufio.NewReader(a)}
	p.prepare(1, key, func(ctx context.Context) (mtProtoFrameSocket, error) { return ws, nil })
	until := time.Now().Add(time.Second)
	for {
		p.Lock()
		ready := false
		for slot := range p.entries {
			ready = slot.ws != nil
		}
		p.Unlock()
		if ready {
			break
		}
		if time.Now().After(until) {
			t.Fatal("socket was not queued")
		}
		time.Sleep(time.Millisecond)
	}
	other := key
	other.plain = true
	if p.take(2, key) != nil || p.take(1, other) != nil || p.take(1, key) != ws || p.take(1, key) != nil {
		t.Fatal("socket crossed a transport, policy or session boundary")
	}
}

func TestRegramPolicyOptions(t *testing.T) {
	ips, settings, err := parseRuntimeConfig("2:149.154.167.51,@route_order=cf_worker_ws|cf_proxy_ws|tcp_fallback,@route_worker_ws=1,@route_cf_proxy_ws=1,@route_tcp_fallback=1,@worker_domain=test.workers.dev,@worker_transport=legacy_websocket,@cf_manual_domains=x.example|y.example,@mtproto_pool=6")
	if err != nil || ips[2] != "149.154.167.51" || settings.MtProtoPoolSize != 6 || !settings.Worker.Enabled || settings.Worker.Transport != workerTransportLegacyWebSocket || len(settings.CFManualDomains) != 2 || settings.AllowDirect {
		t.Fatal("incorrect policy", settings, err)
	}
	if _, invalid, _ := parseRuntimeConfig("@mtproto_pool=99"); invalid.MtProtoPoolSize != 0 {
		t.Fatal("unsafe limit")
	}
}
