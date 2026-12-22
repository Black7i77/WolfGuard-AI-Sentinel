package main

import (
	"context"
	"errors"
	"golang.org/x/sys/unix"
	"net"
	"strings"
	"testing"
)

func TestReasons(t *testing.T) {
	for err, want := range map[error]int{unix.ENETUNREACH: noRoute, unix.ECONNREFUSED: refused, context.DeadlineExceeded: timedOut, unix.EPERM: denied, unix.EMFILE: capacity, errors.New("x"): unknown} {
		if classify(&net.OpError{Op: "dial", Err: err}) != want {
			t.Fatal(err)
		}
	}
	e := &engine{ctx: context.Background()}
	e.problem("udp", "[2001:db8::1]:443", localSetup)
	e.problem("tcp", "192.0.2.99:23", timedOut)
	s := e.stats()
	if strings.Contains(s, "2001:") || strings.Contains(s, "192.0.") || !strings.Contains(s, "UDP   IPv4 0   /   IPv6 1") || !strings.HasPrefix(s, "0,0,2\n\t") {
		t.Fatal(s)
	}
}
func TestRetry(t *testing.T) {
	count := 0
	e := &engine{ctx: context.Background(), dial: func(context.Context, string, string) (net.Conn, error) {
		count++
		if count == 2 {
			a, b := net.Pipe()
			b.Close()
			return a, nil
		}
		return nil, unix.ENETDOWN
	}}
	c, err := e.connect("tcp", "192.0.2.99:80")
	if err != nil {
		t.Fatal(err)
	}
	c.Close()
	e.connect("tcp", "192.0.2.99:80")
	if count != 3 || e.failed.Load() != 1 || e.health.recovered != 1 || e.health.attempts != 1 {
		t.Fatal(e.stats())
	}
}
func TestNoRetry(t *testing.T) {
	count := 0
	e := &engine{ctx: context.Background(), dial: func(context.Context, string, string) (net.Conn, error) { count++; return nil, unix.ECONNREFUSED }}
	e.connect("tcp", "192.0.2.99:80")
	if count != 1 || e.health.reasons[refused] != 1 || e.health.attempts != 0 {
		t.Fatal(e.stats())
	}
	ctx, cancel := context.WithCancel(context.Background())
	cancel()
	e.ctx = ctx
	e.problem("tcp", "192.0.2.99:80", unknown)
	if e.failed.Load() != 1 {
		t.Fatal(e.stats())
	}
}
