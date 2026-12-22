package main

import (
	"net"
	"strconv"
	"strings"

	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
)

// Compare saved selections to a copy of the active engine policy. No dial,
// change to session counters, real traffic or access to the user's payloads.
func (e *engine) check(expected string) bool {
	if e == nil || e.ctx.Err() != nil || e.iface == nil || expected == "" {
		return false
	}
	keys := strings.Split(expected, ",")
	if len(keys) != len(e.denied) {
		return false
	}
	isolated := &engine{denied: e.denied, slots: make(chan struct{}, 1)}
	for _, key := range keys {
		proto, num, ok := strings.Cut(key, "/")
		n, err := strconv.ParseUint(num, 10, 16)
		if !ok || err != nil || n == 0 || (proto != "udp" && proto != "tcp") {
			return false
		}
		for _, host := range []net.IP{net.ParseIP("192.0.2.10").To4(), net.ParseIP("2001:db8::10")} {
			id := stack.TransportEndpointID{LocalAddress: tcpip.AddrFromSlice(host), LocalPort: uint16(n)}
			if _, pass := isolated.accept(proto, id); pass {
				return false
			}
		}
	}
	return isolated.blocked.Load() == uint64(2*len(keys))
}
