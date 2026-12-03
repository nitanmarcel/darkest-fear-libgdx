package darkestfear;

import java.io.File;

public interface GameFiles {

    interface Chosen {
        void file(File file);
    }

    interface Written {
        void written(boolean ok);
    }

    File dir();

    void choose(String extension, Chosen chosen);

    void write(String name, byte[] data, Written written);

    ClassLoader load(File jar) throws Exception;
}
