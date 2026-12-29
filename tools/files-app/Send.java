package app.petalbook.checks.files;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.util.ArrayList;

/**
 * Shares with PetalBook as other apps do, well and badly (docs/checks.md):
 * am start -n app.petalbook.checks.files/.Send [--es way <way>] [--ei size <bytes>] [--ei count <files>] [--es text <text>]
 * [--es subject <title>] [--es uri <address>] [--ez sheet true] [--ez stay true]. With "sheet" the system asks whom it is for; with "stay" it
 * remains behind, as the app a thing is shared from does.
 */
public class Send extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Intent asked = getIntent();
        // So that an address of a file can be sent at all.
        StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
        String way = asked.getStringExtra("way"), address = asked.getStringExtra("uri");
        int size = asked.getIntExtra("size", 1000), count = asked.getIntExtra("count", address == null && way == null ? 0 : 1);
        ArrayList<Uri> files = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String name = "picture".equals(way) ? "garden.png" : count == 1 ? "报告 2026.bin" : "文件 " + (i + 1) + ".bin";
            files.add(address != null ? Uri.parse(address) : Store.at(way == null ? "good" : way, size + i, name));
        }
        Intent send = new Intent(files.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND).setType(files.isEmpty() ? "text/plain" : "picture".equals(way) ? "image/png" : "application/octet-stream");
        if (asked.hasExtra("text")) send.putExtra(Intent.EXTRA_TEXT, asked.getStringExtra("text"));
        if (asked.hasExtra("subject")) send.putExtra(Intent.EXTRA_SUBJECT, asked.getStringExtra("subject"));
        if (files.size() == 1) send.putExtra(Intent.EXTRA_STREAM, files.get(0));
        else if (files.size() > 1) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, files);
        if (!files.isEmpty()) {
            ClipData all = ClipData.newRawUri(null, files.get(0));
            for (Uri one : files.subList(1, files.size())) all.addItem(new ClipData.Item(one));
            send.setClipData(all);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try {
            if (asked.getBooleanExtra("sheet", false)) startActivity(Intent.createChooser(send, null));
            else startActivity(send.setPackage("app.petalbook.android"));
            Bytes.say("sent way=" + way + " count=" + count);
        } catch (Exception e) { Bytes.say("not sent " + e); }
        if (!asked.getBooleanExtra("stay", false)) finish();
    }
}
