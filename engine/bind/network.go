package bind

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"strings"
	"sync"
)

// The engine's requests to the server are made by the app, so that they use the
// system's network: its proxies, its certificates, and what the app says of both.

// Exchange is one request that the app makes. Go calls Begin once, then Read, and
// Stop from any thread at any time, also more than once: it ends the two.
type Exchange interface {
	// Begin sends the request, with what Body gives, and waits for the begin of the
	// answer: a head, as JSON.
	Begin(body *Body) (string, error)
	// Read waits for more of the answer. None is its end; one that broke off is an
	// error.
	Read() ([]byte, error)
	Stop()
}

// head is the begin of an answer.
type head struct {
	Status int               `json:"status"`
	Header map[string]string `json:"header"`
}

// Body is what a request carries, for the app to read.
type Body struct {
	mu   sync.Mutex
	from io.ReadCloser
}

// Read answers with the next bytes, at most so many, and with none at the end.
// After an error there is no more to be had, and what was sent is not whole.
func (b *Body) Read(most int) ([]byte, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.from == nil {
		return nil, fault("closed")
	}
	into := make([]byte, min(max(most, 1), chunk))
	n, err := io.ReadAtLeast(b.from, into, 1)
	if errors.Is(err, io.EOF) {
		err = nil
	}
	return into[:n], faultOf(err)
}

func (b *Body) close() {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.from != nil {
		b.from.Close()
		b.from = nil
	}
}

type transport struct{ app App }

// Errors of the app's are not passed on as they are: a system may put the address
// into one.
var errNoAnswer, errBrokeOff = errors.New("no answer"), errors.New("the answer broke off")

func (t transport) RoundTrip(req *http.Request) (*http.Response, error) {
	length := req.ContentLength
	from := req.Body
	if from == nil || from == http.NoBody {
		from, length = io.NopCloser(strings.NewReader("")), 0
	} else if length == 0 {
		length = -1
	}
	body := &Body{from: from}
	header := map[string]string{}
	for name, v := range req.Header {
		header[name] = strings.Join(v, ", ")
	}
	ctx := req.Context()
	x, err := t.app.Exchange(req.Method, req.URL.String(), encode(header), length)
	if err != nil {
		body.close()
		return nil, errNoAnswer
	}
	un := context.AfterFunc(ctx, x.Stop)
	type begun struct {
		head string
		err  error
	}
	did := make(chan begun, 1)
	go func() {
		head, err := x.Begin(body)
		body.close()
		did <- begun{head, err}
	}()
	var b begun
	select {
	case b = <-did:
	case <-ctx.Done():
		// The app may take its time to notice.
		return nil, context.Cause(ctx)
	}
	var h head
	if b.err != nil || json.Unmarshal([]byte(b.head), &h) != nil || h.Status == 0 {
		un()
		x.Stop()
		if ctx.Err() != nil {
			return nil, context.Cause(ctx)
		}
		return nil, errNoAnswer
	}
	out := &http.Response{StatusCode: h.Status, Status: http.StatusText(h.Status), Proto: "HTTP/1.1", ProtoMajor: 1, ProtoMinor: 1, Header: http.Header{}, ContentLength: -1, Request: req}
	for name, v := range h.Header {
		out.Header.Set(name, v)
	}
	out.Body = &incoming{x: x, ctx: ctx, un: un}
	return out, nil
}

// incoming is the body of an answer. Only one reads it.
type incoming struct {
	x    Exchange
	ctx  context.Context
	un   func() bool
	rest []byte
	end  error
}

func (r *incoming) Read(p []byte) (int, error) {
	if len(p) == 0 {
		return 0, nil
	}
	if len(r.rest) == 0 && r.end == nil {
		more, err := r.x.Read()
		switch {
		case r.ctx.Err() != nil:
			r.end = context.Cause(r.ctx)
		case err != nil:
			r.end = errBrokeOff
		case len(more) == 0:
			r.end = io.EOF
		}
		if r.end == nil {
			r.rest = more
		}
	}
	if len(r.rest) == 0 {
		return 0, r.end
	}
	n := copy(p, r.rest)
	r.rest = r.rest[n:]
	return n, nil
}

func (r *incoming) Close() error {
	r.un()
	r.x.Stop()
	return nil
}
