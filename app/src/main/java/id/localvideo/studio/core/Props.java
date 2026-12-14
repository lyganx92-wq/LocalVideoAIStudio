package id.localvideo.studio.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/** Baca/tulis file properties secara atomik; dipakai untuk komunikasi antarproses. */
public final class Props {
    private Props() {
    }

    public static Properties load(File file) {
        Properties p = new Properties();
        if (!file.isFile()) return p;
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | IllegalArgumentException e) {
            return new Properties();
        }
        return p;
    }

    public static void save(Properties p, File file) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Tidak bisa membuat folder " + parent);
        }
        File tmp = File.createTempFile("props", ".tmp", parent);
        try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
            p.store(w, null);
        }
        if (!tmp.renameTo(file)) {
            tmp.delete();
            throw new IOException("Tidak bisa menulis " + file);
        }
    }
}
