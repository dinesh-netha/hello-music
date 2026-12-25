package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
	"time"

	"github.com/dinesh-netha/hello-music/backend/clock"
	"github.com/dinesh-netha/hello-music/backend/config"
	"github.com/dinesh-netha/hello-music/backend/party"
	"github.com/dinesh-netha/hello-music/backend/protocol"
	"github.com/gorilla/websocket"
)

func postIdentity(t *testing.T, url, id string) (code, token string) {
	t.Helper()
	body, _ := json.Marshal(map[string]string{"userId": id, "deviceId": "device-" + id, "displayName": id})
	res, err := http.Post(url, "application/json", bytes.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	var got struct{ Code, Token string }
	if err := json.NewDecoder(res.Body).Decode(&got); err != nil || got.Token == "" {
		t.Fatalf("POST %s: %d %v", url, res.StatusCode, err)
	}
	return got.Code, got.Token
}

func openSocket(t *testing.T, base, code, token string) *websocket.Conn {
	t.Helper()
	c, _, err := websocket.DefaultDialer.Dial("ws"+strings.TrimPrefix(base, "http")+"/ws/parties/"+code,
		http.Header{"Authorization": {"Bearer " + token}})
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { c.Close() })
	return c
}

// readUntil returns the first frame of the given type, or fails.
func readUntil(t *testing.T, c *websocket.Conn, kind string) map[string]interface{} {
	t.Helper()
	_ = c.SetReadDeadline(time.Now().Add(5 * time.Second))
	for {
		var frame map[string]interface{}
		if err := c.ReadJSON(&frame); err != nil {
			t.Fatalf("waiting for %q: %v", kind, err)
		}
		if frame["type"] == kind {
			return frame
		}
	}
}

func eventually(t *testing.T, what string, ok func() bool) {
	t.Helper()
	for deadline := time.Now().Add(5 * time.Second); time.Now().Before(deadline); time.Sleep(10 * time.Millisecond) {
		if ok() {
			return
		}
	}
	t.Fatalf("timed out waiting until %s", what)
}

func connected(p *party.Party) bool {
	p.Lock()
	defer p.Unlock()
	return p.Host() != nil && p.Host().Connected && p.EmptySinceMs == nil
}

// A phone that changes network opens a new socket before the old one's end is
// noticed. The old one ending must not mark it offline.
func TestReconnectKeepsTheMemberOnline(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code, token := postIdentity(t, ts.URL+"/api/parties", "a")
	p := store.Find(code)

	first := openSocket(t, ts.URL, code, token)
	readUntil(t, first, protocol.FrameWelcome)
	second := openSocket(t, ts.URL, code, token)
	readUntil(t, second, protocol.FrameWelcome)

	// The replaced socket is closed by the server.
	_ = first.SetReadDeadline(time.Now().Add(5 * time.Second))
	for {
		if _, _, err := first.ReadMessage(); err != nil {
			break
		}
	}
	time.Sleep(200 * time.Millisecond)
	if !connected(p) {
		t.Fatal("the reconnected member is marked offline")
	}

	second.Close()
	eventually(t, "the member is offline after their only socket closed", func() bool { return !connected(p) })
}

func TestLeavingEndsTheSocket(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code, _ := postIdentity(t, ts.URL+"/api/parties", "host")
	_, token := postIdentity(t, ts.URL+"/api/parties/"+code+"/join", "guest")
	guest := openSocket(t, ts.URL, code, token)
	readUntil(t, guest, protocol.FrameWelcome)

	req, _ := http.NewRequest("POST", ts.URL+"/api/parties/"+code+"/leave", nil)
	req.Header.Set("Authorization", "Bearer "+token)
	res, err := http.DefaultClient.Do(req)
	if err != nil || res.StatusCode != http.StatusOK {
		t.Fatalf("leave: %v %v", res, err)
	}
	readUntil(t, guest, protocol.FrameBye) // still delivered before the close
	for {
		if _, _, err := guest.ReadMessage(); err != nil {
			if ne, ok := err.(interface{ Timeout() bool }); ok && ne.Timeout() {
				t.Fatal("the socket of a member who left stayed open")
			}
			return
		}
	}
}

// One client that sends requests and never reads the answers.
func TestStalledClientDoesNotSlowOthers(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code, hostToken := postIdentity(t, ts.URL+"/api/parties", "h")
	_, slowToken := postIdentity(t, ts.URL+"/api/parties/"+code+"/join", "slow")
	p := store.Find(code)

	host := openSocket(t, ts.URL, code, hostToken)
	readUntil(t, host, protocol.FrameWelcome)
	slow := openSocket(t, ts.URL, code, slowToken)

	queue := []map[string]interface{}{}
	for i := 0; i < 26; i++ {
		queue = append(queue, map[string]interface{}{"videoId": fmt.Sprintf("v%09d", i), "title": strings.Repeat("త", 300), "artist": strings.Repeat("త", 300)})
	}
	if err := host.WriteJSON(map[string]interface{}{"type": "control", "action": "setQueue", "queue": queue, "queueIndex": 0}); err != nil {
		t.Fatal(err)
	}
	readUntil(t, host, protocol.FrameQueue)

	stop := make(chan struct{})
	defer close(stop)
	go func() {
		for {
			select {
			case <-stop:
				return
			case <-time.After(5 * time.Millisecond):
				if slow.WriteJSON(map[string]interface{}{"type": "syncQueue"}) != nil {
					return
				}
			}
		}
	}()

	var worst time.Duration
	for end := time.Now().Add(4 * time.Second); time.Now().Before(end); time.Sleep(50 * time.Millisecond) {
		began := time.Now()
		p.Lock()
		_ = p.Code
		p.Unlock()
		store.Sweep(clock.NowMs())
		if err := host.WriteJSON(map[string]interface{}{"type": "ping", "clientMs": 1}); err != nil {
			t.Fatal(err)
		}
		readUntil(t, host, protocol.FramePong)
		worst = max(worst, time.Since(began))
	}
	if worst > time.Second {
		t.Fatalf("a client that stopped reading held its party up for %v", worst)
	}
}

func TestLookupsAreRateLimited(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	last := 0
	for i := 0; i <= config.LookupRatePerMinute; i++ {
		res, err := http.Get(ts.URL + "/api/parties/ZZZZZZ/preview")
		if err != nil {
			t.Fatal(err)
		}
		res.Body.Close()
		last = res.StatusCode
	}
	if last != http.StatusTooManyRequests {
		t.Fatalf("got %d after %d lookups in a row", last, config.LookupRatePerMinute+1)
	}
}

func TestRateKeyGroupsIPv6Networks(t *testing.T) {
	key := func(addr string) string {
		r := httptest.NewRequest("GET", "/", nil)
		r.RemoteAddr = addr
		return rateKey(r)
	}
	if key("[2001:db8:1:2::1]:80") != key("[2001:db8:1:2:ffff::9]:80") {
		t.Error("two addresses of one /64 are counted apart")
	}
	if key("[2001:db8:1:2::1]:80") == key("[2001:db8:1:3::1]:80") || key("203.0.113.7:1") != "203.0.113.7" {
		t.Error("different networks are counted together, or IPv4 changed")
	}
}

func TestInviteDoesNotShowTheSong(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	code, _ := postIdentity(t, ts.URL+"/api/parties", "a")
	p := store.Find(code)
	p.Lock()
	p.Playback.Track = &party.Track{VideoId: "v", Title: "Private Song"}
	p.Unlock()
	res, err := http.Get(ts.URL + "/invite/" + code)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	var body bytes.Buffer
	_, _ = body.ReadFrom(res.Body)
	if strings.Contains(body.String(), "Private Song") || res.Header.Get("Content-Security-Policy") == "" {
		t.Fatal("the public invite page shows the song, or has no content policy")
	}
}
