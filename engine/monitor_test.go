package main

import (
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"strings"
	"testing"
)

func TestMonitor(t *testing.T) {
	e, _, calls := testTunnel(t, "tcp/23")
	id := stack.TransportEndpointID{LocalAddress: tcpip.AddrFrom4([4]byte{192, 0, 2, 10}), LocalPort: 443, RemoteAddress: tcpip.AddrFrom4([4]byte{10, 93, 0, 1}), RemotePort: 52000}
	ip := "192.0.2.10"
	e.observe("tcp", id, ip, "Attempt")
	if strings.Contains(e.inspect(""), ip) {
		t.Fatal("not opted in")
	}
	e.inspect("start")
	for i := 0; i < 40; i++ {
		e.observe("tcp", id, ip, "Attempt")
	}
	if strings.Count(e.inspect(""), "|Attempt") != 32 {
		t.Fatal("history")
	}
	e.inspect("+" + ip)
	if _, ok := e.accept("tcp", id); ok {
		t.Fatal("tcp block")
	}
	if _, ok := e.accept("udp", id); ok {
		t.Fatal("udp block")
	}
	if !strings.Contains(e.inspect(""), "IP block") || strings.Contains(e.stats(), ip) || calls.Load() != 0 {
		t.Fatal("privacy or routing")
	}
	if strings.Contains(e.inspect("stop"), "|") || !e.banned(ip) {
		t.Fatal("clear")
	}
	e.inspect("-" + ip)
	if _, ok := e.accept("tcp", id); !ok {
		t.Fatal("unblock")
	}
	<-e.slots
	if strings.Contains(e.inspect(""), ip) {
		t.Fatal("retained address")
	}
}
func TestQuestions(t *testing.T) {
	b := append([]byte{1, 2, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0}, []byte("\x07example\x03org\x00\x00\x01\x00\x01")...)
	if question(b) != "example.org" {
		t.Fatal(question(b))
	}
	for i := 0; i < len(b); i++ {
		if question(b[:i]) != "" {
			t.Fatal("truncated")
		}
	}
	for _, i := range []int{2, 12, 13, 17, 24} {
		d := append([]byte(nil), b...)
		d[i] = 255
		if question(d) != "" {
			t.Fatal("invalid", i)
		}
	}
}
