package party

import (
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"fmt"
	"net"
	"net/url"
	"sort"
	"strings"
	"sync"
	"unicode/utf8"

	"github.com/dinesh-netha/hello-music/backend/clock"
	"github.com/dinesh-netha/hello-music/backend/codes"
	"github.com/dinesh-netha/hello-music/backend/config"
)

// PartyError represents an error with an HTTP status code and wire error code.
type PartyError struct {
	Status  int    `json:"status"`
	Code    string `json:"error"`
	Message string `json:"message"`
}

func (e *PartyError) Error() string {
	return e.Message
}

func NewPartyError(status int, code, message string) *PartyError {
	return &PartyError{Status: status, Code: code, Message: message}
}

// Track represents a song with metadata needed for display and synchronization.
type Track struct {
	VideoId      string  `json:"videoId"`
	Title        string  `json:"title"`
	Artist       string  `json:"artist"`
	ThumbnailUrl *string `json:"thumbnailUrl,omitempty"`
	DurationMs   *int64  `json:"durationMs,omitempty"`
	FromAutoplay bool    `json:"fromAutoplay"`
}

// clip shortens s to at most n characters. By characters rather than bytes: a
// cut inside one leaves invalid text, and a Telugu or Hindi title would get a
// third of the room an English one does.
func clip(s string, n int) string {
	if !utf8.ValidString(s) {
		s = strings.ToValidUTF8(s, "")
	}
	if utf8.RuneCountInString(s) <= n {
		return s
	}
	return string([]rune(s)[:n])
}

// publicImageURL keeps an artwork link only when every member's device may
// safely fetch it: https (http is upgraded, no artwork host needs it) on a
// named public host, so a member cannot make the others call their own network.
func publicImageURL(raw string) *string {
	raw = strings.TrimSpace(raw)
	if raw == "" || len(raw) > 1000 {
		return nil
	}
	u, err := url.Parse(raw)
	if err != nil || (u.Scheme != "https" && u.Scheme != "http") || u.User != nil || u.Port() != "" {
		return nil
	}
	host := strings.ToLower(strings.TrimSuffix(u.Hostname(), "."))
	last := host[strings.LastIndex(host, ".")+1:]
	if !strings.Contains(host, ".") || net.ParseIP(host) != nil || strings.Trim(last, "0123456789") == "" ||
		last == "localhost" || last == "local" || last == "internal" || last == "lan" {
		return nil
	}
	u.Scheme = "https"
	out := u.String()
	return &out
}

// Account pictures come from Google, on every client.
var avatarHosts = []string{"googleusercontent.com", "ggpht.com", "ytimg.com"}

// SafeAvatarURL drops a picture hosted anywhere else: the other members' devices
// load it, which would hand whoever runs that host their addresses.
func SafeAvatarURL(raw *string) *string {
	if raw == nil {
		return nil
	}
	safe := publicImageURL(*raw)
	if safe == nil {
		return nil
	}
	u, _ := url.Parse(*safe)
	host := strings.ToLower(u.Hostname())
	for _, known := range avatarHosts {
		if host == known || strings.HasSuffix(host, "."+known) {
			return safe
		}
	}
	return nil
}

func TrackFromWire(raw map[string]interface{}) *Track {
	if raw == nil {
		return nil
	}
	vid, _ := raw["videoId"].(string)
	if vid == "" {
		return nil
	}
	vid = clip(vid, 128)

	title, _ := raw["title"].(string)
	title = clip(title, 300)

	artist, _ := raw["artist"].(string)
	artist = clip(artist, 300)

	var thumbPtr *string
	if t, ok := raw["thumbnailUrl"].(string); ok {
		thumbPtr = publicImageURL(t)
	}

	var durPtr *int64
	if d, ok := raw["durationMs"].(float64); ok && d > 0 && d < maxPositionMs {
		dur := int64(d)
		durPtr = &dur
	}

	fromAutoplay, _ := raw["fromAutoplay"].(bool)

	return &Track{
		VideoId:      vid,
		Title:        title,
		Artist:       artist,
		ThumbnailUrl: thumbPtr,
		DurationMs:   durPtr,
		FromAutoplay: fromAutoplay,
	}
}

// maxPositionMs (about a year) bounds every position and length a client sends.
const maxPositionMs = 1 << 35

func clampPosition(ms int64) int64 {
	return min(max(ms, 0), maxPositionMs)
}

// PlaybackState tracks playhead, playback mode, anchor timestamps, and queue sequencing.
type PlaybackState struct {
	Track         *Track   `json:"track"`
	Queue         []*Track `json:"-"`
	QueueIndex    int      `json:"queueIndex"`
	IsPlaying     bool     `json:"isPlaying"`
	PositionMs    int64    `json:"positionMs"`
	AnchorMs      int64    `json:"anchorMs"`
	Seq           int      `json:"seq"`
	QueueSeq      int      `json:"queueSeq"`
	UpdatedBy     *string  `json:"updatedBy"`
	UpdatedAtMs   int64    `json:"updatedAtMs"`
	StartedBy     *string  `json:"startedBy"`
	StartedByName *string  `json:"startedByName"`
	AutoplayEnabled bool   `json:"autoplayEnabled"`
}

func NewPlaybackState() *PlaybackState {
	now := clock.NowMs()
	return &PlaybackState{
		Queue:       make([]*Track, 0),
		QueueIndex:  -1,
		AnchorMs:    now,
		UpdatedAtMs: now,
	}
}

func (p *PlaybackState) PositionAt(serverMs int64) int64 {
	if !p.IsPlaying {
		return p.PositionMs
	}
	elapsed := serverMs - p.AnchorMs
	if elapsed < 0 {
		elapsed = 0
	}
	pos := p.PositionMs + elapsed
	if p.Track != nil && p.Track.DurationMs != nil && *p.Track.DurationMs > 0 {
		if pos > *p.Track.DurationMs {
			return *p.Track.DurationMs
		}
	}
	return pos
}

func (p *PlaybackState) touch(memberId *string) {
	p.Seq++
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) touchQueue(memberId *string) {
	p.QueueSeq++
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) Play(memberId *string, positionMs *int64) {
	now := clock.NowMs()
	startAt := p.PositionAt(now)
	if positionMs != nil {
		startAt = *positionMs
	}
	startAt = clampPosition(startAt)
	p.PositionMs = startAt
	p.IsPlaying = true
	p.AnchorMs = now + int64(config.PlayLeadMs)
	p.touch(memberId)
}

func (p *PlaybackState) Pause(memberId *string, positionMs *int64) {
	now := clock.NowMs()
	pauseAt := p.PositionAt(now)
	if positionMs != nil {
		pauseAt = *positionMs
	}
	pauseAt = clampPosition(pauseAt)
	p.PositionMs = pauseAt
	p.IsPlaying = false
	p.AnchorMs = now
	p.touch(memberId)
}

func (p *PlaybackState) Seek(memberId *string, positionMs int64) {
	p.PositionMs = clampPosition(positionMs)
	lead := int64(0)
	if p.IsPlaying {
		lead = int64(config.PlayLeadMs)
	}
	p.AnchorMs = clock.NowMs() + lead
	p.touch(memberId)
}

func (p *PlaybackState) SetTrack(
	memberId *string,
	track *Track,
	positionMs int64,
	isPlaying bool,
	queueIndex *int,
	memberName *string,
) {
	p.Track = track
	p.PositionMs = clampPosition(positionMs)
	p.IsPlaying = isPlaying && track != nil
	lead := int64(0)
	if p.IsPlaying {
		lead = int64(config.PlayLeadMs)
	}
	p.AnchorMs = clock.NowMs() + lead

	if queueIndex != nil && *queueIndex >= 0 && *queueIndex < len(p.Queue) &&
		track != nil && p.Queue[*queueIndex].VideoId == track.VideoId {
		p.QueueIndex = *queueIndex
	} else if track != nil {
		p.QueueIndex = nearestIndexOf(p.Queue, track.VideoId, p.QueueIndex)
	} else {
		p.QueueIndex = -1
	}

	p.StartedBy = memberId
	p.StartedByName = memberName
	p.touch(memberId)
}

func (p *PlaybackState) SetQueue(memberId *string, queue []*Track, queueIndex int) {
	// The sender's own index wins when it names the playing track. Searching
	// from the top instead found the copy of that track already in history
	// whenever it had played before, and every device then showed what came
	// after that old copy as still to come.
	if p.Track != nil {
		if queueIndex < 0 || queueIndex >= len(queue) || queue[queueIndex].VideoId != p.Track.VideoId {
			queueIndex = nearestIndexOf(queue, p.Track.VideoId, queueIndex)
		}
	}

	if queueIndex >= 0 && queueIndex < len(queue) {
		pastAndCurrent := queue[:queueIndex+1]
		endUpcoming := queueIndex + 1 + config.MaxUpcomingQueue
		if endUpcoming > len(queue) {
			endUpcoming = len(queue)
		}
		upcoming := queue[queueIndex+1 : endUpcoming]
		newQ := make([]*Track, 0, len(pastAndCurrent)+len(upcoming))
		newQ = append(newQ, pastAndCurrent...)
		newQ = append(newQ, upcoming...)
		p.Queue = newQ
		p.QueueIndex = queueIndex
	} else {
		maxLen := config.MaxQueueLength
		if len(queue) < maxLen {
			maxLen = len(queue)
		}
		p.Queue = queue[:maxLen]
		if queueIndex >= 0 && queueIndex < len(p.Queue) {
			p.QueueIndex = queueIndex
		} else {
			p.QueueIndex = -1
		}
	}
	p.trimHistory()
	p.touchQueue(memberId)
}

// trimHistory forgets all but the last MaxQueueHistory songs already played.
// AutoPlay keeps a party going for hours, and a queue that only ever grew ended
// up larger than one message may be.
func (p *PlaybackState) trimHistory() {
	drop := p.QueueIndex - config.MaxQueueHistory
	if drop <= 0 || drop >= len(p.Queue) {
		return
	}
	p.Queue = append([]*Track(nil), p.Queue[drop:]...)
	p.QueueIndex -= drop
}

// upcomingIndexOf finds videoId among the songs still to come, preferring the
// row the caller pointed at. The same song may also be in the history.
func (p *PlaybackState) upcomingIndexOf(videoId string, hint int) int {
	if hint > p.QueueIndex && hint >= 0 && hint < len(p.Queue) && p.Queue[hint].VideoId == videoId {
		return hint
	}
	for i := max(p.QueueIndex+1, 0); i < len(p.Queue); i++ {
		if p.Queue[i].VideoId == videoId {
			return i
		}
	}
	return -1
}

// nearestIndexOf finds videoId in queue closest to around: the slot right after
// it first (the queue moving on), then the one before it (going back), then
// the nearest copy either way. A queue can hold one track twice, once played
// and once to come, and the first copy from the top is the wrong one as often
// as not.
func nearestIndexOf(queue []*Track, videoId string, around int) int {
	if around+1 >= 0 && around+1 < len(queue) && queue[around+1].VideoId == videoId {
		return around + 1
	}
	if around-1 >= 0 && around-1 < len(queue) && queue[around-1].VideoId == videoId {
		return around - 1
	}
	best := -1
	bestDistance := 0
	for i, item := range queue {
		if item.VideoId != videoId {
			continue
		}
		distance := i - around
		if distance < 0 {
			// Behind the needle costs a little more than ahead of it.
			distance = -distance*2 + 1
		}
		if best == -1 || distance < bestDistance {
			best = i
			bestDistance = distance
		}
	}
	return best
}

// withoutQueuedAutoplay drops AutoPlay suggestions that are already waiting
// after the current track, or repeated within the batch. Two devices can both
// believe they supply AutoPlay for a moment (a host reconnecting), and one can
// retry before its first batch has echoed back; either way the same station
// arrives twice and the queue shows every suggestion twice. Tracks somebody
// queued by hand are never filtered: queueing a song twice is allowed.
func withoutQueuedAutoplay(queue []*Track, queueIndex int, tracks []*Track) []*Track {
	waiting := make(map[string]bool)
	for i := queueIndex + 1; i < len(queue); i++ {
		if i >= 0 {
			waiting[queue[i].VideoId] = true
		}
	}
	out := make([]*Track, 0, len(tracks))
	for _, t := range tracks {
		if t == nil {
			continue
		}
		if t.FromAutoplay {
			if waiting[t.VideoId] {
				continue
			}
			waiting[t.VideoId] = true
		}
		out = append(out, t)
	}
	return out
}

func (p *PlaybackState) AddUpcoming(memberId *string, tracks []*Track, playNext bool) (bool, string) {
	currentUpcoming := 0
	if p.QueueIndex >= 0 {
		currentUpcoming = len(p.Queue) - 1 - p.QueueIndex
		if currentUpcoming < 0 {
			currentUpcoming = 0
		}
	} else {
		currentUpcoming = len(p.Queue)
	}

	slotsLeft := config.MaxUpcomingQueue - currentUpcoming
	if slotsLeft <= 0 {
		return false, "queue_full"
	}

	toAdd := withoutQueuedAutoplay(p.Queue, p.QueueIndex, tracks)
	if len(toAdd) == 0 && len(tracks) > 0 {
		// Every suggestion is already waiting in the queue: a second supplier,
		// or the same one retrying before its first batch came back. Nothing to
		// do is not a refusal, so the sender's echo wait still completes.
		return true, ""
	}
	if len(toAdd) > slotsLeft {
		toAdd = toAdd[:slotsLeft]
	}
	if len(toAdd) == 0 {
		return false, "no_tracks"
	}

	if playNext && p.QueueIndex >= 0 && p.QueueIndex < len(p.Queue) {
		insertAt := p.QueueIndex + 1
		newQ := make([]*Track, 0, len(p.Queue)+len(toAdd))
		newQ = append(newQ, p.Queue[:insertAt]...)
		newQ = append(newQ, toAdd...)
		newQ = append(newQ, p.Queue[insertAt:]...)
		p.Queue = newQ
	} else {
		p.Queue = append(p.Queue, toAdd...)
	}

	p.trimHistory()
	p.touchQueue(memberId)
	return true, ""
}

func (p *PlaybackState) RemoveUpcoming(memberId *string, videoId string, hint int) bool {
	match := p.upcomingIndexOf(videoId, hint)
	if match == -1 {
		return false
	}

	p.Queue = append(p.Queue[:match], p.Queue[match+1:]...)
	p.touchQueue(memberId)
	return true
}

func (p *PlaybackState) ClearUpcoming(memberId *string) bool {
	if p.QueueIndex >= 0 {
		if len(p.Queue) <= p.QueueIndex+1 {
			return false
		}
		p.Queue = p.Queue[:p.QueueIndex+1]
	} else {
		if len(p.Queue) == 0 {
			return false
		}
		p.Queue = p.Queue[:0]
	}
	p.touchQueue(memberId)
	return true
}

func (p *PlaybackState) MoveUpcoming(memberId *string, fromIdx, toIdx int, videoId string) bool {
	if videoId != "" {
		fromIdx = p.upcomingIndexOf(videoId, fromIdx)
	}

	if fromIdx < 0 || fromIdx >= len(p.Queue) || toIdx < 0 || toIdx >= len(p.Queue) {
		return false
	}
	if fromIdx <= p.QueueIndex || toIdx <= p.QueueIndex {
		return false
	}
	if fromIdx == toIdx {
		return true
	}

	item := p.Queue[fromIdx]
	p.Queue = append(p.Queue[:fromIdx], p.Queue[fromIdx+1:]...)
	// Insert at toIdx
	newQ := make([]*Track, 0, len(p.Queue)+1)
	newQ = append(newQ, p.Queue[:toIdx]...)
	newQ = append(newQ, item)
	newQ = append(newQ, p.Queue[toIdx:]...)
	p.Queue = newQ

	p.touchQueue(memberId)
	return true
}

func (p *PlaybackState) Step(memberId *string, delta int, memberName *string) bool {
	target := p.QueueIndex + delta
	if target < 0 || target >= len(p.Queue) {
		return false
	}
	p.SetTrack(memberId, p.Queue[target], 0, true, &target, memberName)
	return true
}

// copyOf keeps a frame from sharing memory with a member who may be renamed
// while the frame is being encoded.
func copyOf(s *string) *string {
	if s == nil {
		return nil
	}
	c := *s
	return &c
}

func (p *PlaybackState) ToWire(serverMs int64) map[string]interface{} {
	var trackWire interface{}
	if p.Track != nil {
		trackWire = p.Track
	}

	return map[string]interface{}{
		"seq":                 p.Seq,
		"track":               trackWire,
		"queueSeq":            p.QueueSeq,
		"queueIndex":          p.QueueIndex,
		"queueLength":         len(p.Queue),
		"isPlaying":           p.IsPlaying,
		"positionMs":          p.PositionMs,
		"anchorMs":            p.AnchorMs,
		"effectivePositionMs": p.PositionAt(serverMs),
		"updatedBy":           copyOf(p.UpdatedBy),
		"startedBy":           copyOf(p.StartedBy),
		"startedByName":       copyOf(p.StartedByName),
		"autoplayEnabled":     p.AutoplayEnabled,
		"updatedAtMs":         p.UpdatedAtMs,
	}
}

// SetAutoplay changes the party-wide AutoPlay choice. It belongs to playback
// state so a replacement AutoPlay supplier can continue after the host leaves.
func (p *PlaybackState) SetAutoplay(memberId *string, enabled bool) {
	if p.AutoplayEnabled == enabled {
		return
	}
	p.AutoplayEnabled = enabled
	p.UpdatedBy = memberId
	p.UpdatedAtMs = clock.NowMs()
}

func (p *PlaybackState) QueueToWire() map[string]interface{} {
	return map[string]interface{}{
		"seq":   p.QueueSeq,
		"index": p.QueueIndex,
		// A copy: the frame is encoded after the party's lock is released, and
		// the queue is edited in place.
		"items": append([]*Track{}, p.Queue...),
	}
}

// Member represents a joined device.
type Member struct {
	MemberId           string  `json:"memberId"`
	UserId             string  `json:"userId"`
	DeviceId           string  `json:"-"`
	DisplayName        string  `json:"displayName"`
	AvatarUrl          *string `json:"avatarUrl,omitempty"`
	Token              string  `json:"-"`
	IsHost             bool    `json:"isHost"`
	Connected          bool    `json:"connected"`
	JoinedAtMs         int64   `json:"joinedAtMs"`
	LastSeenMs         int64   `json:"lastSeenMs"`
	ControlBudget      float64 `json:"-"`
	ControlBudgetAtMs  int64   `json:"-"`
	FrameBudget        float64 `json:"-"`
	FrameBudgetAtMs    int64   `json:"-"`
}

func (m *Member) ToWire() map[string]interface{} {
	return map[string]interface{}{
		"memberId":    m.MemberId,
		"userId":      m.UserId,
		"displayName": m.DisplayName,
		"avatarUrl":   m.AvatarUrl,
		"isHost":      m.IsHost,
		"connected":   m.Connected,
		"joinedAtMs":  m.JoinedAtMs,
		"lastSeenMs":  m.LastSeenMs,
	}
}

// Party holds members and playback state for a single room code.
type Party struct {
	mu         sync.Mutex
	Code       string
	Creator    string // rate-limit key of the address that made it; set once, never sent
	Members    map[string]*Member
	Playback   *PlaybackState
	MaxMembers int
	// HostOnlyControl restricts every playback and queue action to the host.
	//
	// Deliberately on Party rather than on PlaybackState: it changes rarely and
	// PlaybackState.ToWire rides the heartbeat to every device every few
	// seconds. It travels with MaxMembers on the members frame instead, which
	// is only sent when something about the membership actually changes.
	HostOnlyControl bool
	CreatedAtMs     int64
	TouchedAtMs     int64
	EmptySinceMs    *int64
	ended           bool // Last member left. A new room awaiting its first host is also empty.
}

func NewParty(code string) *Party {
	return NewPartyWithMaxMembers(code, config.MaxMembers)
}

func NewPartyWithMaxMembers(code string, maxMembers int) *Party {
	if maxMembers < 2 || maxMembers > 10 {
		maxMembers = 5
	}
	now := clock.NowMs()
	empty := now
	return &Party{
		Code:         code,
		Members:      make(map[string]*Member),
		Playback:     NewPlaybackState(),
		MaxMembers:   maxMembers,
		CreatedAtMs:  now,
		TouchedAtMs:  now,
		EmptySinceMs: &empty,
	}
}

func (p *Party) Lock()   { p.mu.Lock() }
func (p *Party) Unlock() { p.mu.Unlock() }

func (p *Party) Touch() {
	p.TouchedAtMs = clock.NowMs()
}

func (p *Party) Host() *Member {
	for _, m := range p.Members {
		if m.IsHost {
			return m
		}
	}
	return nil
}

// Join creates a member, or returns the existing one when the device is
// already in the party.
//
// Rejoining has to prove it is the same device session, because the device id
// is derived from the install and is not a secret: anyone who learns it would
// otherwise be handed that member's token — host included. [rejoinToken] is the
// token issued when the membership was created, and a rejoin without a matching
// one is refused rather than quietly creating a second member or taking over the
// first.
//
// The token is deliberately *not* rotated on a successful rejoin. Rotating it
// would make a retry after a lost response fail with the token the client still
// holds, leaving that device locked out until its stale member expires; keeping
// it makes rejoin idempotent, and it is replaced only when the membership itself
// goes away.
func (p *Party) Join(userId, deviceId, displayName string, avatarUrl *string, rejoinToken string) (*Member, error) {
	now := clock.NowMs()
	displayName = clip(displayName, 80)
	avatarUrl = SafeAvatarURL(avatarUrl)
	// Rejoining device check
	for _, m := range p.Members {
		if m.DeviceId == deviceId {
			if subtle.ConstantTimeCompare([]byte(m.Token), []byte(rejoinToken)) != 1 {
				// Nothing is mutated on this path: a wrong or missing credential
				// must leave the membership exactly as it was.
				return nil, NewPartyError(401, "rejoin_denied", "This device is already in that party. Rejoin from the app it was joined from.")
			}
			m.DisplayName = displayName
			m.AvatarUrl = avatarUrl
			m.UserId = userId
			m.LastSeenMs = now
			p.Touch()
			return m, nil
		}
	}

	if len(p.Members) >= p.MaxMembers {
		return nil, NewPartyError(409, "party_full", fmt.Sprintf("This party is full (%d devices).", p.MaxMembers))
	}

	m := &Member{
		MemberId:          randomHex(8),
		UserId:            userId,
		DeviceId:          deviceId,
		DisplayName:       displayName,
		AvatarUrl:         avatarUrl,
		Token:             randomToken(24),
		IsHost:            len(p.Members) == 0,
		Connected:         false,
		JoinedAtMs:        now,
		LastSeenMs:        now,
		ControlBudget:     config.ControlRatePerSecond,
		ControlBudgetAtMs: now,
		FrameBudget:       config.FrameRatePerSecond,
		FrameBudgetAtMs:   now,
	}
	p.Members[m.MemberId] = m
	p.Touch()
	return m, nil
}

func (p *Party) SetMaxMembers(member *Member, maxMembers int) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host can change the party size.")
	}
	if maxMembers < 2 || maxMembers > 10 {
		return NewPartyError(422, "invalid_capacity", "Party size must be between 2 and 10.")
	}
	if maxMembers < len(p.Members) {
		return NewPartyError(409, "party_too_small", "Party size cannot be smaller than the current member count.")
	}
	p.MaxMembers = maxMembers
	p.Touch()
	return nil
}

// SetHostOnlyControl restricts the music to the host, or hands it back to
// everyone. Host-only, like SetMaxMembers: a listener who could turn this off
// is not restricted by it.
func (p *Party) SetHostOnlyControl(member *Member, enabled bool) error {
	if !member.IsHost {
		return NewPartyError(403, "host_only", "Only the host can change who controls the music.")
	}
	if p.HostOnlyControl == enabled {
		return nil
	}
	p.HostOnlyControl = enabled
	p.Touch()
	return nil
}

// MayControl reports whether this member is allowed to drive playback and the
// queue right now.
//
// The host always may. Everyone else may until the host says otherwise — which
// is the behaviour this feature shipped with and stays the default for a party
// that never touches the setting.
func (p *Party) MayControl(member *Member) bool {
	return !p.HostOnlyControl || member.IsHost
}

func (p *Party) Authenticate(token string) (*Member, error) {
	for _, m := range p.Members {
		if subtle.ConstantTimeCompare([]byte(m.Token), []byte(token)) == 1 {
			return m, nil
		}
	}
	return nil, NewPartyError(401, "bad_token", "This device is not a member of that party.")
}

// IsMember reports whether m is still in the party, for a socket that outlives
// the membership it was opened with.
func (p *Party) IsMember(m *Member) bool {
	return p.Members[m.MemberId] == m
}

func (p *Party) Remove(memberId string) *Member {
	m, ok := p.Members[memberId]
	if !ok {
		return nil
	}
	delete(p.Members, memberId)
	if len(p.Members) == 0 {
		p.ended = true
	}
	if m.IsHost && len(p.Members) > 0 {
		nextHost(p.Members).IsHost = true
	}
	p.Touch()
	p.refreshEmptiness()
	return m
}

// nextHost is whoever has been here longest, preferring someone who is online:
// handing the party to a device that has dropped off leaves nobody in charge.
func nextHost(members map[string]*Member) *Member {
	var best *Member
	for _, m := range members {
		if best == nil ||
			(m.Connected && !best.Connected) ||
			(m.Connected == best.Connected && (m.JoinedAtMs < best.JoinedAtMs ||
				(m.JoinedAtMs == best.JoinedAtMs && m.MemberId < best.MemberId))) {
			best = m
		}
	}
	return best
}

func (p *Party) SpendControlBudget(member *Member) bool {
	now := clock.NowMs()
	elapsedS := float64(now-member.ControlBudgetAtMs) / 1000.0
	if elapsedS < 0 {
		elapsedS = 0
	}
	member.ControlBudget = member.ControlBudget + elapsedS*config.ControlRatePerSecond
	if member.ControlBudget > config.ControlRatePerSecond {
		member.ControlBudget = config.ControlRatePerSecond
	}
	member.ControlBudgetAtMs = now
	if member.ControlBudget < 1.0 {
		return false
	}
	member.ControlBudget -= 1.0
	return true
}

// SpendFrameBudget limits every received WebSocket frame, not just controls.
// This prevents ping/sync frames from bypassing the control rate limit.
func (p *Party) SpendFrameBudget(member *Member) bool {
	now := clock.NowMs()
	elapsedS := float64(now-member.FrameBudgetAtMs) / 1000.0
	if elapsedS < 0 {
		elapsedS = 0
	}
	member.FrameBudget += elapsedS * config.FrameRatePerSecond
	if member.FrameBudget > config.FrameRatePerSecond {
		member.FrameBudget = config.FrameRatePerSecond
	}
	member.FrameBudgetAtMs = now
	if member.FrameBudget < 1.0 {
		return false
	}
	member.FrameBudget -= 1.0
	return true
}

func (p *Party) MarkConnected(member *Member, connected bool) {
	member.Connected = connected
	member.LastSeenMs = clock.NowMs()
	p.Touch()
	p.refreshEmptiness()
}

func (p *Party) refreshEmptiness() {
	anyConn := false
	for _, m := range p.Members {
		if m.Connected {
			anyConn = true
			break
		}
	}
	if anyConn {
		p.EmptySinceMs = nil
	} else if p.EmptySinceMs == nil {
		now := clock.NowMs()
		p.EmptySinceMs = &now
	}
}

func (p *Party) ExpiredMembers(now int64) []*Member {
	var expired []*Member
	for _, m := range p.Members {
		if !m.Connected && now-m.LastSeenMs > config.DisconnectGraceMs {
			expired = append(expired, m)
		}
	}
	return expired
}

func (p *Party) IsExpired(now int64) bool {
	if p.ended || now-p.CreatedAtMs > config.PartyMaxAgeMs {
		return true
	}
	if p.EmptySinceMs != nil {
		return now-*p.EmptySinceMs > config.EmptyPartyTTLMs
	}
	return false
}

func (p *Party) ToWire() map[string]interface{} {
	now := clock.NowMs()
	membersList := make([]*Member, 0, len(p.Members))
	for _, m := range p.Members {
		membersList = append(membersList, m)
	}
	sort.Slice(membersList, func(i, j int) bool {
		return membersList[i].JoinedAtMs < membersList[j].JoinedAtMs
	})

	membersWire := make([]map[string]interface{}, 0, len(membersList))
	for _, m := range membersList {
		membersWire = append(membersWire, m.ToWire())
	}

	return map[string]interface{}{
		"code":            p.Code,
		"createdAtMs":     p.CreatedAtMs,
		"maxMembers":      p.MaxMembers,
		"hostOnlyControl": p.HostOnlyControl,
		"members":         membersWire,
		"playback":        p.Playback.ToWire(now),
		"queue":           p.Playback.QueueToWire(),
		"serverMs":        now,
	}
}

// PartyStore holds all live parties in process memory.
type PartyStore struct {
	mu      sync.RWMutex
	parties map[string]*Party
}

func NewPartyStore() *PartyStore {
	return &PartyStore{
		parties: make(map[string]*Party),
	}
}

func (s *PartyStore) Len() int {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return len(s.parties)
}

// MemberCount is the number of members across every live party. Parties are
// copied out first so no party lock is ever taken under the store lock.
func (s *PartyStore) MemberCount() int {
	s.mu.RLock()
	parties := make([]*Party, 0, len(s.parties))
	for _, p := range s.parties {
		parties = append(parties, p)
	}
	s.mu.RUnlock()
	total := 0
	for _, p := range parties {
		p.mu.Lock()
		total += len(p.Members)
		p.mu.Unlock()
	}
	return total
}

func (s *PartyStore) Create() (*Party, error) {
	return s.CreateWithLimit(0)
}

// CreateWithLimit atomically rejects creation once the service-wide room limit
// is reached. A non-positive limit means unlimited (used by unit tests).
func (s *PartyStore) CreateWithLimit(maxParties int) (*Party, error) {
	return s.CreateWithLimits(maxParties, config.MaxMembers, "")
}

// CreateWithLimits also caps how many live parties one creator (an address) may
// have, so nobody can take every room. An empty creator is not counted.
func (s *PartyStore) CreateWithLimits(maxParties, maxMembers int, creator string) (*Party, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if maxParties > 0 && len(s.parties) >= maxParties {
		return nil, NewPartyError(503, "server_full", "The party server is busy. Please try again in a few minutes.")
	}

	if creator != "" && config.MaxPartiesPerAddress > 0 {
		own := 0
		for _, p := range s.parties {
			if p.Creator == creator {
				own++
			}
		}
		if own >= config.MaxPartiesPerAddress {
			return nil, NewPartyError(429, "too_many_parties", "There are already several parties from this network. Please end one first.")
		}
	}

	for i := 0; i < 12; i++ {
		code := codes.NewCode()
		if _, exists := s.parties[code]; !exists {
			p := NewPartyWithMaxMembers(code, maxMembers)
			p.Creator = creator
			s.parties[code] = p
			return p, nil
		}
	}
	return nil, NewPartyError(503, "code_exhausted", "Could not allocate a party code.")
}

func (s *PartyStore) Get(code string) (*Party, error) {
	norm := codes.Normalise(code)
	s.mu.RLock()
	p, ok := s.parties[norm]
	s.mu.RUnlock()
	if !ok {
		return nil, NewPartyError(404, "no_such_party", "No party with that code.")
	}
	return p, nil
}

func (s *PartyStore) Find(code string) *Party {
	norm := codes.Normalise(code)
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.parties[norm]
}

func (s *PartyStore) Drop(code string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	delete(s.parties, code)
}

func (s *PartyStore) All() []*Party {
	s.mu.RLock()
	defer s.mu.RUnlock()
	res := make([]*Party, 0, len(s.parties))
	for _, p := range s.parties {
		res = append(res, p)
	}
	return res
}

// Sweep removes members and parties that have been gone too long. Party locks are
// taken one at a time and never under the store lock, so one busy party cannot
// hold up looking up all the others.
func (s *PartyStore) Sweep(now int64) []*Party {
	var changed []*Party
	for _, party := range s.All() {
		party.Lock()
		gone := party.ExpiredMembers(now)
		for _, m := range gone {
			party.Remove(m.MemberId)
		}
		expired := party.IsExpired(now)
		if expired {
			// Nobody who looked it up a moment ago may still bring it back.
			party.ended = true
		}
		party.Unlock()

		if expired {
			s.Drop(party.Code)
		} else if len(gone) > 0 {
			changed = append(changed, party)
		}
	}
	return changed
}

func randomHex(n int) string {
	b := make([]byte, n)
	rand.Read(b)
	return hex.EncodeToString(b)
}

func randomToken(n int) string {
	b := make([]byte, n)
	rand.Read(b)
	return hex.EncodeToString(b)
}
