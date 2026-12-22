package main

import (
	"fmt"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"net/netip"
	"strings"
	"sync/atomic"
	"time"
)

type monitor struct {
	up, down atomic.Uint64
	live     atomic.Bool
	rows     []string
	bans     map[string]bool
	serial   uint64
}

func (e *engine) observe(proto string, id stack.TransportEndpointID, host, status string) {
	if !e.mon.live.Load() {
		return
	}
	e.mu.Lock()
	defer e.mu.Unlock()
	if !e.mon.live.Load() {
		return
	}
	m := &e.mon
	m.serial++
	line := fmt.Sprintf("%d|%d|%s|%s|%d|%s|%d|%s", m.serial, time.Now().UnixMilli(), proto, host, id.LocalPort, id.RemoteAddress.String(), id.RemotePort, status)
	m.rows = append([]string{line}, m.rows...)
	if len(m.rows) > 32 {
		m.rows = m.rows[:32]
	}
}
func (e *engine) banned(ip string) bool {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.mon.bans[ip]
}
func (e *engine) inspect(command string) string {
	e.mu.Lock()
	defer e.mu.Unlock()
	m := &e.mon
	switch command {
	case "start":
		m.live.Store(true)
	case "stop":
		m.live.Store(false)
		m.rows = nil
	case "clear":
		m.rows = nil
	default:
		if len(command) > 1 {
			ip, err := netip.ParseAddr(command[1:])
			if err == nil && ip.IsGlobalUnicast() && ip.Zone() == "" {
				if command[0] == '+' && len(m.bans) < 64 {
					if m.bans == nil {
						m.bans = map[string]bool{}
					}
					m.bans[ip.String()] = true
				}
				if command[0] == '-' {
					delete(m.bans, ip.String())
				}
			}
		}
	}
	var banned []string
	for ip := range m.bans {
		banned = append(banned, ip)
	}
	return fmt.Sprintf("%d,%d,%d,%d,%d,%t,%s\n%s", m.up.Load(), m.down.Load(), e.failed.Load(), e.blocked.Load(), e.passed.Load(), m.live.Load(), strings.Join(banned, ";"), strings.Join(m.rows, "\n"))
}

// Accept a single standard, uncompressed question. Drop arbitrary data, never log wire bytes.
func question(b []byte) string {
	if len(b) < 17 || b[2]&0xf8 != 0 || b[4] != 0 || b[5] != 1 {
		return ""
	}
	var labels []string
	for i := 12; i < len(b) && i < 267; {
		n := int(b[i])
		i++
		if n == 0 {
			if i+4 > len(b) || b[i+2] != 0 || b[i+3] != 1 {
				return ""
			}
			return strings.Join(labels, ".")
		}
		if n > 63 || i+n > len(b) || i+n > 266 {
			return ""
		}
		for _, c := range b[i : i+n] {
			if !(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-' || c == '_') {
				return ""
			}
		}
		labels = append(labels, string(b[i:i+n]))
		i += n
	}
	return ""
}
