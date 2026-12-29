package android.print;

import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;

/**
 * Has a print adapter write its document into a file. This is in a package of the system's on purpose: the two callbacks of
 * a {@link PrintDocumentAdapter} have constructors that only code of this package may call, and only the system's own print
 * dialog is meant to. It is no documented way. Where a version of Android stops it, {@link #isHere} says so, and the app
 * does not offer the PDF (docs/shell.md).
 */
public final class PdfFile {
    private PdfFile() {}

    public interface Done {
        void done(boolean isWritten);
    }

    private static Boolean isHere;

    /** Whether this Android lets the app make the callbacks. */
    public static synchronized boolean isHere() {
        if (isHere == null) {
            try {
                new Layout(null, null, null, null);
                new Write(null, null);
                isHere = true;
            } catch (LinkageError | SecurityException e) {
                isHere = false;
            }
        }
        return isHere;
    }

    /** On the main thread. [done] is called there once, after which the adapter reads the page no more. */
    public static void write(PrintDocumentAdapter adapter, PrintAttributes paper, ParcelFileDescriptor file, CancellationSignal signal, Done done) {
        adapter.onStart();
        adapter.onLayout(null, paper, signal, new Layout(adapter, file, signal, done), new Bundle());
    }

    private static final class Layout extends PrintDocumentAdapter.LayoutResultCallback {
        private final PrintDocumentAdapter adapter;
        private final ParcelFileDescriptor file;
        private final CancellationSignal signal;
        private final Done done;

        Layout(PrintDocumentAdapter adapter, ParcelFileDescriptor file, CancellationSignal signal, Done done) {
            this.adapter = adapter;
            this.file = file;
            this.signal = signal;
            this.done = done;
        }

        @Override public void onLayoutFinished(PrintDocumentInfo info, boolean changed) {
            adapter.onWrite(new PageRange[] {PageRange.ALL_PAGES}, file, signal, new Write(adapter, done));
        }

        @Override public void onLayoutFailed(CharSequence error) {
            end(adapter, done, false);
        }

        @Override public void onLayoutCancelled() {
            end(adapter, done, false);
        }
    }

    private static final class Write extends PrintDocumentAdapter.WriteResultCallback {
        private final PrintDocumentAdapter adapter;
        private final Done done;

        Write(PrintDocumentAdapter adapter, Done done) {
            this.adapter = adapter;
            this.done = done;
        }

        @Override public void onWriteFinished(PageRange[] pages) {
            end(adapter, done, true);
        }

        @Override public void onWriteFailed(CharSequence error) {
            end(adapter, done, false);
        }

        @Override public void onWriteCancelled() {
            end(adapter, done, false);
        }
    }

    private static void end(PrintDocumentAdapter adapter, Done done, boolean isWritten) {
        adapter.onFinish();
        done.done(isWritten);
    }
}
