package main

import (
	"golang.org/x/sys/unix"
	"testing"
	"time"
)

func TestRepeatedStopAndRestart(t *testing.T) {
	for i := 0; i < 30; i++ {
		fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_DGRAM|unix.SOCK_NONBLOCK, 0)
		if err != nil {
			t.Fatal(err)
		}
		policy := "drop"
		if i%2 == 0 {
			policy = "tcp/21,tcp/23,tcp/445,tcp/3389,udp/3389"
		}
		e, err := start(fds[0], policy)
		unix.Close(fds[0])
		if err != nil {
			t.Fatal(err)
		}
		if policy != "drop" && len(e.denied) != 5 {
			t.Fatal("lost rules")
		}
		e.inspect("start")
		e.inspect("+192.0.2.1")
		if _, err = unix.Write(fds[1], []byte{0}); err != nil {
			t.Fatal(err)
		}
		done := make(chan struct{})
		go func() { e.stop(); close(done) }()
		select {
		case <-done:
		case <-time.After(2 * time.Second):
			t.Fatal("shutdown timed out")
		}
		if e.ctx.Err() == nil {
			t.Fatal("context still active")
		}
		if _, err = e.file.Read(make([]byte, 1)); err == nil {
			t.Fatal("tunnel open")
		}
		unix.Close(fds[1])
	}
}

func TestRuleCheck(t *testing.T) {
	const rules = "tcp/21,tcp/23,tcp/445,tcp/3389,udp/3389"
	e, _, calls := testTunnel(t, rules)
	if !e.check(rules) || e.check("tcp/21,tcp/23,tcp/445,tcp/3389,udp/443") || e.check("") || e.check("tcp/21") {
		t.Fatal("rule mismatch")
	}
	if e.blocked.Load() != 0 || calls.Load() != 0 {
		t.Fatal("changed live session")
	}
	d, _, _ := testTunnel(t, "drop")
	if d.check(rules) {
		t.Fatal("checked wrong mode")
	}
}
