package app.petalbook.checks.files;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.util.Log;
import java.io.*;
import java.security.MessageDigest;

/** Files whose address says how they are given. */
public class Store extends ContentProvider {
    static Uri at(String way, int size, String name) { return new Uri.Builder().scheme("content").authority("app.petalbook.checks.files").appendPath(way).appendPath("" + size).appendPath(name).build(); }
    private static String way(Uri u) { return u.getPathSegments().get(0); }
    private static long size(Uri u) { return Long.parseLong(u.getPathSegments().get(1)); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return way(u).equals("picture") ? "image/png" : "application/octet-stream"; }
    @Override public Cursor query(Uri u, String[] columns, String w, String[] a, String o) {
        String way = way(u);
        if (way.equals("hangs")) SystemClock.sleep(3_600_000);
        // A picture that a web view can draw: the size is the width in pixels, and the length is that of its file.
        File picture = way.equals("picture") ? picture((int) size(u)) : null;
        MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        Object size = picture != null ? (Object) picture.length() : way.equals("good") || way.equals("breaks") ? (Object) size(u) : way.equals("wrong") ? (Object) (size(u) / 2) : null;
        c.addRow(new Object[] {way.equals("path") ? "../../shared_prefs/sign-in.xml" : way.equals("unnamed") ? null : u.getLastPathSegment(), size});
        return c;
    }
    private File picture(int width) {
        File f = new File(getContext().getCacheDir(), "picture-" + width + ".png");
        Bitmap b = Bitmap.createBitmap(width, width * 3 / 4, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFFF3E9DC);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFFB31E5A);
        c.drawCircle(width / 2f, width * 3 / 8f, width / 4f, p);
        try (OutputStream out = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, out); } catch (IOException e) { Bytes.say("no picture " + e); }
        return f;
    }
    @Override public android.content.res.AssetFileDescriptor openAssetFile(Uri u, String mode) throws FileNotFoundException {
        // Says how long the file is here alone, and gives half of it without a word.
        return new android.content.res.AssetFileDescriptor(openFile(u, mode), 0, way(u).equals("short") ? size(u) : -1);
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        String way = way(u);
        long size = size(u);
        try {
            if (way.equals("picture")) return ParcelFileDescriptor.open(picture((int) size), ParcelFileDescriptor.MODE_READ_ONLY);
            if (way.equals("good") || way.equals("wrong")) {
                File f = new File(getContext().getCacheDir(), "" + size);
                if (f.length() != size) try (OutputStream out = new FileOutputStream(f)) { Bytes.say("gave size=" + size + " sum=" + Bytes.write(out, size)); }
                return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
            }
            ParcelFileDescriptor[] pipe = ParcelFileDescriptor.createReliablePipe();
            new Thread(() -> {
                try {
                    if (way.equals("slow")) Thread.sleep(6000);
                    if (way.equals("hangs-reading")) Thread.sleep(3_600_000);
                    OutputStream out = new FileOutputStream(pipe[1].getFileDescriptor());
                    if (way.equals("endless")) { byte[] more = new byte[65536]; for (;;) out.write(more); }
                    String sum = Bytes.write(out, way.startsWith("breaks") || way.equals("short") ? size / 2 : size);
                    if (way.startsWith("breaks")) pipe[1].closeWithError("lost"); else pipe[1].close();
                    Bytes.say("gave size=" + size + " sum=" + sum);
                } catch (Exception e) { Bytes.say("stopped " + e); try { pipe[1].close(); } catch (IOException x) {} }
            }).start();
            return pipe[0];
        } catch (Exception e) { throw new FileNotFoundException(e.toString()); }
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String w, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String w, String[] a) { return 0; }
}
