package main

import (
	"context"
	"errors"
	"fmt"
	"net"
	"strings"
	"time"

	"golang.org/x/sys/unix"
)

// Held under engine.mu. Only fixed labels and aggregate counts reach the UI.
type health struct {
	reasons             [7]uint64
	families            [4]uint64
	attempts, recovered uint64
	latest              string
	nextRetry           time.Time
}

const (
	noRoute = iota
	refused
	timedOut
	denied
	capacity
	localSetup
	unknown
)

var names = [...]string{"Network unreachable", "Connection refused", "Timed out", "Access denied", "Resource limit", "Local VPN setup", "Other socket error"}

func classify(err error) int {
	var n net.Error
	switch {
	case errors.Is(err, unix.ENETUNREACH), errors.Is(err, unix.ENETDOWN), errors.Is(err, unix.EHOSTUNREACH), errors.Is(err, unix.EADDRNOTAVAIL):
		return noRoute
	case errors.Is(err, unix.ECONNREFUSED):
		return refused
	case errors.Is(err, context.DeadlineExceeded), errors.As(err, &n) && n.Timeout():
		return timedOut
	case errors.Is(err, unix.EACCES), errors.Is(err, unix.EPERM):
		return denied
	case errors.Is(err, unix.ENOBUFS), errors.Is(err, unix.EMFILE), errors.Is(err, unix.ENFILE):
		return capacity
	default:
		return unknown
	}
}
func (e *engine) problem(proto, dest string, kind int) {
	e.mu.Lock()
	defer e.mu.Unlock()
	if e.ctx.Err() != nil {
		return
	}
	i := 0
	if proto == "udp" {
		i = 2
	}
	if strings.HasPrefix(dest, "[") {
		i++
	}
	e.health.families[i]++
	e.health.reasons[kind]++
	e.failed.Add(1)
	e.health.latest = time.Now().Format("15:04:05") + "   " + []string{"TCP v4", "TCP v6", "UDP v4", "UDP v6"}[i] + "   " + names[kind]
}

// Only retry a failed socket setup, never a payload or a denied rule.
// Bound retries across all flows during outages. Allow time for a route change.
func (e *engine) connect(proto, dest string) (net.Conn, error) {
	c, err := e.dial(e.ctx, proto, dest)
	if err == nil {
		return c, nil
	}
	if errors.Is(err, unix.ENETUNREACH) || errors.Is(err, unix.ENETDOWN) || errors.Is(err, unix.EADDRNOTAVAIL) {
		e.mu.Lock()
		now := time.Now()
		retry := now.After(e.health.nextRetry)
		if retry {
			e.health.nextRetry = now.Add(2 * time.Second)
		}
		e.mu.Unlock()
		if retry {
			select {
			case <-e.ctx.Done():
				return nil, e.ctx.Err()
			case <-time.After(400 * time.Millisecond):
			}
			e.mu.Lock()
			e.health.attempts++
			e.mu.Unlock()
			c, err = e.dial(e.ctx, proto, dest)
			if err == nil {
				e.mu.Lock()
				e.health.recovered++
				e.mu.Unlock()
				return c, nil
			}
		}
	}
	e.problem(proto, dest, classify(err))
	return nil, err
}
func (h *health) report() string {
	var b strings.Builder
	top := -1
	for i, n := range h.reasons {
		if n > 0 {
			fmt.Fprintf(&b, "%s   %d\n", names[i], n)
			if top < 0 || n > h.reasons[top] {
				top = i
			}
		}
	}
	if top < 0 {
		b.WriteString("No setup failures recorded.\n")
	} else {
		fmt.Fprintf(&b, "\nTCP   IPv4 %d   /   IPv6 %d\nUDP   IPv4 %d   /   IPv6 %d\n\nLast failure\n%s\n", h.families[0], h.families[1], h.families[2], h.families[3], h.latest)
	}
	fmt.Fprintf(&b, "\nRoute retries   %d\nSockets recovered   %d\n", h.attempts, h.recovered)
	if top >= 0 {
		tips := [...]string{"Try the same app on Wi-Fi and mobile data. Check which IP family fails most.", "The destination refused a connection. Check whether the service is available.", "Check signal strength and compare with the firewall off.", "Check Android network restrictions and VPN settings.", "Stop and restart the firewall to release sessions.", "Android or the local relay could not set up a flow. Try restarting Sentinel.", "Compare the affected app with Sentinel on and off."}
		b.WriteString("\n" + tips[top])
	}
	return b.String()
}
