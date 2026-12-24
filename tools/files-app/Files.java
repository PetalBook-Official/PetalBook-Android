package app.petalbook.checks.files;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.util.Log;
import java.io.*;
import java.security.MessageDigest;

class Bytes {
    /** The same each time, and no two pieces alike. */
    static byte[] piece(long at) {
        byte[] b = new byte[65536];
        long x = at * 0x9E3779B97F4A7C15L + 1;
        for (int i = 0; i < b.length; i++) { x ^= x << 13; x ^= x >>> 7; x ^= x << 17; b[i] = (byte) x; }
        return b;
    }
    static String write(OutputStream out, long size) throws Exception {
        MessageDigest sum = MessageDigest.getInstance("SHA-256");
        for (long at = 0; at < size; at += 65536) { int n = (int) Math.min(65536, size - at); byte[] b = piece(at); out.write(b, 0, n); sum.update(b, 0, n); }
        return hex(sum);
    }
    static String hex(MessageDigest sum) { StringBuilder s = new StringBuilder(); for (byte b : sum.digest()) s.append(String.format("%02x", b)); return s.toString(); }
    static void say(String words) { Log.i("FilesForChecks", words); }
}

class Look {
    /** What this app can read of an address: its name, length and sum, or the exception. */
    static String at(Context c, Uri uri) {
        try {
            String name = null;
            try (Cursor q = c.getContentResolver().query(uri, null, null, null, null)) { if (q != null && q.moveToFirst()) { int i = q.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = q.getString(i); } }
            MessageDigest sum = MessageDigest.getInstance("SHA-256");
            long all = 0;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { byte[] b = new byte[65536]; for (int n; (n = in.read(b)) >= 0; all += n) sum.update(b, 0, n); }
            return "read name=" + name + " size=" + all + " sum=" + Bytes.hex(sum);
        } catch (Exception e) { return "refused " + e.getClass().getSimpleName(); }
    }
}
