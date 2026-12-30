// Package bind is Core's engine for a phone (petalbook.app/core/client/phone) as
// gomobile can offer it to Kotlin: strings, bytes, numbers, and errors that are
// one word. It decides nothing itself. A call waits until it is done, so none
// belongs on the app's main thread but State, Metered and those of the pause.
//
// No panic is caught here. One in the middle of a write ends the app, and the
// next start goes on from what is on the disk; what only reads is caught by
// phone.Handle.
package bind

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"os"

	"petalbook.app/core/client/copies"
	"petalbook.app/core/client/phone"
	"petalbook.app/core/client/phone/wire"
)

// App is the app's side. Its methods are called from any thread.
type App interface {
	// Token answers with a tokenAnswer as JSON. fresh says that the server did not
	// take the last one.
	Token(fresh bool) (string, error)
	// Changed says that State is another now.
	Changed()
	// Exchange begins nothing yet: a request of the engine's, for the app to make
	// (network.go). header is JSON, length that of the body, -1 when it is not
	// known. URL and header hold the person's token: they are for no log.
	Exchange(method, url, header string, length int64) (Exchange, error)
	// Log is a line for the system's log, with nothing of the person's in it.
	Log(isError bool, line string)
}

// tokenAnswer is a token, or how the sign-in ended. Neither is no token now.
type tokenAnswer struct {
	Token string `json:"token"`
	Ended *struct {
		Code   string   `json:"code"`
		Copies string   `json:"copies"`
		Remove []string `json:"remove"`
	} `json:"ended"`
}

// options are those of Open, as JSON.
type options struct {
	Dir     string `json:"dir"`
	Origin  string `json:"origin"`
	Person  string `json:"person"`
	Device  string `json:"device"`
	Version string `json:"version"` // of the app
	Engine  string `json:"engine"`  // Core's commit
	Bridge  int    `json:"bridge"`
	Metered bool   `json:"metered"`
	Writes  bool   `json:"writes"` // phone.Options.Writes
	Temp    string `json:"temp"`   // a folder of the app's: Go takes one that no app may write to
}

// fault is an error as the app gets it: a word, and never what Core says, which
// may name files and addresses.
type fault string

func (f fault) Error() string { return string(f) }

func faultOf(err error) error {
	if err == nil {
		return nil
	}
	return fault(word(err))
}

func word(err error) string {
	switch {
	case errors.Is(err, phone.ErrOtherPerson):
		return "other_person"
	case errors.Is(err, phone.ErrOpen):
		return "open"
	case errors.Is(err, phone.ErrClosed), errors.Is(err, copies.ErrClosed), errors.Is(err, io.ErrClosedPipe):
		return "closed"
	case errors.Is(err, copies.ErrPaused):
		return "paused"
	case errors.Is(err, errLeft):
		return "left"
	case errors.Is(err, copies.ErrUnsent):
		return "unsent"
	case errors.Is(err, copies.ErrNoCopy):
		return "no_copy"
	// Core's own error for it is not to be had from outside. Before a full disk, which would pass.
	case wire.FaultOf(context.Background(), err).Word == "newer":
		return "newer"
	case errors.Is(err, copies.ErrDiskFull):
		return "disk_full"
	case errors.As(err, new(*copies.Ended)):
		return "ended"
	case errors.As(err, new(*copies.Refusal)):
		return "refused"
	case errors.As(err, new(*copies.Unavailable)):
		return "offline"
	case errors.Is(err, context.Canceled), errors.Is(err, context.DeadlineExceeded):
		return "cancelled"
	}
	return "failed"
}

// Engine is an account that is open.
type Engine struct{ e *phone.Engine }

// Open opens the account, or makes it. It asks no server.
func Open(with string, app App) (*Engine, error) {
	var o options
	if err := json.Unmarshal([]byte(with), &o); err != nil {
		return nil, fault("failed")
	}
	if err := os.Setenv("TMPDIR", o.Temp); err != nil {
		return nil, fault("failed")
	}
	log := slog.New(logger{app: app})
	e, err := phone.Open(context.Background(), phone.Options{Dir: o.Dir, Origin: o.Origin, Person: o.Person, Device: o.Device, Metered: o.Metered, Writes: o.Writes,
		Host: host{app}, Transport: transport{app}, Changed: app.Changed, Logger: log,
		Client: copies.Client{Platform: "android", Version: o.Version, OS: "android", Bridge: o.Bridge, Engine: o.Engine}})
	if err != nil {
		log.Error("the engine does not open", "error", err)
		return nil, faultOf(err)
	}
	return &Engine{e}, nil
}

type host struct{ app App }

func (h host) Token(ctx context.Context, fresh bool) (string, error) {
	type said struct {
		text string
		err  error
	}
	answer := make(chan said, 1)
	go func() {
		text, err := h.app.Token(fresh)
		answer <- said{text, err}
	}()
	var a tokenAnswer
	select {
	case s := <-answer:
		if s.err != nil || json.Unmarshal([]byte(s.text), &a) != nil {
			return "", errors.New("the app has no token now")
		}
	case <-ctx.Done():
		return "", ctx.Err()
	}
	switch {
	case a.Ended != nil:
		return "", &phone.Ended{Code: a.Ended.Code, Copies: a.Ended.Copies, Remove: a.Ended.Remove}
	case a.Token == "":
		return "", errors.New("the app has no token now")
	}
	return a.Token, nil
}

// Close closes the engine.
func (e *Engine) Close() error { return faultOf(e.e.Close(context.Background())) }

// errLeft: the account is signed out, and the last of its files go with the next
// Open of any account, or with Forget.
var errLeft = errors.New("not all files of the account are deleted yet")

var ways = map[string]copies.Leaving{"": copies.NotAsked, "send": copies.SendFirst, "export": copies.ExportFirst, "discard": copies.DiscardThem, "everything": copies.Everything}

// SignOut deletes what is kept of the account (phone.SignOut), and closes the
// engine. how is one of ways, and exportTo a new folder for "export". After "left" the account is gone too; after any
// other error nothing was deleted, and the engine goes on.
func (e *Engine) SignOut(how, exportTo string) error {
	way, ok := ways[how]
	if !ok {
		return fault("failed")
	}
	err := e.e.SignOut(context.Background(), way, exportTo)
	if err != nil && !errors.Is(err, phone.ErrClosed) && e.isOver() {
		err = errors.Join(errLeft, err)
	}
	return faultOf(err)
}

func (e *Engine) isOver() bool {
	a, err := e.e.Handle(context.Background(), phone.Request{Method: http.MethodHead, Path: "/device/api/session"})
	if err != nil {
		return errors.Is(err, phone.ErrClosed)
	}
	a.Body.Close()
	return false
}

// Forget is SignOut for an account that is not open.
func Forget(dir, origin, person, how, exportTo string) error {
	way, ok := ways[how]
	if !ok {
		return fault("failed")
	}
	return faultOf(phone.Forget(context.Background(), dir, origin, person, way, exportTo))
}

// Keep keeps a space of the server on the device from now on.
func (e *Engine) Keep(space string) error {
	_, err := e.e.Keep(context.Background(), space)
	return faultOf(err)
}

// Drop deletes a copy (phone.Drop). One that is not there is dropped already.
func (e *Engine) Drop(space string, sure bool) error {
	if err := e.e.Drop(context.Background(), space, sure); err != nil && !errors.Is(err, copies.ErrNoCopy) {
		return faultOf(err)
	}
	return nil
}

// Export writes what of a copy is only on this device to a new folder, and deletes
// nothing (phone.Export).
func (e *Engine) Export(id, dir string) error {
	return faultOf(e.e.Export(context.Background(), id, dir))
}

// State is what there is to say of the copies, as JSON: {"spaces": [{"id",
// "space", "name", "state", "unsent", "aside", "all"}]}. All is the rest of it, to see whether
// anything changed.
func (e *Engine) State() string {
	type space struct {
		ID     string           `json:"id"`
		Space  string           `json:"space"`
		Name   string           `json:"name"`
		State  string           `json:"state"`
		Unsent int              `json:"unsent"`
		Aside  int              `json:"aside"`
		All    phone.SpaceState `json:"all"`
	}
	spaces := []space{}
	for _, s := range e.e.State().Spaces {
		spaces = append(spaces, space{s.ID, s.Space, s.Name, s.State, s.Unsent, s.Aside, s})
	}
	return encode(map[string]any{"spaces": spaces})
}

// Metered comes before the NetworkBack of the same change.
func (e *Engine) Metered(on bool) { e.e.Metered(on) }
func (e *Engine) NetworkBack()    { e.e.Event(phone.NetworkBack) }
func (e *Engine) SignedInAgain()  { e.e.Event(phone.SignedInAgain) }

// InFront ends a pause, and the server is asked.
func (e *Engine) InFront() { e.e.Event(phone.InFront) }

// InBackground pauses the engine. It does not wait for the step that is being
// written: that has the time until Android stops the app, and goes on after it.
func (e *Engine) InBackground() { e.e.Event(phone.InBackground) }

// Answer is the engine's answer to a request of the page. The app closes it.
type Answer struct {
	Status int
	Header string // JSON
	body   io.ReadCloser
}

// Handle answers a request of the page. header is JSON, body all of it. After an
// error a write may have been made or not.
func (e *Engine) Handle(method, path, header string, body []byte) (*Answer, error) {
	return handle(e.e.Handle, method, path, header, body)
}

func handle(asks func(context.Context, phone.Request) (*phone.Response, error), method, path, header string, body []byte) (*Answer, error) {
	r := phone.Request{Method: method, Path: path, Body: body}
	if err := json.Unmarshal([]byte(header), &r.Header); err != nil {
		return nil, fault("failed")
	}
	a, err := asks(context.Background(), r)
	if err != nil {
		return nil, faultOf(err)
	}
	return &Answer{Status: a.Status, Header: encode(a.Header), body: a.Body}, nil
}

// chunk is the most that one Read answers with.
const chunk = 256 << 10

// Read answers with the next bytes, at most so many, and with none at the end.
func (a *Answer) Read(most int) ([]byte, error) {
	into := make([]byte, min(max(most, 1), chunk))
	n, err := io.ReadAtLeast(a.body, into, 1)
	if errors.Is(err, io.EOF) {
		err = nil
	}
	return into[:n], faultOf(err)
}

// Close closes it, read to its end or not, from any thread and more than once.
func (a *Answer) Close() { a.body.Close() }

func encode(v any) string {
	out, err := json.Marshal(v)
	if err != nil {
		panic(err) // strings, numbers and lists of them
	}
	return string(out)
}
