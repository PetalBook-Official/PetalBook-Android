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

/** Is given files and words, and says what it could read. */
public class Take extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Intent given = getIntent();
        Uri file = given.getData() != null ? given.getData() : (Uri) given.getParcelableExtra(Intent.EXTRA_STREAM);
        // What was not given to it.
        if (given.hasExtra("probe")) for (String at : given.getStringExtra("probe").split(",")) Bytes.say("probe " + at + " " + Look.at(this, Uri.parse(at)));
        else Bytes.say("taken " + given.getAction() + " type=" + given.getType() + " text=" + given.getStringExtra(Intent.EXTRA_TEXT) + " " + (file == null ? "no file" : file + " " + Look.at(this, file)));
        finish();
    }
}
