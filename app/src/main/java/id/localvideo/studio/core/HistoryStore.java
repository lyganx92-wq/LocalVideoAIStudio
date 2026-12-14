package id.localvideo.studio.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/** Riwayat hasil: satu folder per video berisi video.mp4, thumb.jpg, dan meta.properties. */
public final class HistoryStore {

    public static final class Item {
        public final File dir;
        public final Properties meta;

        Item(File dir, Properties meta) {
            this.dir = dir;
            this.meta = meta;
        }

        public File video() {
            return new File(dir, "video.mp4");
        }

        public File thumbnail() {
            return new File(dir, "thumb.jpg");
        }

        public String id() {
            return dir.getName();
        }
    }

    private final File root;

    public HistoryStore(File root) {
        this.root = root;
    }

    public File newEntry(long timeMillis) throws IOException {
        for (int i = 0; i < 1000; i++) {
            File dir = new File(root, "v" + timeMillis + (i == 0 ? "" : "-" + i));
            if (!dir.exists()) {
                if (!dir.mkdirs()) throw new IOException("Tidak bisa membuat folder " + dir);
                return dir;
            }
        }
        throw new IOException("Tidak bisa membuat entri riwayat");
    }

    /** meta.properties ditulis terakhir, sehingga entri setengah jadi tidak pernah tampil. */
    public void commit(File dir, Properties meta) throws IOException {
        Props.save(meta, new File(dir, "meta.properties"));
    }

    public List<Item> list() {
        List<Item> items = new ArrayList<>();
        File[] dirs = root.listFiles();
        if (dirs == null) return items;
        for (File dir : dirs) {
            File meta = new File(dir, "meta.properties");
            if (meta.isFile() && new File(dir, "video.mp4").isFile()) {
                items.add(new Item(dir, Props.load(meta)));
            }
        }
        Collections.sort(items, (a, b) -> b.dir.getName().compareTo(a.dir.getName()));
        return items;
    }

    public Item find(String id) {
        for (Item item : list()) {
            if (item.id().equals(id)) return item;
        }
        return null;
    }

    public void delete(Item item) {
        deleteRecursively(item.dir);
    }

    /** Hapus folder tanpa meta (sisa proses yang terhenti). Jangan panggil saat mesin berjalan. */
    public void removeIncomplete() {
        File[] dirs = root.listFiles();
        if (dirs == null) return;
        for (File dir : dirs) {
            if (dir.isDirectory() && !new File(dir, "meta.properties").isFile()) deleteRecursively(dir);
        }
    }

    public static void deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) deleteRecursively(c);
        }
        f.delete();
    }

    public static long sizeOf(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) total += sizeOf(c);
        }
        return total;
    }
}
