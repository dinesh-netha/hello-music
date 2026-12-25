package hub

import (
	"encoding/json"
	"errors"
	"sync"
	"time"

	"github.com/gorilla/websocket"
)

const (
	writeTimeout = 5 * time.Second
	// A client that falls this far behind is dropped; the apps reconnect and are
	// sent the whole state again. Both limits are far above what a phone on a
	// slow network ever has waiting.
	maxPendingFrames = 128
	maxPendingBytes  = 1 << 20
)

var (
	errClosed   = errors.New("socket is closed")
	errTooSlow  = errors.New("socket fell too far behind")
	closeNotice = websocket.FormatCloseMessage(websocket.CloseNormalClosure, "")
)

// SafeConn is one client's socket with its own outgoing queue.
//
// Nothing that sends to a client ever waits for the network: WriteJSON encodes
// the frame, queues it and returns, and one goroutine per socket does the
// writing. So a frame may be sent while holding a party's lock, and a client
// that stopped reading holds up nobody but itself.
type SafeConn struct {
	conn *websocket.Conn
	wake chan struct{}

	mu      sync.Mutex
	pending [][]byte
	bytes   int
	closing bool
}

func NewSafeConn(conn *websocket.Conn) *SafeConn {
	s := &SafeConn{conn: conn, wake: make(chan struct{}, 1)}
	go s.writeLoop()
	return s
}

// WriteJSON queues v, encoded before returning so the caller may change it
// afterwards. It never blocks on the network.
func (s *SafeConn) WriteJSON(v interface{}) error {
	frame, err := json.Marshal(v)
	if err != nil {
		return err
	}
	return s.enqueue(frame)
}

func (s *SafeConn) enqueue(frame []byte) error {
	s.mu.Lock()
	if s.closing {
		s.mu.Unlock()
		return errClosed
	}
	behind := len(s.pending) >= maxPendingFrames ||
		(len(s.pending) > 0 && s.bytes+len(frame) > maxPendingBytes)
	if behind {
		s.closing = true
		s.pending, s.bytes = nil, 0
		s.mu.Unlock()
		s.signal()
		// Closing the socket also releases a write that is stuck on it.
		_ = s.conn.Close()
		return errTooSlow
	}
	s.pending = append(s.pending, frame)
	s.bytes += len(frame)
	s.mu.Unlock()
	s.signal()
	return nil
}

// Close sends what is already queued and then closes the socket. It returns at
// once; a client that is not reading is cut off after the write timeout.
func (s *SafeConn) Close() error {
	s.mu.Lock()
	s.closing = true
	s.mu.Unlock()
	s.signal()
	return nil
}

func (s *SafeConn) signal() {
	select {
	case s.wake <- struct{}{}:
	default:
	}
}

func (s *SafeConn) writeLoop() {
	defer s.conn.Close()
	for range s.wake {
		for {
			s.mu.Lock()
			if len(s.pending) == 0 {
				closing := s.closing
				s.mu.Unlock()
				if closing {
					_ = s.conn.WriteControl(websocket.CloseMessage, closeNotice, time.Now().Add(time.Second))
					return
				}
				break
			}
			frame := s.pending[0]
			s.pending[0] = nil
			s.pending = s.pending[1:]
			s.bytes -= len(frame)
			s.mu.Unlock()

			_ = s.conn.SetWriteDeadline(time.Now().Add(writeTimeout))
			if err := s.conn.WriteMessage(websocket.TextMessage, frame); err != nil {
				s.mu.Lock()
				s.closing = true
				s.pending, s.bytes = nil, 0
				s.mu.Unlock()
				return
			}
		}
	}
}

// Hub coordinates active WebSocket connections across rooms.
type Hub struct {
	mu      sync.RWMutex
	sockets map[string]map[string]*SafeConn // code -> memberId -> SafeConn
}

func NewHub() *Hub {
	return &Hub{
		sockets: make(map[string]map[string]*SafeConn),
	}
}

// Attach makes conn the member's socket, closing the one it replaces.
func (h *Hub) Attach(code, memberId string, conn *websocket.Conn) *SafeConn {
	sc := NewSafeConn(conn)
	h.mu.Lock()
	room, ok := h.sockets[code]
	if !ok {
		room = make(map[string]*SafeConn)
		h.sockets[code] = room
	}
	prev := room[memberId]
	room[memberId] = sc
	h.mu.Unlock()

	if prev != nil {
		_ = prev.Close()
	}
	return sc
}

// Detach forgets sc and reports whether it was still the member's socket. It is
// not when the member has already reconnected: then the old socket's end says
// nothing about whether they are online.
func (h *Hub) Detach(code, memberId string, sc *SafeConn) bool {
	h.mu.Lock()
	defer h.mu.Unlock()

	room := h.sockets[code]
	if room == nil || room[memberId] != sc {
		return false
	}
	delete(room, memberId)
	if len(room) == 0 {
		delete(h.sockets, code)
	}
	return true
}

func (h *Hub) DropParty(code string) {
	h.mu.Lock()
	room := h.sockets[code]
	delete(h.sockets, code)
	h.mu.Unlock()

	for _, sc := range room {
		_ = sc.Close()
	}
}

func (h *Hub) MembersOnline(code string) []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	room := h.sockets[code]
	if room == nil {
		return nil
	}
	members := make([]string, 0, len(room))
	for mid := range room {
		members = append(members, mid)
	}
	return members
}

func (h *Hub) ActiveCodes() []string {
	h.mu.RLock()
	defer h.mu.RUnlock()

	codes := make([]string, 0, len(h.sockets))
	for c := range h.sockets {
		codes = append(codes, c)
	}
	return codes
}

func (h *Hub) member(code, memberId string) *SafeConn {
	h.mu.RLock()
	defer h.mu.RUnlock()
	return h.sockets[code][memberId]
}

func (h *Hub) Send(code, memberId string, payload interface{}) {
	if target := h.member(code, memberId); target != nil {
		_ = target.WriteJSON(payload)
	}
}

// CloseMember ends a member's socket after sending what is queued for it.
func (h *Hub) CloseMember(code, memberId string) {
	if target := h.member(code, memberId); target != nil {
		_ = target.Close()
	}
}

// Broadcast queues payload for everyone in the room but skipMemberId. The frame
// is encoded once, before returning.
func (h *Hub) Broadcast(code string, payload interface{}, skipMemberId string) {
	h.mu.RLock()
	targets := make([]*SafeConn, 0, len(h.sockets[code]))
	for mid, sc := range h.sockets[code] {
		if mid != skipMemberId {
			targets = append(targets, sc)
		}
	}
	h.mu.RUnlock()
	if len(targets) == 0 {
		return
	}

	frame, err := json.Marshal(payload)
	if err != nil {
		return
	}
	for _, sc := range targets {
		_ = sc.enqueue(frame)
	}
}
