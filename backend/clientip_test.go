package main

import (
	"net/http"
	"net/http/httptest"
	"testing"
	"time"

	"github.com/dinesh-netha/hello-music/backend/config"
)

// A forwarded chain is append-only, so only the last entry was written by the
// proxy we trust. Everything before it came from the client [SEC-12].
func TestForwardedClientIPTakesTheProxyAppendedHop(t *testing.T) {
	cases := []struct {
		name   string
		header string
		want   string
	}{
		{"single proxy", "203.0.113.7", "203.0.113.7"},
		{"client wrote its own first", "1.2.3.4, 203.0.113.7", "203.0.113.7"},
		{"many forged entries", "9.9.9.9, 8.8.8.8, 203.0.113.7", "203.0.113.7"},
		{"port stripped", "203.0.113.7:51234", "203.0.113.7"},
		{"whitespace tolerated", "  1.2.3.4 ,   203.0.113.7  ", "203.0.113.7"},
		{"trailing comma ignored", "203.0.113.7, ", "203.0.113.7"},
		{"ipv6", "2001:db8::1", "2001:db8::1"},
		{"garbage nearest hop is not trusted", "203.0.113.7, not-an-ip", ""},
		{"empty header", "", ""},
	}

	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			if got := forwardedClientIP(c.header); got != c.want {
				t.Fatalf("forwardedClientIP(%q) = %q, want %q", c.header, got, c.want)
			}
		})
	}
}

// With the proxy trusted, a request carrying a forged chain is attributed to
// the hop the proxy appended, not to the address the client chose.
func TestClientIPIgnoresAForgeableFirstHop(t *testing.T) {
	previous := config.TrustProxy
	config.TrustProxy = true
	defer func() { config.TrustProxy = previous }()

	request := httptest.NewRequest(http.MethodGet, "/api/parties", nil)
	request.RemoteAddr = "10.0.0.1:40000"
	request.Header.Set("X-Forwarded-For", "1.2.3.4, 203.0.113.7")

	if got := clientIP(request); got != "203.0.113.7" {
		t.Fatalf("clientIP = %q, want the proxy-appended hop 203.0.113.7", got)
	}
}

// An unusable header must not be trusted at all: the socket address wins.
func TestClientIPFallsBackToTheSocketOnGarbage(t *testing.T) {
	previous := config.TrustProxy
	config.TrustProxy = true
	defer func() { config.TrustProxy = previous }()

	request := httptest.NewRequest(http.MethodGet, "/api/parties", nil)
	request.RemoteAddr = "10.0.0.1:40000"
	request.Header.Set("X-Forwarded-For", "definitely not an address")

	if got := clientIP(request); got != "10.0.0.1" {
		t.Fatalf("clientIP = %q, want the socket address 10.0.0.1", got)
	}
}

// With no proxy configured the header is ignored entirely, which is what stops
// a direct client from evading a per-IP limit by setting it.
func TestClientIPIgnoresTheHeaderWhenNoProxyIsTrusted(t *testing.T) {
	previous := config.TrustProxy
	config.TrustProxy = false
	defer func() { config.TrustProxy = previous }()

	request := httptest.NewRequest(http.MethodGet, "/api/parties", nil)
	request.RemoteAddr = "10.0.0.1:40000"
	request.Header.Set("X-Forwarded-For", "203.0.113.7")

	if got := clientIP(request); got != "10.0.0.1" {
		t.Fatalf("clientIP = %q, want the socket address when no proxy is trusted", got)
	}
}

// Behind two proxies the nearest X-Forwarded-For entry is a machine everybody
// shares, so the address comes from the header the outer proxy writes.
func TestClientIPReadsTheConfiguredHeader(t *testing.T) {
	previousTrust, previousHeader := config.TrustProxy, config.ClientIPHeader
	defer func() { config.TrustProxy, config.ClientIPHeader = previousTrust, previousHeader }()

	cases := []struct {
		name   string
		trust  bool
		header string
		sent   string
		want   string
	}{
		{"named header wins", true, "CF-Connecting-IP", "198.51.100.4", "198.51.100.4"},
		{"missing header falls back to the chain", true, "CF-Connecting-IP", "", "10.0.0.9"},
		{"garbage falls back to the chain", true, "CF-Connecting-IP", "not-an-ip", "10.0.0.9"},
		{"not named, so not read", true, "", "198.51.100.4", "10.0.0.9"},
		{"no proxy trusted, so not read", false, "CF-Connecting-IP", "198.51.100.4", "10.0.0.1"},
	}
	for _, c := range cases {
		t.Run(c.name, func(t *testing.T) {
			config.TrustProxy, config.ClientIPHeader = c.trust, c.header
			request := httptest.NewRequest(http.MethodGet, "/api/parties", nil)
			request.RemoteAddr = "10.0.0.1:40000"
			request.Header.Set("X-Forwarded-For", "198.51.100.4, 172.64.0.1, 10.0.0.9")
			if c.sent != "" {
				request.Header.Set("CF-Connecting-IP", c.sent)
			}
			if got := clientIP(request); got != c.want {
				t.Fatalf("clientIP = %q, want %q", got, c.want)
			}
		})
	}
}

func TestIsBlockedReadsTheLimitWithoutSpendingIt(t *testing.T) {
	limiter := newIPRateLimiter(time.Minute, 2, 10)
	const ip, other = "203.0.113.7", "203.0.113.8"

	for i := 0; i < 5; i++ {
		if limiter.IsBlocked(ip) {
			t.Fatal("asking must not use up the limit")
		}
	}
	limiter.Allow(ip)
	if limiter.IsBlocked(ip) {
		t.Fatal("one of two tries used, yet blocked")
	}
	limiter.Allow(ip)
	if !limiter.IsBlocked(ip) {
		t.Fatal("both tries used, yet not blocked")
	}
	if limiter.IsBlocked(other) {
		t.Fatal("another address was blocked too")
	}

	limiter.entries[ip] = ipRateEntry{started: time.Now().Add(-2 * time.Minute), count: 2}
	if limiter.IsBlocked(ip) {
		t.Fatal("still blocked after the window passed")
	}
}
