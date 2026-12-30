package bind

import (
	"encoding/json"
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

// The app reads and writes no page itself: all of it goes through here, and a page of a
// newer format is read and never written. With Core's own cases.
func TestAPageOfANewerFormatIsNeverWritten(t *testing.T) {
	raw, err := os.ReadFile("../../build/engine/core/engine/page/testdata/formats.json")
	if errors.Is(err, fs.ErrNotExist) {
		t.Skip("the Core of core.json knows of no formats yet")
	}
	var cases []struct {
		YAML  string
		Newer bool
	}
	if err != nil || json.Unmarshal(raw, &cases) != nil || len(cases) == 0 {
		t.Fatal("no cases: ", err)
	}
	dir := filepath.Join(t.TempDir(), "pages")
	l, _ := openLocal(t, dir)
	space := l.says(t, 201, "POST", "/device/api/spaces", `{"name":"Garden"}`)["id"].(string)
	pages := "/device/api/spaces/" + space + "/pages"
	ids := make([]string, len(cases))
	for i := range cases {
		ids[i] = l.says(t, 201, "POST", pages, `{"meta":{"title":"Dahlias"},"body":"as it was\n"}`)["id"].(string)
	}
	is(t, l.Close(), "")
	files := make([]string, len(cases))
	filepath.WalkDir(filepath.Join(dir, "spaces"), func(path string, d fs.DirEntry, err error) error {
		if err != nil || d.IsDir() || filepath.Ext(path) != ".md" {
			return nil
		}
		text, _ := os.ReadFile(path)
		for i, id := range ids {
			if strings.Contains(string(text), "id: "+id+"\n") {
				files[i] = path
				if err := os.WriteFile(path, []byte(strings.Replace(string(text), "id: "+id+"\n", "id: "+id+"\npetalbook_format: "+cases[i].YAML+"\n", 1)), 0o600); err != nil {
					t.Fatal(err)
				}
			}
		}
		return nil
	})
	l, _ = openLocal(t, dir)
	for i, c := range cases {
		if files[i] == "" {
			t.Fatalf("%q: no file", c.YAML)
		}
		was, _ := os.ReadFile(files[i])
		page := l.says(t, 200, "GET", pages+"/"+ids[i], "")
		if newer, _ := page["newerFormat"].(bool); newer != c.Newer || !strings.Contains(page["body"].(string), "as it was") {
			t.Errorf("%q: %v", c.YAML, page)
		}
		body, status := encode(map[string]any{"baseRev": page["rev"], "meta": page["meta"], "body": "another\n"}), 200
		if c.Newer {
			status = 409
		}
		if said := l.says(t, status, "PUT", pages+"/"+ids[i], body); c.Newer && said["error"] != "page_format_newer" {
			t.Errorf("%q: %v", c.YAML, said)
		}
		is(t, l.Pause(), "")
		l.Resume()
		if now, _ := os.ReadFile(files[i]); (string(now) == string(was)) != c.Newer {
			t.Errorf("%q: %s", c.YAML, now)
		}
	}
}
