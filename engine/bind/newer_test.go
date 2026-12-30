package bind

import (
	"bytes"
	"encoding/binary"
	"os"
	"path/filepath"
	"testing"
)

// newer gives the database the number of a later version of its tables, and returns its bytes.
func newer(t *testing.T, path string) []byte {
	t.Helper()
	b, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	// "user version" of SQLite's header.
	version := b[60:64]
	if binary.BigEndian.Uint32(version) == 0 {
		t.Fatal("the version is not in the file")
	}
	binary.BigEndian.PutUint32(version, 9999)
	if err := os.WriteFile(path, b, 0o600); err != nil {
		t.Fatal(err)
	}
	return b
}

func same(t *testing.T, path string, was []byte) {
	t.Helper()
	if b, err := os.ReadFile(path); err != nil || !bytes.Equal(b, was) {
		t.Errorf("%s is not as it was: %v", filepath.Base(path), err)
	}
}

// The app acts on the word, and only an app that is newer may touch the files.
func TestMadeByANewerVersion(t *testing.T) {
	srv, sp, tok := server(t)
	a, dir := newApp(t), t.TempDir()
	a.says(`{"token":"` + tok + `"}`)
	e := opened(t, a, dir, srv.URL, "bo")
	is(t, e.Keep(sp.ID), "")
	until(t, e, "kept", kept)
	is(t, e.Close(), "")
	found, err := filepath.Glob(filepath.Join(dir, "*", "local.db"))
	if err != nil || len(found) != 1 {
		t.Fatal(found, err)
	}
	was := newer(t, found[0])
	_, err = Open(with(dir, srv.URL, "bo", false), a)
	is(t, err, "newer")
	for _, how := range []string{"", "send", "discard"} {
		if err := Forget(dir, srv.URL, "bo", how, ""); err == nil {
			t.Errorf("%q deletes it", how)
		} else {
			t.Logf("%q: %v", how, err)
		}
	}
	same(t, found[0], was)
	// Somebody else is not kept from opening theirs.
	other := opened(t, a, dir, srv.URL, "kim")
	is(t, other.Close(), "")
}

func TestLocalPagesMadeByANewerVersion(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "pages")
	l, a := openLocal(t, dir)
	l.says(t, 201, "POST", "/device/api/spaces", `{"name":"Garden"}`)
	is(t, l.Close(), "")
	at := filepath.Join(dir, "local.db")
	was := newer(t, at)
	_, err := OpenLocal(encode(map[string]string{"dir": dir, "temp": t.TempDir()}), a)
	is(t, err, "newer")
	same(t, at, was)
}
