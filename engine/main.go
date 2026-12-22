package main

import (
	"context"
	"fmt"
	"io"
	"net"
	"net/netip"
	"os"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"golang.org/x/sys/unix"
	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv6"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
	"gvisor.dev/gvisor/pkg/waiter"
)

type engine struct {
	mon                     monitor
	health                  health
	ctx                     context.Context
	cancel                  context.CancelFunc
	file                    *os.File
	iface                   *channel.Endpoint
	stack                   *stack.Stack
	denied                  map[string]bool
	slots                   chan struct{}
	passed, blocked, failed atomic.Uint64
	mu                      sync.Mutex
	events                  []string
	dial                    func(context.Context, string, string) (net.Conn, error)
}

func (e *engine) block(reason string) {
	e.blocked.Add(1)
	e.mu.Lock()
	defer e.mu.Unlock()
	entry := time.Now().Format("15:04:05") + "   " + reason
	if len(e.events) > 0 && entry == e.events[0] {
		return
	}
	e.events = append([]string{entry}, e.events...)
	if len(e.events) > 6 {
		e.events = e.events[:6]
	}
}
func (e *engine) stats() string {
	e.mu.Lock()
	defer e.mu.Unlock()
	return fmt.Sprintf("%d,%d,%d\n%s", e.passed.Load(), e.blocked.Load(), e.failed.Load(), strings.Join(e.events, "\n")) + "\t" + e.health.report()
}
func (e *engine) accept(proto string, id stack.TransportEndpointID) (string, bool) {
	ip, ok := netip.AddrFromSlice(id.LocalAddress.AsSlice())
	ip = ip.Unmap()
	port := strconv.Itoa(int(id.LocalPort))
	key := proto + "/" + port
	if e.banned(ip.String()) {
		e.observe(proto, id, ip.String(), "IP block")
		e.block(strings.ToUpper(proto) + "  " + port + "   IP rule")
		return "", false
	}
	if e.denied[key] {
		e.observe(proto, id, ip.String(), "Port block")
		e.block(strings.ToUpper(proto) + "  " + port + "   Port rule")
		return "", false
	}
	if !ok || !ip.IsGlobalUnicast() || id.LocalPort == 0 {
		e.block(strings.ToUpper(proto) + "  " + port + "   Local scope")
		return "", false
	}
	select {
	case e.slots <- struct{}{}:
		e.observe(proto, id, ip.String(), "Attempt")
		return net.JoinHostPort(ip.String(), port), true
	default:
		e.block("Session limit")
		return "", false
	}
}
func (e *engine) tcpFlow(r *tcp.ForwarderRequest) {
	dest, ok := e.accept("tcp", r.ID())
	if !ok {
		r.Complete(true)
		return
	}
	defer func() { <-e.slots }()
	remote, err := e.connect("tcp", dest)
	if err != nil {

		r.Complete(true)
		return
	}
	defer remote.Close()
	var wq waiter.Queue
	ep, problem := r.CreateEndpoint(&wq)
	if problem != nil {
		e.problem("tcp", dest, localSetup)
		r.Complete(true)
		return
	}
	r.Complete(false)
	local := gonet.NewTCPConn(&wq, ep)
	defer local.Close()
	e.passed.Add(1)
	cancel := context.AfterFunc(e.ctx, func() { remote.Close(); local.Close() })
	defer cancel()
	done := make(chan struct{}, 2)
	pipe := func(dst, src net.Conn) {
		_, err := io.Copy(dst, src)
		if cw, ok := dst.(interface{ CloseWrite() error }); ok {
			cw.CloseWrite()
		}
		if err != nil {
			src.Close()
			dst.Close()
		}
		done <- struct{}{}
	}
	go pipe(remote, local)
	go pipe(local, remote)
	<-done
	select {
	case <-done:
	case <-time.After(45 * time.Second):
	case <-e.ctx.Done():
	}
}

func (e *engine) udpFlow(r *udp.ForwarderRequest) {
	dest, ok := e.accept("udp", r.ID())
	if !ok {
		return
	}
	var wq waiter.Queue
	ep, problem := r.CreateEndpoint(&wq)
	if problem != nil {
		<-e.slots
		e.problem("udp", dest, localSetup)
		return
	}
	local := gonet.NewUDPConn(&wq, ep)
	id := r.ID()
	timeout := 90 * time.Second
	if r.ID().LocalPort == 53 {
		timeout = 8 * time.Second
	}
	go func() {
		defer func() { <-e.slots }()
		defer local.Close()
		remote, err := e.connect("udp", dest)
		if err != nil {

			return
		}
		e.passed.Add(1)
		defer remote.Close()
		cancel := context.AfterFunc(e.ctx, func() { remote.Close(); local.Close() })
		defer cancel()
		done := make(chan struct{}, 2)
		pipe := func(dst, src net.Conn) {
			defer func() { done <- struct{}{} }()
			b := make([]byte, 65535)
			for {
				src.SetReadDeadline(time.Now().Add(timeout))
				n, err := src.Read(b)
				if err != nil {
					return
				}
				if src == local && id.LocalPort == 53 && e.mon.live.Load() {
					if q := question(b[:n]); q != "" {
						e.observe("dns", id, id.LocalAddress.String(), q)
					}
				}
				dst.SetReadDeadline(time.Now().Add(timeout))
				if _, err = dst.Write(b[:n]); err != nil {
					return
				}
			}
		}
		go pipe(remote, local)
		go pipe(local, remote)
		<-done
	}()
}

func start(fd int, rules string) (*engine, error) {
	return startWithDial(fd, rules, (&net.Dialer{Timeout: 10 * time.Second}).DialContext)
}
func startWithDial(fd int, rules string, dial func(context.Context, string, string) (net.Conn, error)) (*engine, error) {
	dup, err := unix.FcntlInt(uintptr(fd), unix.F_DUPFD_CLOEXEC, 0)
	if err != nil {
		return nil, err
	}
	if err = unix.SetNonblock(dup, true); err != nil {
		unix.Close(dup)
		return nil, err
	}
	ctx, cancel := context.WithCancel(context.Background())
	e := &engine{ctx: ctx, cancel: cancel, file: os.NewFile(uintptr(dup), "tun"), denied: map[string]bool{}, slots: make(chan struct{}, 384), dial: dial}
	if rules != "drop" {
		for _, k := range strings.Split(rules, ",") {
			e.denied[k] = true
		}
		s := stack.New(stack.Options{
			NetworkProtocols:   []stack.NetworkProtocolFactory{ipv4.NewProtocol, ipv6.NewProtocol},
			TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol},
		})
		e.stack = s
		e.iface = channel.New(512, 1500, "")
		s.SetTransportProtocolHandler(tcp.ProtocolNumber, tcp.NewForwarder(s, 0, 256, e.tcpFlow).HandlePacket)
		s.SetTransportProtocolHandler(udp.ProtocolNumber, udp.NewForwarder(s, e.udpFlow).HandlePacket)
		if s.CreateNIC(1, e.iface) != nil || s.SetPromiscuousMode(1, true) != nil || s.SetSpoofing(1, true) != nil {
			e.stop()
			return nil, fmt.Errorf("NIC setup failed")
		}
		s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: 1}, {Destination: header.IPv6EmptySubnet, NIC: 1}})
		go e.writeLoop()
	}
	go e.readLoop()
	return e, nil
}
func (e *engine) stop() {
	e.cancel()
	e.file.Close()
	if e.stack != nil {
		e.stack.Close()
		e.iface.Close()
	}
}
func (e *engine) readLoop() {
	defer e.cancel()
	data := make([]byte, 65535)
	for {
		n, err := e.file.Read(data)
		if err != nil {
			return
		}
		if n == 0 {
			continue
		}
		e.mon.up.Add(uint64(n))
		if e.iface == nil {
			e.blocked.Add(1)
			continue
		}
		var proto tcpip.NetworkProtocolNumber
		switch data[0] >> 4 {
		case 4:
			proto = ipv4.ProtocolNumber
		case 6:
			proto = ipv6.ProtocolNumber
		default:
			continue
		}
		pkt := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(append([]byte(nil), data[:n]...))})
		e.iface.InjectInbound(proto, pkt)
		pkt.DecRef()
	}
}
func (e *engine) writeLoop() {
	defer e.cancel()
	for {
		p := e.iface.ReadContext(e.ctx)
		if p == nil {
			return
		}
		view := p.ToView()
		p.DecRef()
		n, err := e.file.Write(view.AsSlice())
		e.mon.down.Add(uint64(n))
		view.Release()
		if err != nil && !os.IsTimeout(err) {
			return
		}
	}
}
func main() {}
