package mtproxyfrontend

import (
	"context"
	"net"
	"strconv"
	"testing"
	"time"
)

type issue126WaitingConnector struct{}

func (issue126WaitingConnector) Capability() OutboundCapability {
	return OutboundCapability{Status: "READY", SelectedBackend: "awg_warp"}
}

func (issue126WaitingConnector) Connect(context.Context, OutboundRequest) (net.Conn, OutboundResult) {
	return nil, OutboundResult{Reason: "unexpected_connect"}
}

// A failing listener tells the test when the watchdog has begun its retry delay.
type failedListener struct {
	net.Listener
	retrying chan struct{}
}

func (l *failedListener) Accept() (net.Conn, error) { return nil, net.ErrClosed }
func (l *failedListener) Close() error {
	close(l.retrying)
	return nil
}

func TestRegramCancelledWatchdogCannotFailNewListener(t *testing.T) {
	r := NewRuntime(nil)
	old, cancel := context.WithCancel(context.Background())
	defer cancel()
	listener := &failedListener{retrying: make(chan struct{})}
	finished := make(chan struct{})
	go func() {
		r.acceptLoop(old, listener, Config{Host: "127.0.0.1"})
		close(finished)
	}()
	select {
	case <-listener.retrying:
	case <-time.After(time.Second):
		t.Fatal("watchdog not started")
	}
	cfg := Config{Host: "127.0.0.1", Port: reservePort(t), Secret: testSecret}
	if result := r.Start(cfg); result.Err != nil {
		t.Fatal(result.Err)
	}
	defer r.Stop()
	cancel()
	select {
	case <-finished:
	case <-time.After(time.Second):
		t.Fatal("watchdog did not exit")
	}
	if status := r.Status(); status.Status != StatusListeningLocalOnly || status.LastError != "" {
		t.Fatalf("stale watchdog changed status: %v", status.Status)
	}
	cfg.Secret = "bad"
	if result := r.Start(cfg); result.Err == nil || r.Status().Status != StatusListeningLocalOnly {
		t.Fatal("rejected start corrupted the current listener")
	}
}

func TestFrontendStopClosesPendingHandshakeAndRejectsLateState(t *testing.T) {
	port := reservePort(t)
	runtime := NewRuntime(nil, issue126WaitingConnector{})
	config := Config{Host: "127.0.0.1", Port: port, Secret: testSecret}
	if result := runtime.Start(config); result.Err != nil {
		t.Fatalf("initial start: %v", result.Err)
	}
	defer func() { _ = runtime.Stop() }()

	client, err := net.Dial("tcp", net.JoinHostPort(config.Host, strconv.Itoa(port)))
	if err != nil {
		t.Fatalf("connect pending handshake: %v", err)
	}
	defer client.Close()
	runtime.mu.Lock()
	oldRun := runtime.runCtx
	runtime.mu.Unlock()

	deadline := time.Now().Add(time.Second)
	for runtime.Status().ActiveConnections == 0 && time.Now().Before(deadline) {
		time.Sleep(5 * time.Millisecond)
	}
	if runtime.Status().ActiveConnections != 1 {
		t.Fatal("pending frontend handshake was not accepted")
	}
	if err := runtime.Stop(); err != nil {
		t.Fatal(err)
	}
	_ = client.SetReadDeadline(time.Now().Add(time.Second))
	if _, err := client.Read(make([]byte, 1)); err == nil {
		t.Fatal("stopped frontend kept pending client connected")
	}

	if result := runtime.Start(config); result.Err != nil {
		t.Fatalf("restart with new route policy: %v", result.Err)
	}
	runtime.updateRouteTruthFor(oldRun, OutboundResult{
		SelectedBackend: "cf_proxy_ws",
		Reason: "tls_handshake_timeout",
	})
	if got := runtime.Status(); got.RouteReason != "awaiting_connection" ||
		got.SelectedBackend != "awg_warp" || got.ActiveConnections != 0 {
		t.Fatalf("old session contaminated new frontend: %+v", got)
	}
}
