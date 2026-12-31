// Reads a list of updates with the app's own code (docs/release.md): java -cp update-reader.jar scripts/ReadList.java <file> <channel> <public key>…
// It answers with the number of the list and its versions, or says why the app would refuse it.
import app.petalbook.android.update.Refused;
import app.petalbook.android.update.UpdateList;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;

class ReadList {
    public static void main(String[] args) throws Exception {
        var keys = Arrays.stream(args).skip(2).map(Base64.getDecoder()::decode).toList();
        try {
            var list = UpdateList.Companion.read(Files.readString(Path.of(args[0])), keys, args[1]);
            System.out.println(list.getSerial());
            for (var one : list.getOffers()) System.out.println(one.getCode() + " " + one.getVersion() + " " + one.getName() + " " + one.getSize() + " " + one.getSha512());
        } catch (Exception e) {
            if (!(e instanceof Refused)) throw e;
            System.err.println("the app would refuse this list: " + e.getMessage());
            System.exit(1);
        }
    }
}
