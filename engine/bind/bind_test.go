package bind

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"io/fs"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"testing"
	"time"

	"petalbook.app/core/client/copies"
	"petalbook.app/core/client/copies/copiestest"
	"petalbook.app/core/client/phone"
)

// app is an app around the binding.
type app struct {
	t       *testing.T
	mu      sync.Mutex
	token   string // the answer, as JSON
	fresh   []bool
	log     []string
	changes atomic.Int64
	open    atomic.Int64 // exchanges that were not stopped
}

func newApp(t *testing.T) *app {
	a := &app{t: t, token: `{}`}
	t.Cleanup(func() {
		for end := time.Now().Add(5 * time.Second); a.open.Load() > 0 && time.Now().Before(end); time.Sleep(5 * time.Millisecond) {
		}
		if n := a.open.Load(); n != 0 {
			t.Errorf("%d requests are left", n)
		}
	})
	return a
}

func (a *app) says(token string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.token, a.fresh = token, nil
}

func (a *app) Token(fresh bool) (string, error) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.fresh = append(a.fresh, fresh)
	return a.token, nil
}
func (a *app) Changed() { a.changes.Add(1) }
func (a *app) Log(_ bool, line string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.log = append(a.log, line)
}

type exchange struct {
	a    *app
	req  *http.Request
	stop context.CancelFunc
	once sync.Once
	resp *http.Response
	long int64
}

func (a *app) Exchange(method, url, header string, length int64) (Exchange, error) {
	ctx, stop := context.WithCancel(context.Background())
	req, err := http.NewRequestWithContext(ctx, method, url, nil)
	if err != nil {
		stop()
		return nil, err
	}
	var h map[string]string
	if err := json.Unmarshal([]byte(header), &h); err != nil {
		a.t.Error(err)
	}
	for k, v := range h {
		req.Header.Set(k, v)
	}
	a.open.Add(1)
	return &exchange{a: a, req: req, stop: stop, long: length}, nil
}

func (x *exchange) Begin(body *Body) (string, error) {
	var all []byte
	for {
		part, err := body.Read(1000)
		if err != nil {
			return "", err
		}
		if len(part) == 0 {
			break
		}
		all = append(all, part...)
	}
	if x.long >= 0 && int64(len(all)) != x.long {
		x.a.t.Errorf("%d bytes, not %d", len(all), x.long)
	}
	x.req.Body, x.req.ContentLength = io.NopCloser(bytes.NewReader(all)), int64(len(all))
	resp, err := http.DefaultTransport.RoundTrip(x.req)
	if err != nil {
		return "", err
	}
	x.resp = resp
	h := head{Status: resp.StatusCode, Header: map[string]string{}}
	for k := range resp.Header {
		h.Header[k] = resp.Header.Get(k)
	}
	return encode(h), nil
}

func (x *exchange) Read() ([]byte, error) {
	into := make([]byte, 700)
	n, err := io.ReadAtLeast(x.resp.Body, into, 1)
	if errors.Is(err, io.EOF) {
		err = nil
	}
	return into[:n], err
}

func (x *exchange) Stop() { x.once.Do(func() { x.stop(); x.a.open.Add(-1) }) }

func is(t *testing.T, err error, word string) {
	t.Helper()
	if err == nil && word != "" || err != nil && err.Error() != word {
		t.Fatalf("%v, not %q", err, word)
	}
}

func with(dir, origin, person string, writes bool) string {
	return encode(options{Writes: writes, Dir: dir, Origin: origin, Person: person, Device: "phone", Version: "0.1.0", Engine: "abc123", Bridge: 1, Temp: os.TempDir()})
}

func opened(t *testing.T, a *app, dir, origin, person string) *Engine {
	t.Helper()
	return openedTo(t, a, dir, origin, person, false)
}

func openedTo(t *testing.T, a *app, dir, origin, person string, writes bool) *Engine {
	t.Helper()
	e, err := Open(with(dir, origin, person, writes), a)
	is(t, err, "")
	t.Cleanup(func() { e.Close() })
	return e
}

func state(t *testing.T, e *Engine) phone.State {
	t.Helper()
	return e.e.State()
}

func until(t *testing.T, e *Engine, what string, ok func(phone.State) bool) {
	t.Helper()
	for end := time.Now().Add(30 * time.Second); !ok(state(t, e)); time.Sleep(5 * time.Millisecond) {
		if time.Now().After(end) {
			t.Fatalf("not %s: %+v", what, state(t, e))
		}
	}
}

func kept(s phone.State) bool   { return len(s.Spaces) == 1 && s.Spaces[0].State == copies.StateOK }
func paused(s phone.State) bool { return s.Reason == phone.ReasonPaused }

func get(t *testing.T, e *Engine, path string) (int, string) {
	t.Helper()
	a, err := e.Handle("GET", path, `{"Accept":"*/*"}`, nil)
	is(t, err, "")
	defer a.Close()
	var all strings.Builder
	for {
		part, err := a.Read(1000)
		is(t, err, "")
		if len(part) == 0 {
			return a.Status, all.String()
		}
		if len(part) > 1000 {
			t.Errorf("%d bytes at once", len(part))
		}
		all.Write(part)
	}
}

func server(t *testing.T) (*copiestest.Server, *copiestest.Space, string) {
	srv := copiestest.New(t)
	sp := srv.AddSpace("SPACE00001", "Work", "bo", false)
	sp.Outside(func(root string) {
		text := "---\nid: AAAAAAAAA1\ntitle: One\n---\n" + strings.Repeat("The heliotrope grows.\n", 2000)
		if err := os.WriteFile(filepath.Join(root, "One.md"), []byte(text), 0o644); err != nil {
			t.Fatal(err)
		}
		for _, args := range [][]string{{"add", "-A"}, {"-c", "user.name=T", "-c", "user.email=t@example.org", "commit", "-qm", "outside"}} {
			c := exec.Command("git", args...)
			c.Dir = root
			if out, err := c.CombinedOutput(); err != nil {
				t.Fatalf("%v: %s", err, out)
			}
		}
	})
	return srv, sp, srv.Token("bo")
}

const page = "/device/api/spaces/SPACE00001/pages/AAAAAAAAA1"

func TestKeptReadWithoutANetworkAndSignedOut(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir := newApp(t), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, dir, srv.URL, "bo")
	_, err := Open(with(dir, srv.URL, "bo", false), a)
	is(t, err, "open")
	is(t, e.Drop(sp.ID, false), "") // there is none
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	if a.changes.Load() == 0 {
		t.Error("no word of a change")
	}
	// The names are what the app reads (EngineKeeperTest).
	if s := `{"spaces":[{"id":"` + sp.ID + `","space":"` + sp.ID + `","name":"Work","state":"ok","unsent":0,"aside":0,"all":{`; !strings.HasPrefix(e.State(), s) {
		t.Errorf("%s, not %s", e.State(), s)
	}
	if c := srv.Clients(); !slices.ContainsFunc(c, func(h string) bool { return strings.HasPrefix(h, "android/0.1.0 (os android; bridge 1; engine abc123") }) {
		t.Errorf("%q", c)
	}

	srv.CloseClientConnections()
	srv.Close()
	for range 2 {
		if status, text := get(t, e, page); status != 200 || strings.Count(text, "heliotrope") < 2000 {
			t.Fatalf("%d, %d bytes", status, len(text))
		}
		// The next start of the app, without a network and without a token.
		is(t, e.Close(), "")
		a.says(`{}`)
		e = opened(t, a, dir, srv.URL, "bo")
	}
	if status, _ := get(t, e, "/elsewhere"); status != 404 {
		t.Errorf("%d", status)
	}
	// Writing is off, whatever the page asks for.
	w, err := e.Handle("PUT", page, `{"Content-Type":"application/json"}`, []byte(`{}`))
	is(t, err, "")
	if w.Status != 403 {
		t.Errorf("%d", w.Status)
	}
	w.Close()

	// Another person finds nothing of it.
	other := opened(t, a, dir, srv.URL, "kim")
	if s := state(t, other); len(s.Spaces) != 0 {
		t.Errorf("%+v", s)
	}
	if status, _ := get(t, other, page); status != 404 {
		t.Errorf("%d", status)
	}
	is(t, other.SignOut("", ""), "")

	is(t, e.SignOut("nonsense", ""), "failed")
	is(t, e.SignOut("send", ""), "") // nothing to send, so no network is needed
	if left, err := os.ReadDir(dir); err != nil || len(left) != 0 {
		t.Errorf("%v %v", left, err)
	}
	_, err = e.Handle("GET", page, `{}`, nil)
	is(t, err, "closed")
	is(t, e.SignOut("", ""), "closed")
}

func ask(t *testing.T, e *Engine, method, path string, body any) (int, map[string]any) {
	t.Helper()
	a, err := e.Handle(method, path, `{"Content-Type":"application/json"}`, []byte(encode(body)))
	is(t, err, "")
	defer a.Close()
	text, err := io.ReadAll(reader{a})
	is(t, err, "")
	if !strings.Contains(a.Header, `"Petalbook-Api":"1"`) {
		t.Errorf("%s", a.Header)
	}
	var said map[string]any
	if len(text) > 0 && json.Unmarshal(text, &said) != nil {
		t.Errorf("%s", text)
	}
	return a.Status, said
}

func files(t *testing.T, dir string) string {
	t.Helper()
	var all strings.Builder
	if err := filepath.WalkDir(dir, func(p string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() {
			return err
		}
		text, err := os.ReadFile(p)
		all.Write(text)
		return err
	}); err != nil {
		t.Fatal(err)
	}
	return all.String()
}

func TestWrittenWithoutANetworkExportedAndGivenUp(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir, out := newApp(t), t.TempDir(), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := openedTo(t, a, dir, srv.URL, "bo", true)
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	srv.CloseClientConnections()
	srv.Close()

	_, now := ask(t, e, "GET", page, nil)
	text := "Ümlaut 🌼\n" + strings.Repeat("The marigold grows.\n", 100_000)
	if status, said := ask(t, e, "PUT", page, map[string]any{"baseRev": now["rev"], "meta": now["meta"], "body": text}); status != 200 {
		t.Fatalf("%d %v", status, said)
	}
	// It is on the disk, so the next start has it.
	is(t, e.Close(), "")
	e = openedTo(t, a, dir, srv.URL, "bo", true)
	if _, now = ask(t, e, "GET", page, nil); now["body"] != text {
		t.Errorf("another text")
	}
	if s := state(t, e).Spaces; len(s) != 1 || s[0].Unsent != 1 {
		t.Errorf("%+v", s)
	}
	is(t, e.Export("nowhere", filepath.Join(out, "none")), "no_copy")
	is(t, e.Export(sp.ID, filepath.Join(dir, "within")), "failed")
	is(t, e.Export(sp.ID, filepath.Join(out, "one")), "")
	if !strings.Contains(files(t, filepath.Join(out, "one")), text) {
		t.Error("the text is not in the files")
	}
	is(t, e.SignOut("", ""), "unsent")
	is(t, e.SignOut("export", ""), "failed")
	if s := state(t, e).Spaces; len(s) != 1 || s[0].Unsent != 1 {
		t.Errorf("something is gone: %+v", s)
	}
	is(t, e.SignOut("export", filepath.Join(out, "all")), "")
	if !strings.Contains(files(t, filepath.Join(out, "all", sp.ID)), text) {
		t.Error("the text is not in the files of the sign-out")
	}
	if left, err := os.ReadDir(dir); err != nil || len(left) != 0 {
		t.Errorf("%v %v", left, err)
	}
}

// shown does what the page does: the person sees what is unsent of a space, and
// says "delete".
func shown(t *testing.T, e *Engine, id string) {
	t.Helper()
	of := "/device/api/copies/" + id + "/unsent"
	_, list := ask(t, e, "GET", of, nil)
	if status, said := ask(t, e, "POST", of+"/seen", map[string]any{"seen": list["seen"]}); status != 200 {
		t.Fatalf("%d %v", status, said)
	}
}

// What the app says for the person after "delete": as they were shown it, and
// everything only where nothing could be shown.
func TestGivenUpAsShown(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir := newApp(t), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := openedTo(t, a, dir, srv.URL, "bo", true)
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	e.InBackground() // or it is sent
	write := func(text string) {
		t.Helper()
		_, now := ask(t, e, "GET", page, nil)
		if status, said := ask(t, e, "PUT", page, map[string]any{"baseRev": now["rev"], "meta": now["meta"], "body": text}); status != 200 {
			t.Fatalf("%d %v", status, said)
		}
	}
	write("one\n")
	is(t, e.SignOut("discard", ""), "unsent") // nothing was shown
	shown(t, e, sp.ID)
	write("one and two\n")
	is(t, e.SignOut("discard", ""), "unsent")
	is(t, e.SignOut("everything", ""), "unsent") // it can be looked at
	is(t, e.SignOut("Everything", ""), "failed")
	if s := state(t, e).Spaces; len(s) != 1 || s[0].Unsent != 1 {
		t.Errorf("something is gone: %+v", s)
	}
	is(t, e.Close(), "")
	is(t, Forget(dir, srv.URL, "bo", "discard", ""), "unsent")

	// Damaged: no list can be shown.
	left, err := filepath.Glob(filepath.Join(dir, "*", "local.db*"))
	if err != nil || len(left) == 0 {
		t.Fatalf("%v %v", left, err)
	}
	for _, f := range left {
		if err := os.WriteFile(f, bytes.Repeat([]byte("no database "), 1000), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	is(t, Forget(dir, srv.URL, "bo", "discard", ""), "unsent")
	is(t, Forget(dir, srv.URL, "bo", "everything", ""), "")
	if left, err := os.ReadDir(dir); err != nil || len(left) != 0 {
		t.Errorf("%v %v", left, err)
	}
}

// A copy whose space the server does not have any more is held, with nothing
// unsent in it. Without a network a sign-out that would send says only that it
// cannot, so the app asks once more without a choice.
func TestHeldAtASignOutWithoutANetwork(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir := newApp(t), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, dir, srv.URL, "bo")
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	srv.Delete(sp.ID, true)
	e.InFront()
	until(t, e, "held", func(s phone.State) bool {
		return len(s.Spaces) == 1 && s.Spaces[0].State == copies.StateReadOnly && s.Spaces[0].Unsent == 0
	})
	is(t, e.SignOut("send", ""), "unsent")
	srv.CloseClientConnections()
	srv.Close()
	is(t, e.SignOut("send", ""), "offline")
	is(t, e.SignOut("", ""), "unsent")
	is(t, e.Close(), "")
	is(t, Forget(dir, srv.URL, "bo", "send", ""), "unsent")
	is(t, Forget(dir, srv.URL, "bo", "discard", ""), "unsent") // they were not shown it
	e = openedTo(t, a, dir, srv.URL, "bo", true)
	shown(t, e, sp.ID)
	is(t, e.Close(), "")
	is(t, Forget(dir, srv.URL, "bo", "discard", ""), "")
	if left, err := os.ReadDir(dir); err != nil || len(left) != 0 {
		t.Errorf("%v %v", left, err)
	}
}

func TestForgotten(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir := newApp(t), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, dir, srv.URL, "bo")
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	is(t, Forget(dir, srv.URL, "bo", "", ""), "open")
	is(t, e.Close(), "")
	is(t, Forget(dir, srv.URL, "kim", "", ""), "")
	is(t, Forget(dir, srv.URL, "bo", "", ""), "")
	if left, err := os.ReadDir(dir); err != nil || len(left) != 0 {
		t.Errorf("%v %v", left, err)
	}
}

func TestWhatTheAppSaysOfItsToken(t *testing.T) {
	srv, sp, tok := server(t)
	a := newApp(t)
	e := opened(t, a, t.TempDir(), srv.URL, "bo")
	is(t, e.Keep(sp.ID), "offline")
	a.says(`{"token":"no such"}`)
	is(t, e.Keep(sp.ID), "ended")
	if !slices.Equal(a.fresh[:2], []bool{false, true}) {
		t.Errorf("%v", a.fresh)
	}
	a.says(`{"token":"` + srv.Token("kim") + `"}`)
	is(t, e.Keep(sp.ID), "other_person")
	a.says(`{"token":"` + tok + `"}`)
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	// What the server said of the copies when it ended the sign-in is acted on.
	a.says(`{"ended":{"code":"device_signed_out","copies":"remove"}}`)
	srv.Forget(tok)
	e.InFront()
	until(t, e, "without a copy", func(s phone.State) bool { return len(s.Spaces) == 0 })
}

func TestPausedAndResumed(t *testing.T) {
	srv, sp, tok := server(t)
	a := newApp(t)
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, t.TempDir(), srv.URL, "bo")
	e.InBackground()
	if !paused(state(t, e)) {
		t.Fatal("not paused at once")
	}
	is(t, e.Keep(sp.ID), "paused")
	e.InFront()
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	e.InBackground()
	if status, _ := get(t, e, page); status != 200 {
		t.Errorf("%d: what is here is read in a pause too", status)
	}
}

func TestCutShort(t *testing.T) {
	srv, sp, tok := server(t)
	a := newApp(t)
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, t.TempDir(), srv.URL, "bo")
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	begin := func() *Answer {
		r, err := e.Handle("GET", page, `{}`, nil)
		is(t, err, "")
		_, err = r.Read(10)
		is(t, err, "")
		return r
	}
	r := begin()
	r.Close()
	r.Close()
	if _, err := r.Read(10); err == nil {
		t.Error("read after it was closed")
	}
	second := srv.AddSpace("SPACE00002", "Second", "bo", false)
	// The engine closes with an answer open, and under a request to a server that
	// says nothing.
	hold := make(chan struct{})
	srv.Always(copiestest.Register, copiestest.Fault{Before: func() { <-hold }})
	r = begin()
	keep := e.Keep(second.ID) // does not wait for the copy
	time.Sleep(100 * time.Millisecond)
	closed := e.Close()
	close(hold)
	is(t, keep, "")
	is(t, closed, "")
	if _, err := io.Copy(io.Discard, reader{r}); err == nil {
		t.Error("read on after the engine was closed")
	}
	r.Close()
	_, err := e.Handle("GET", page, `{}`, nil)
	is(t, err, "closed")
}

type reader struct{ a *Answer }

func (r reader) Read(p []byte) (int, error) {
	part, err := r.a.Read(len(p))
	if err == nil && len(part) == 0 {
		err = io.EOF
	}
	return copy(p, part), err
}

func TestWords(t *testing.T) {
	for want, err := range map[string]error{
		"unsent":  errors.Join(errors.New("x"), copies.ErrUnsent),
		"left":    errors.Join(errLeft, copies.ErrUnsent),
		"refused": &copies.Refusal{Status: 403, Code: "feature_off", Msg: "off"},
		"failed":  errors.New("/data/user/0/secret"),
	} {
		is(t, faultOf(err), want)
	}
	is(t, faultOf(nil), "")
}

func TestRequestsOfTheApp(t *testing.T) {
	var asked atomic.Int64
	hold := make(chan struct{})
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		asked.Add(1)
		switch r.URL.Path {
		case "/echo":
			w.Header().Set("X-Got", r.Header.Get("X-Say"))
			w.WriteHeader(201)
			io.Copy(w, r.Body)
		case "/breaks":
			w.Header().Set("Content-Length", "5000")
			w.Write(make([]byte, 2000))
			w.(http.Flusher).Flush()
			panic(http.ErrAbortHandler)
		case "/hangs":
			w.Write([]byte("a"))
			w.(http.Flusher).Flush()
			select {
			case <-hold:
			case <-r.Context().Done():
			}
		}
	}))
	defer srv.Close()
	defer close(hold)
	c := http.Client{Transport: transport{newApp(t)}}
	text := strings.Repeat("0123456789", 100_000)
	for _, body := range []io.Reader{strings.NewReader(text), io.MultiReader(strings.NewReader(text))} {
		req, _ := http.NewRequest("POST", srv.URL+"/echo", body)
		req.Header.Set("X-Say", "hello")
		resp, err := c.Do(req)
		if err != nil {
			t.Fatal(err)
		}
		got, err := io.ReadAll(resp.Body)
		resp.Body.Close()
		if err != nil || resp.StatusCode != 201 || string(got) != text || resp.Header.Get("X-Got") != "hello" {
			t.Fatalf("%v %d, %d bytes, %q", err, resp.StatusCode, len(got), resp.Header.Get("X-Got"))
		}
	}
	resp, err := c.Get(srv.URL + "/breaks")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := io.ReadAll(resp.Body); !errors.Is(err, errBrokeOff) {
		t.Errorf("%v: a part is taken for the whole", err)
	}
	resp.Body.Close()
	ctx, cancel := context.WithCancel(t.Context())
	req, _ := http.NewRequestWithContext(ctx, "GET", srv.URL+"/hangs", nil)
	if resp, err = c.Do(req); err != nil {
		t.Fatal(err)
	}
	time.AfterFunc(50*time.Millisecond, cancel)
	if _, err := io.ReadAll(resp.Body); !errors.Is(err, context.Canceled) {
		t.Errorf("%v", err)
	}
	resp.Body.Close()
	// One that is over before it begins, and one to nobody.
	if _, err := c.Do(req); !errors.Is(err, context.Canceled) {
		t.Errorf("%v", err)
	}
	if _, err := c.Get("http://127.0.0.1:1/secret"); !errors.Is(err, errNoAnswer) {
		t.Errorf("%v", err)
	}
}

func TestTheLogHasNothingOfThePersons(t *testing.T) {
	a := newApp(t)
	log := slog.New(logger{app: a}).With("space", "SPACE00001", "account", "/data/user/0/x")
	log.Info("not said")
	log.Warn("a step failed", "path", "Diary/My secret.md", "url", "https://wiki.example.org/x", "reason", "two words",
		"error", errors.Join(&fs.PathError{Op: "open", Path: "/data/My secret.md", Err: syscall.ENOENT}, &copies.Refusal{Status: 403, Code: "feature_off", Msg: "secret"}))
	if len(a.log) != 1 || strings.Contains(a.log[0], "ecret") || strings.Contains(a.log[0], "example") || strings.Contains(a.log[0], "/data") || strings.Contains(a.log[0], "two words") {
		t.Errorf("%q", a.log)
	}
	if !strings.Contains(a.log[0], "space=SPACE00001") || !strings.Contains(a.log[0], "refused/feature_off") {
		t.Errorf("%q", a.log)
	}
}
