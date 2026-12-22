package main

import (
	"context"
	"io"
	"net"
	"os"
	"strings"
	"sync/atomic"
	"testing"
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
)

func testTunnel(t *testing.T, policy string) (*engine, *os.File, *atomic.Int32) {
	t.Helper()
	fds, err := unix.Socketpair(unix.AF_UNIX, unix.SOCK_DGRAM|unix.SOCK_NONBLOCK, 0)
	if err != nil {
		t.Fatal(err)
	}
	calls := new(atomic.Int32)
	// Echo only inside the test process. A rejected connection must never reach the dialler.
	e, err := startWithDial(fds[0], policy, func(ctx context.Context, netw, dest string) (net.Conn, error) {
		calls.Add(1)
		a, b := net.Pipe()
		go func() { defer b.Close(); io.Copy(b, b) }()
		return a, nil
	})
	unix.Close(fds[0])
	if err != nil {
		t.Fatal(err)
	}
	peer := os.NewFile(uintptr(fds[1]), "peer")
	t.Cleanup(func() { e.stop(); peer.Close() })
	return e, peer, calls
}
func TestDrop(t *testing.T) {
	e, p, calls := testTunnel(t, "drop")
	for i := 0; i < 3; i++ {
		p.Write([]byte("drop me"))
	}
	for i := 0; i < 100 && e.blocked.Load() != 3; i++ {
		time.Sleep(time.Millisecond)
	}
	if e.blocked.Load() != 3 || calls.Load() != 0 {
		t.Fatal(e.stats())
	}
}
func TestRouting(t *testing.T) {
	for _, v6 := range []bool{false, true} {
		name := "IPv4"
		if v6 {
			name = "IPv6"
		}
		t.Run(name, func(t *testing.T) {
			e, p, calls := testTunnel(t, "tcp/23,udp/443")
			e.inspect("start")
			ctx, cancel := context.WithTimeout(context.Background(), 4*time.Second)
			defer cancel()
			s := stack.New(stack.Options{NetworkProtocols: []stack.NetworkProtocolFactory{ipv4.NewProtocol, ipv6.NewProtocol}, TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol}})
			defer s.Close()
			iface := channel.New(512, 1500, "")
			defer iface.Close()
			if err := s.CreateNIC(1, iface); err != nil {
				t.Fatal(err)
			}
			proto := ipv4.ProtocolNumber
			target, src := "192.0.2.10", "10.93.0.1"
			if v6 {
				proto = ipv6.ProtocolNumber
				target = "2001:db8::23"
				src = "fd42:573a:1::1"
			}
			addr := func(ip string) tcpip.Address {
				a := net.ParseIP(ip)
				if !v6 {
					a = a.To4()
				}
				return tcpip.AddrFromSlice(a)
			}
			if err := s.AddProtocolAddress(1, tcpip.ProtocolAddress{Protocol: proto, AddressWithPrefix: addr(src).WithPrefix()}, stack.AddressProperties{}); err != nil {
				t.Fatal(err)
			}
			s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: 1}, {Destination: header.IPv6EmptySubnet, NIC: 1}})
			go func() {
				for {
					pkt := iface.ReadContext(ctx)
					if pkt == nil {
						return
					}
					v := pkt.ToView()
					pkt.DecRef()
					p.Write(v.AsSlice())
					v.Release()
				}
			}()
			go func() {
				for {
					d := make([]byte, 65535)
					n, err := p.Read(d)
					if err != nil {
						return
					}
					pkt := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(d[:n])})
					iface.InjectInbound(proto, pkt)
					pkt.DecRef()
				}
			}()
			dest := tcpip.FullAddress{NIC: 1, Addr: addr(target), Port: 23}
			if c, err := gonet.DialTCPWithBind(ctx, s, tcpip.FullAddress{}, dest, proto); err == nil {
				c.Close()
				t.Fatal("TCP bypass")
			}
			dest.Port = 443
			u, err := gonet.DialUDP(s, nil, &dest, proto)
			if err != nil {
				t.Fatal(err)
			}
			u.Write([]byte("blocked"))
			defer u.Close()
			for i := 0; i < 100 && e.blocked.Load() < 2; i++ {
				time.Sleep(time.Millisecond)
			}
			if calls.Load() != 0 || e.blocked.Load() != 2 {
				t.Fatal("blocks", e.stats())
			}
			check := func(c net.Conn) {
				defer c.Close()
				c.SetDeadline(time.Now().Add(time.Second))
				if _, err := c.Write([]byte("sentinel")); err != nil {
					t.Fatal(err)
				}
				b := make([]byte, 8)
				if _, err := io.ReadFull(c, b); err != nil || string(b) != "sentinel" {
					t.Fatal(err, string(b), e.stats())
				}
			}
			c, err := gonet.DialTCPWithBind(ctx, s, tcpip.FullAddress{}, dest, proto)
			if err != nil {
				t.Fatal(err)
			}
			check(c)
			dest.Port = 53
			u2, err := gonet.DialUDP(s, nil, &dest, proto)
			if err != nil {
				t.Fatal(err)
			}
			check(u2)
			if e.mon.up.Load() == 0 || e.mon.down.Load() == 0 || !strings.Contains(e.inspect(""), "Port block") || !strings.Contains(e.inspect(""), "Attempt") {
				t.Fatal("missing traffic")
			}
			if calls.Load() != 2 || e.passed.Load() != 2 {
				t.Fatal("relay", e.stats())
			}
		})
	}
}
