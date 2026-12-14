package id.localvideo.studio;

import android.content.Context;

import id.localvideo.studio.core.ModelCatalog;
import id.localvideo.studio.core.Props;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** Model bawaan ditambah model milik pengguna (impor file atau URL). */
final class ModelStore {
    private final Context context;
    private final Prefs prefs;

    ModelStore(Context c) {
        context = c.getApplicationContext();
        prefs = new Prefs(context);
    }

    File dir() {
        return Paths.models(context, prefs.modelVolume());
    }

    File file(ModelCatalog.Spec s) {
        return new File(dir(), s.fileName);
    }

    boolean installed(ModelCatalog.Spec s) {
        File f = file(s);
        return f.isFile() && f.length() > 0 && (s.size == 0 || f.length() == s.size);
    }

    private File customFile() {
        return new File(context.getFilesDir(), "custom-models.properties");
    }

    List<ModelCatalog.Spec> all() {
        List<ModelCatalog.Spec> list = ModelCatalog.builtIn();
        Properties p = Props.load(customFile());
        for (String key : p.stringPropertyNames()) {
            if (!key.endsWith(".role")) continue;
            String id = key.substring(0, key.length() - ".role".length());
            try {
                list.add(new ModelCatalog.Spec(id, ModelCatalog.Role.valueOf(p.getProperty(key)),
                        p.getProperty(id + ".title", id), p.getProperty(id + ".file", id),
                        p.getProperty(id + ".url", ""), 0, p.getProperty(id + ".sha256", ""),
                        "Periksa lisensi dari sumbernya", "Ditambahkan pengguna."));
            } catch (IllegalArgumentException ignored) {
                // peran tidak dikenal: lewati
            }
        }
        return list;
    }

    static boolean isCustom(ModelCatalog.Spec s) {
        return s.id.startsWith("custom-");
    }

    void addCustom(String id, ModelCatalog.Role role, String title, String fileName, String url, String sha256)
            throws IOException {
        Properties p = Props.load(customFile());
        p.setProperty(id + ".role", role.name());
        p.setProperty(id + ".title", title);
        p.setProperty(id + ".file", fileName);
        p.setProperty(id + ".url", url);
        p.setProperty(id + ".sha256", sha256);
        Props.save(p, customFile());
    }

    void delete(ModelCatalog.Spec s) throws IOException {
        File f = file(s);
        if (f.exists() && !f.delete()) throw new IOException("Tidak bisa menghapus " + f.getName());
        new File(f.getPath() + ".part").delete();
        if (isCustom(s)) {
            Properties p = Props.load(customFile());
            for (String key : new ArrayList<>(p.stringPropertyNames())) {
                if (key.startsWith(s.id + ".")) p.remove(key);
            }
            Props.save(p, customFile());
        }
    }

    /** Model yang dipakai untuk suatu peran: pilihan pengguna, atau yang pertama terpasang. */
    ModelCatalog.Spec active(ModelCatalog.Role role) {
        List<ModelCatalog.Spec> list = all();
        String chosen = prefs.selected(role.name());
        if (chosen != null) {
            ModelCatalog.Spec s = ModelCatalog.find(list, chosen);
            if (s != null && s.role == role && installed(s)) return s;
        }
        for (ModelCatalog.Spec s : list) {
            if (s.role == role && installed(s)) return s;
        }
        return null;
    }
}
