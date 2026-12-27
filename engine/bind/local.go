package bind

import (
	"context"
	"encoding/json"
	"log/slog"
	"os"

	"petalbook.app/core/client/phone"
	"petalbook.app/core/client/phone/wire"
)

// Listener is the app's side of the pages without an account: there is nothing to
// ask it, as they need no server and no sign-in.
type Listener interface {
	// Log is App.Log.
	Log(isError bool, line string)
}

// Local is the open engine of the pages of this device, which no account has
// (phone.Local). It is given no address and no credential.
type Local struct{ l *phone.Local }

// OpenLocal opens them, or makes them. with is wire.LocalOptions as JSON.
func OpenLocal(with string, app Listener) (*Local, error) {
	var o wire.LocalOptions
	if err := json.Unmarshal([]byte(with), &o); err != nil {
		return nil, fault("failed")
	}
	if err := os.Setenv("TMPDIR", o.Temp); err != nil {
		return nil, fault("failed")
	}
	log := slog.New(logger{app: app})
	options := o.Phone()
	options.Logger = log
	l, err := phone.OpenLocal(context.Background(), options)
	if err != nil {
		log.Error("the pages of this device do not open", "error", err)
		return nil, faultOf(err)
	}
	return &Local{l}, nil
}

// Handle is Engine.Handle.
func (l *Local) Handle(method, path, header string, body []byte) (*Answer, error) {
	return handle(l.l.Handle, method, path, header, body)
}

// Pause writes what is typed to the pages' files. It waits until that is done.
func (l *Local) Pause() error { return faultOf(l.l.Pause(context.Background())) }

// Resume ends a pause.
func (l *Local) Resume() { l.l.Resume() }

// Close closes the engine.
func (l *Local) Close() error { return faultOf(l.l.Close(context.Background())) }
