// Package e2e provides disposable WireGuard peers for WG Home tests.
package e2e

import (
	"crypto/ecdh"
	"crypto/rand"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"testing"
	"time"

	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

type peer struct {
	key            *ecdh.PrivateKey
	remoteKey      *ecdh.PublicKey
	local, allowed netip.Addr
	remote         netip.AddrPort
}

type endpoint struct {
	client         peer
	url, challenge string
}

func startEndpoint(t *testing.T) endpoint {
	t.Helper()
	serverKey, clientKey := newKey(t), newKey(t)
	serverIP := netip.MustParseAddr("10.77.0.1")
	clientIP := netip.MustParseAddr("10.77.0.2")
	network, address := startPeer(t, peer{
		key: serverKey, remoteKey: clientKey.PublicKey(), local: serverIP, allowed: clientIP,
	})
	listener, err := network.ListenTCP(&net.TCPAddr{IP: serverIP.AsSlice(), Port: 8080})
	if err != nil {
		t.Fatal(err)
	}
	challenge := rand.Text()
	serveHealth(t, listener, challenge)
	return endpoint{
		client: peer{key: clientKey, remoteKey: serverKey.PublicKey(), local: clientIP, allowed: serverIP, remote: address},
		url:    "http://" + listener.Addr().String() + "/health", challenge: challenge,
	}
}

func newKey(t *testing.T) *ecdh.PrivateKey {
	t.Helper()
	key, err := ecdh.X25519().GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	return key
}

func startPeer(t *testing.T, p peer) (*netstack.Net, netip.AddrPort) {
	t.Helper()
	tun, network, err := netstack.CreateNetTUN([]netip.Addr{p.local}, nil, 1420)
	if err != nil {
		t.Fatal(err)
	}
	bind := new(loopbackBind)
	dev := device.NewDevice(tun, bind, device.NewLogger(device.LogLevelSilent, ""))
	t.Cleanup(dev.Close)
	config := fmt.Sprintf("private_key=%x\npublic_key=%x\nallowed_ip=%s/32\n", p.key.Bytes(), p.remoteKey.Bytes(), p.allowed)
	if p.remote.IsValid() {
		config += "endpoint=" + p.remote.String() + "\n"
	}
	if err := dev.IpcSet(config); err != nil {
		t.Fatal("WireGuard rejected peer configuration")
	}
	if err := dev.Up(); err != nil {
		t.Fatal(err)
	}
	return network, bind.socket.LocalAddr().(*net.UDPAddr).AddrPort()
}

func serveHealth(t *testing.T, listener net.Listener, challenge string) {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", func(w http.ResponseWriter, _ *http.Request) { io.WriteString(w, challenge) })
	server := http.Server{Handler: mux, ReadHeaderTimeout: 5 * time.Second}
	done := make(chan error)
	go func() { done <- server.Serve(listener) }()
	t.Cleanup(func() {
		server.Close()
		if err := <-done; !errors.Is(err, http.ErrServerClosed) {
			t.Error(err)
		}
	})
}
