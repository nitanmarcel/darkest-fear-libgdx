package darkestfear.menu;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import javax.microedition.rms.RecordStore;

public final class SaveFiles {

    public interface Writer {
        void write(String name, byte[] data);
    }

    public static final String EXTENSION = "dfsave";
    private static final String NAME = "darkest-fear." + EXTENSION;
    private static final byte[] MARK = "DFSAVE1".getBytes(StandardCharsets.US_ASCII);
    private static final String STORE = "dfsave";

    public static Writer writer;
    public static Runnable chooser;
    static String exportNote = "", importNote = "";

    private SaveFiles() {
    }

    static void export() {
        byte[] save = GameBridge.save();
        if (save == null || writer == null) {
            exportNote = "Nothing to export";
            return;
        }
        byte[] data = Arrays.copyOf(MARK, MARK.length + save.length);
        System.arraycopy(save, 0, data, MARK.length, save.length);
        exportNote = "";
        writer.write(NAME, data);
    }

    public static void exported(boolean ok) {
        exportNote = ok ? "Exported" : "Couldn't write the file";
    }

    static void choose() {
        importNote = "";
        if (chooser != null) {
            chooser.run();
        }
    }

    public static void imported(File file) {
        byte[] save = GameBridge.save();
        try {
            byte[] data = Files.readAllBytes(file.toPath());
            if (save == null || data.length != MARK.length + save.length
                    || !Arrays.equals(Arrays.copyOf(data, MARK.length), MARK)) {
                importNote = "Not a save file";
                return;
            }
            byte[] loaded = Arrays.copyOfRange(data, MARK.length, data.length);
            RecordStore.openRecordStore(STORE, true).setRecord(1, loaded, 0, loaded.length);
            System.arraycopy(loaded, 0, save, 0, save.length);
            importNote = "Imported";
        } catch (Exception e) {
            importNote = "Couldn't read the file";
        }
    }
}
