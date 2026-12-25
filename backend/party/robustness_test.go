package party

import (
	"fmt"
	"strings"
	"testing"
	"time"
	"unicode/utf8"

	"github.com/dinesh-netha/hello-music/backend/clock"
	"github.com/dinesh-netha/hello-music/backend/config"
)

func song(id string) *Track { return &Track{VideoId: id, Title: id} }

func TestQueueHistoryIsTrimmed(t *testing.T) {
	ps := NewPlaybackState()
	ps.SetQueue(nil, []*Track{song("s0")}, 0)
	ps.SetTrack(nil, song("s0"), 0, true, nil, nil)
	for i := 1; i <= 300; i++ {
		if ok, why := ps.AddUpcoming(nil, []*Track{song(fmt.Sprintf("s%d", i))}, false); !ok {
			t.Fatalf("add %d: %s", i, why)
		}
		if !ps.Step(nil, 1, nil) {
			t.Fatalf("step %d failed", i)
		}
	}
	if most := config.MaxQueueHistory + 2; len(ps.Queue) > most {
		t.Fatalf("queue holds %d songs, want at most %d", len(ps.Queue), most)
	}
	if got := ps.Queue[ps.QueueIndex].VideoId; got != "s300" || ps.Track.VideoId != got {
		t.Fatalf("index points at %s, playing %s", got, ps.Track.VideoId)
	}
	if !ps.Step(nil, -1, nil) || ps.Track.VideoId != "s299" {
		t.Fatal("previous no longer goes back one song")
	}
}

// A song already played and queued again: editing means the one still to come.
func TestQueueEditsIgnoreHistory(t *testing.T) {
	ps := NewPlaybackState()
	ps.Track = song("b")
	ps.SetQueue(nil, []*Track{song("a"), song("b"), song("c"), song("a")}, 1)

	if !ps.MoveUpcoming(nil, 3, 2, "a") || ps.Queue[2].VideoId != "a" {
		t.Fatal("moving a repeated song failed")
	}
	if !ps.RemoveUpcoming(nil, "a", -1) {
		t.Fatal("removing a repeated song failed")
	}
	if len(ps.Queue) != 3 || ps.Queue[0].VideoId != "a" || ps.Queue[ps.QueueIndex].VideoId != "b" {
		t.Fatalf("the history was edited instead: %+v", ps.Queue)
	}
}

func TestQueueFrameIsACopy(t *testing.T) {
	ps := NewPlaybackState()
	ps.Track = song("a")
	ps.SetQueue(nil, []*Track{song("a"), song("b"), song("c")}, 0)
	items := ps.QueueToWire()["items"].([]*Track)
	ps.RemoveUpcoming(nil, "b", -1)
	if len(items) != 3 || items[1].VideoId != "b" {
		t.Fatal("a frame changed after it was built")
	}
}

func TestTrackTextIsCutByCharacter(t *testing.T) {
	tr := TrackFromWire(map[string]interface{}{"videoId": "v", "title": strings.Repeat("తె", 200), "artist": "a\xff"})
	if !utf8.ValidString(tr.Title) || utf8.RuneCountInString(tr.Title) != 300 {
		t.Fatalf("title has %d characters, valid=%v", utf8.RuneCountInString(tr.Title), utf8.ValidString(tr.Title))
	}
	if tr.Artist != "a" {
		t.Fatalf("artist %q", tr.Artist)
	}
}

func TestImageLinks(t *testing.T) {
	for raw, want := range map[string]string{
		"https://i.ytimg.com/vi/x/default.jpg": "https://i.ytimg.com/vi/x/default.jpg",
		"http://c.saavncdn.com/a.jpg":          "https://c.saavncdn.com/a.jpg",
		"http://192.168.1.1/reboot":            "",
		"https://[::1]/a":                      "",
		"https://2130706433/a":                 "",
		"https://127.1/a":                      "",
		"https://router.local/a":               "",
		"https://localhost/a":                  "",
		"https://user:pw@i.ytimg.com/a":        "",
		"https://i.ytimg.com:8443/a":           "",
		"javascript:alert(1)":                  "",
	} {
		got := ""
		if u := publicImageURL(raw); u != nil {
			got = *u
		}
		if got != want {
			t.Errorf("publicImageURL(%q) = %q, want %q", raw, got, want)
		}
	}
	google, other, lookalike := "https://lh3.googleusercontent.com/a", "https://tracker.example/a.png", "https://evilggpht.com/a"
	if SafeAvatarURL(&google) == nil || SafeAvatarURL(&other) != nil || SafeAvatarURL(&lookalike) != nil {
		t.Error("avatar hosts are not limited to Google's")
	}
}

func TestHostPassesToTheLongestOnlineMember(t *testing.T) {
	p := NewPartyWithMaxMembers("ABC123", 5)
	join := func(id string, at int64, connected bool) *Member {
		m, err := p.Join(id, id, id, nil, "")
		if err != nil {
			t.Fatal(err)
		}
		m.JoinedAtMs, m.Connected = at, connected
		return m
	}
	host := join("host", 1, true)
	join("offline", 2, false)
	want := join("second", 3, true)
	join("third", 4, true)
	p.Remove(host.MemberId)
	if !want.IsHost {
		t.Fatalf("host went to %s", p.Host().UserId)
	}
}

func TestSweepDoesNotBlockTheStore(t *testing.T) {
	s := NewPartyStore()
	busy, _ := s.Create()
	other, _ := s.Create()
	busy.Lock()
	swept := make(chan struct{})
	go func() { s.Sweep(clock.NowMs()); close(swept) }()
	time.Sleep(50 * time.Millisecond)

	found := make(chan bool, 1)
	go func() {
		_, err := s.Get(other.Code)
		s.Drop("NOSUCH")
		found <- err == nil
	}()
	select {
	case ok := <-found:
		if !ok {
			t.Error("the other party was not found")
		}
	case <-time.After(2 * time.Second):
		t.Error("a busy party blocked the whole store during a sweep")
	}
	busy.Unlock()
	<-swept
}

func TestPartiesPerAddressAreLimited(t *testing.T) {
	s := NewPartyStore()
	for i := 0; i < config.MaxPartiesPerAddress; i++ {
		if _, err := s.CreateWithLimits(0, 5, "203.0.113.7"); err != nil {
			t.Fatal(err)
		}
	}
	if _, err := s.CreateWithLimits(0, 5, "203.0.113.7"); err == nil {
		t.Fatal("one address may take every room")
	}
	if _, err := s.CreateWithLimits(0, 5, "203.0.113.8"); err != nil {
		t.Fatalf("another address was refused: %v", err)
	}
}
