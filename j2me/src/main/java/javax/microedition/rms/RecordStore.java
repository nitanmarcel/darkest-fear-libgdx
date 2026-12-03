package javax.microedition.rms;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Base64Coder;

public class RecordStore {

    private static final String SAVE = "dfsave";
    private static final Preferences _prefs = Gdx.app.getPreferences("RecordStore");
    private static final Preferences save = Gdx.app.getPreferences("DarkestFearSave");
    private static final Preferences backup = Gdx.app.getPreferences("DarkestFearSaveBackup");

    private final String name;

    private RecordStore(String name) {
        this.name = name;
    }

    public static RecordStore openRecordStore(String recordStoreName, boolean createIfNecessary) throws RecordStoreException {
        return new RecordStore(recordStoreName);
    }

    public static void deleteRecordStore(String recordStoreName) throws RecordStoreException {
        for (Preferences prefs : SAVE.equals(recordStoreName) ? new Preferences[] {save, backup, _prefs}
                : new Preferences[] {_prefs}) {
            prefs.remove(recordStoreName + ".rec1");
            prefs.flush();
        }
    }

    public void closeRecordStore() throws RecordStoreException {
    }

    public int getNumRecords() throws RecordStoreException {
        return stored(1) != null ? 1 : 0;
    }

    public int addRecord(byte[] data, int offset, int numBytes) throws RecordStoreException {
        return 1;
    }

    public void setRecord(int recordId, byte[] newData, int offset, int numBytes) throws RecordStoreException {
        String record = encode(newData);
        if (!SAVE.equals(name)) {
            _prefs.putString(key(recordId), record);
            _prefs.flush();
            return;
        }
        String old = save.getString(key(recordId), "");
        if (readable(old) && !old.equals(record)) {
            backup.putString(key(recordId), old);
            backup.flush();
        }
        save.putString(key(recordId), record);
        save.flush();
    }

    public byte[] getRecord(int recordId) throws RecordStoreException {
        String record = stored(recordId);
        return record == null ? null : decode(record);
    }

    private String stored(int recordId) {
        String key = key(recordId);
        if (!SAVE.equals(name)) {
            String record = _prefs.getString(key, "");
            return record.isEmpty() ? null : record;
        }
        String record = save.getString(key, "");
        if (readable(record)) {
            return record;
        }
        record = backup.getString(key, "");
        if (!readable(record)) {
            record = _prefs.getString(key, "");
        }
        if (!readable(record)) {
            return null;
        }
        save.putString(key, record);
        save.flush();
        return record;
    }

    private boolean readable(String record) {
        try {
            return !record.isEmpty() && decode(record).length > 0;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private String key(int recordId) {
        return name + ".rec" + recordId;
    }

    String encode(byte[] data) {
        return new String(Base64Coder.encode(data));
    }

    byte[] decode(String s) {
        return Base64Coder.decode(s);
    }
}
