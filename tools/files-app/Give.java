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

/**
 * Another app, for the checks of files (docs/checks.md): it gives files as other apps do, well and badly, and says in the log what
 * it gave and was given. What it gives next: am start -n app.petalbook.checks.files/.Give --es give <way> --ei size <bytes>
 */
public class Give extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        SharedPreferences kept = getSharedPreferences("give", 0);
        Intent asked = getIntent();
        if (asked.hasExtra("give")) {
            kept.edit().putString("give", asked.getStringExtra("give")).putInt("size", asked.getIntExtra("size", 1000)).commit();
            Bytes.say("gives " + asked.getStringExtra("give"));
            finish();
            return;
        }
        String way = kept.getString("give", "good");
        int size = kept.getInt("size", 1000);
        Bytes.say("asked " + asked.getAction() + " type=" + asked.getType() + " types=" + java.util.Arrays.toString(asked.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)) + " several=" + asked.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        try {
            Intent back = new Intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (MediaStore.ACTION_IMAGE_CAPTURE.equals(asked.getAction())) {
                Uri to = asked.getParcelableExtra(MediaStore.EXTRA_OUTPUT);
                if (way.equals("cancel")) setResult(RESULT_CANCELED);
                else {
                    try (OutputStream out = getContentResolver().openOutputStream(to)) { Bytes.say("gave size=" + size + " sum=" + Bytes.write(out, size) + " at=" + to); }
                    setResult(RESULT_OK);
                }
            } else if (way.equals("cancel")) setResult(RESULT_CANCELED);
            else if (way.equals("nothing")) setResult(RESULT_OK, back);
            // An address of the app's own store.
            else if (way.startsWith("theirs ")) setResult(RESULT_OK, new Intent().setData(Uri.parse(way.substring(7))));
            else if (way.equals("three")) {
                ClipData all = null;
                for (String name : new String[] {"会议 记录 #1.pdf", "b%20c.txt", "\uD83D\uDE00.png"}) {
                    ClipData.Item one = new ClipData.Item(Store.at("good", ++size, name));
                    if (all == null) all = new ClipData("files", new String[] {"*/*"}, one); else all.addItem(one);
                }
                back.setClipData(all);
                setResult(RESULT_OK, back);
            } else setResult(RESULT_OK, back.setData(Store.at(way, size, "报告 2026.bin")));
        } catch (Exception e) { Bytes.say("failed " + e); }
        finish();
    }
}
