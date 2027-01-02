package main

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/dinesh-netha/hello-music/backend/protocol"
	"github.com/gorilla/websocket"
)

// Exercise the invitation as two separate devices with real HTTP and websocket connections.
func TestPartyInviteLifecycle(t *testing.T) {
	ts := setupTestServer()
	defer ts.Close()
	call := func(method, path, body, token string, status int) map[string]any {
		t.Helper()
		req, err := http.NewRequest(method, ts.URL+path, strings.NewReader(body))
		if err != nil {
			t.Fatal(err)
		}
		req.Header.Set("Content-Type", "application/json")
		if token != "" {
			req.Header.Set("Authorization", "Bearer "+token)
		}
		res, err := ts.Client().Do(req)
		if err != nil {
			t.Fatal(err)
		}
		defer res.Body.Close()
		var result map[string]any
		if err := json.NewDecoder(res.Body).Decode(&result); err != nil || res.StatusCode != status {
			t.Fatalf("%s got %d, expected %d (%v)", path, res.StatusCode, status, err)
		}
		return result
	}
	host := call("POST", "/api/parties", `{"userId":"a","deviceId":"phone1","displayName":"Ada","maxMembers":2}`, "", 201)
	code, hostToken := host["code"].(string), host["token"].(string)
	base := "/api/parties/" + code
	defer store.Drop(code)
	connect := func(token string) *websocket.Conn {
		t.Helper()
		ws, _, err := websocket.DefaultDialer.Dial("ws"+strings.TrimPrefix(ts.URL, "http")+"/ws/parties/"+code,
			http.Header{"Authorization": {"Bearer " + token}})
		if err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { ws.Close() })
		ws.SetReadDeadline(time.Now().Add(5 * time.Second))
		var welcome map[string]any
		if err := ws.ReadJSON(&welcome); err != nil || welcome["type"] != protocol.FrameWelcome {
			t.Fatalf("missing welcome: %v", err)
		}
		return ws
	}
	preview := func() map[string]any { return call("GET", base+"/preview", "", "", 200) }
	if preview()["hostConnected"] != false {
		t.Fatal("Host has not connected yet")
	}
	one := connect(hostToken)
	if p := preview(); p["hostName"] != "Ada" || p["hostConnected"] != true || p["memberCount"] != float64(1) {
		t.Fatalf("Unexpected preview: %v", p)
	}
	guest := `{"userId":"b","deviceId":"phone2","displayName":"Ben"}`
	guestToken := call("POST", base+"/join", guest, "", 200)["token"].(string)
	two := connect(guestToken)
	if p := preview(); p["isFull"] != true || p["memberCount"] != float64(2) {
		t.Fatal("Expected a full party")
	}
	if err := one.WriteJSON(map[string]any{
		"type": protocol.FrameControl, "action": protocol.ActionSetTrack,
		"track": map[string]string{"videoId": "song123", "title": "On the road"}, "isPlaying": true,
	}); err != nil {
		t.Fatal(err)
	}
	for {
		var frame struct {
			Type     string
			Playback struct {
				IsPlaying bool
				Track     struct{ VideoID string }
			}
		}
		if err := two.ReadJSON(&frame); err != nil {
			t.Fatalf("Guest did not receive host playback: %v", err)
		}
		if frame.Type == protocol.FrameState && frame.Playback.IsPlaying && frame.Playback.Track.VideoID == "song123" {
			break
		}
	}
	call("POST", base+"/leave", "", guestToken, 200)
	call("POST", base+"/leave", "", hostToken, 200)
	call("GET", base+"/preview", "", "", 404)
	call("POST", base+"/join", guest, "", 404)
	res, err := http.Get(ts.URL + "/invite/" + code)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	if res.StatusCode != http.StatusNotFound {
		t.Fatalf("Ended party still shows an invitation: %d", res.StatusCode)
	}
}
