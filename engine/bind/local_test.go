package bind

import (
	"encoding/json"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// keepTemp puts back TMPDIR, which an open sets.
func keepTemp(t *testing.T) { t.Setenv("TMPDIR", os.TempDir()) }

func openLocal(t *testing.T, dir string) (*Local, *app) {
	t.Helper()
	keepTemp(t)
	a := newApp(t)
	l, err := OpenLocal(encode(map[string]string{"dir": dir, "lang": "en-US", "temp": t.TempDir()}), a)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { l.Close() })
	return l, a
}

func (l *Local) says(t *testing.T, status int, method, path, body string) map[string]any {
	t.Helper()
	a, err := l.Handle(method, path, `{"Content-Type":"application/json"}`, []byte(body))
	if err != nil {
		t.Fatal(err)
	}
	defer a.Close()
	var all []byte
	for {
		b, err := a.Read(1000)
		if err != nil {
			t.Fatal(err)
		}
		if len(b) == 0 {
			break
		}
		all = append(all, b...)
	}
	if a.Status != status {
		t.Fatalf("%s %s: %d %s", method, path, a.Status, all)
	}
	var m map[string]any
	json.Unmarshal(all, &m)
	return m
}

func TestLocalPagesAreThereAgain(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "pages")
	l, _ := openLocal(t, dir)
	if mode := l.says(t, 200, "GET", "/device/api/session", "")["mode"]; mode != "single" {
		t.Fatal(mode)
	}
	space := l.says(t, 201, "POST", "/device/api/spaces", `{"name":"Garden"}`)["id"].(string)
	page := l.says(t, 201, "POST", "/device/api/spaces/"+space+"/pages", `{"meta":{"title":"Dahlias"},"body":"Lift them in autumn."}`)["id"].(string)
	if _, err := OpenLocal(encode(map[string]string{"dir": dir, "temp": t.TempDir()}), newApp(t)); err == nil || err.Error() != "open" {
		t.Fatal(err)
	}
	is(t, l.Pause(), "")
	// A backup has the page as a file by now.
	found := false
	filepath.WalkDir(filepath.Join(dir, "spaces"), func(path string, d fs.DirEntry, err error) error {
		if err == nil && !d.IsDir() {
			text, _ := os.ReadFile(path)
			found = found || strings.Contains(string(text), "Lift them in autumn.")
		}
		return nil
	})
	if !found {
		t.Fatal("the page is in no file")
	}
	l.Resume()
	is(t, l.Close(), "")
	_, err := l.Handle("GET", "/device/api/session", "{}", nil)
	is(t, err, "closed")

	l, _ = openLocal(t, dir)
	if body := l.says(t, 200, "GET", "/device/api/spaces/"+space+"/pages/"+page, "")["body"]; !strings.Contains(body.(string), "autumn") {
		t.Fatal(body)
	}
}

func TestLocalDoesNotOpen(t *testing.T) {
	keepTemp(t)
	file := filepath.Join(t.TempDir(), "file")
	if err := os.WriteFile(file, nil, 0o600); err != nil {
		t.Fatal(err)
	}
	a := newApp(t)
	_, err := OpenLocal(encode(map[string]string{"dir": file, "temp": t.TempDir()}), a)
	is(t, err, "failed")
	if log := strings.Join(a.log, "\n"); log == "" || strings.Contains(log, file) {
		t.Fatalf("the log: %q", log)
	}
	_, err = OpenLocal("no JSON", a)
	is(t, err, "failed")
}
