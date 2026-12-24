package e2e

import (
	"context"
	"errors"
	"io"
	"net"
	"net/http"
	"net/url"
	"testing"
	"time"

	"golang.zx2c4.com/wireguard/conn"
)

func TestHomeServiceThroughWireGuard(t *testing.T) {
	var address *net.UDPAddr
	if !t.Run("connected", func(t *testing.T) {
		endpoint := startEndpoint(t)
		address = net.UDPAddrFromAddrPort(endpoint.client.remote)
		if !address.IP.IsLoopback() || address.Port == 0 {
			t.Fatalf("expected a loopback endpoint, got %v", address)
		}

		network, _ := startPeer(t, endpoint.client)
		transport := &http.Transport{DialContext: network.DialContext}
		t.Cleanup(transport.CloseIdleConnections)
		client := http.Client{Transport: transport, Timeout: 5 * time.Second}
		response, err := client.Get(endpoint.url)
		if err != nil {
			t.Fatal(err)
		}
		defer response.Body.Close()
		body, err := io.ReadAll(response.Body)
		if err != nil {
			t.Fatal(err)
		}
		if response.StatusCode != http.StatusOK || len(body) == 0 || string(body) != endpoint.challenge {
			t.Fatalf("unexpected health response (status %d, %d bytes)", response.StatusCode, len(body))
		}
	}) {
		return
	}

	socket, err := net.ListenUDP("udp4", address)
	if err != nil {
		t.Fatalf("endpoint port still occupied after cleanup: %v", err)
	}
	socket.Close()
}

func TestLoopbackSocketLifecycle(t *testing.T) {
	var bind loopbackBind
	receivers, port, err := bind.Open(0)
	if err != nil {
		t.Fatal(err)
	}
	defer bind.Close()
	if bind.socket.LocalAddr().(*net.UDPAddr).AddrPort().Addr().String() != "127.0.0.1" {
		t.Fatal("expected Android host loopback address")
	}
	var other loopbackBind
	if _, assigned, err := other.Open(port); err == nil || assigned != 0 {
		other.Close()
		t.Fatal("occupied port should fail without assigning a port")
	}
	if _, assigned, err := bind.Open(0); assigned != 0 || !errors.Is(err, conn.ErrBindAlreadyOpen) {
		t.Fatal("opening twice should fail")
	}
	if err := bind.Close(); err != nil {
		t.Fatal(err)
	}
	n, err := receivers[0]([][]byte{make([]byte, 128)}, make([]int, 1), make([]conn.Endpoint, 1))
	if n != 0 || !errors.Is(err, net.ErrClosed) {
		t.Fatalf("received %d packets after close, error %v", n, err)
	}
}

func TestUnregisteredPeerCannotReachHomeService(t *testing.T) {
	endpoint := startEndpoint(t)
	outsider := endpoint.client
	outsider.key = newKey(t)
	network, _ := startPeer(t, outsider)
	ctx, cancel := context.WithTimeout(t.Context(), 500*time.Millisecond)
	defer cancel()
	service, err := url.Parse(endpoint.url)
	if err != nil {
		t.Fatal(err)
	}
	socket, err := network.DialContext(ctx, "tcp", service.Host)
	if err == nil {
		socket.Close()
		t.Fatal("unregistered peer reached the private service")
	}
	if !errors.Is(ctx.Err(), context.DeadlineExceeded) {
		t.Fatalf("expected handshake timeout, got %v", err)
	}
}

func TestLoopbackReportsUndeliverableDatagram(t *testing.T) {
	var bind loopbackBind
	if _, _, err := bind.Open(0); err != nil {
		t.Fatal(err)
	}
	defer bind.Close()
	destination, err := bind.ParseEndpoint("127.0.0.1:0")
	if err != nil {
		t.Fatal(err)
	}
	if err := bind.Send([][]byte{{1}}, destination); err == nil {
		t.Fatal("expected an error sending to UDP port zero")
	}
}
