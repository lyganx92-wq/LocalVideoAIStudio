package id.localvideo.studio;

import android.content.Context;
import android.content.SharedPreferences;

import id.localvideo.studio.core.GenParams;

import java.util.Properties;

/** Pengaturan pengguna. Hanya dipakai di proses layar, bukan di proses mesin. */
final class Prefs {
    private final SharedPreferences p;

    Prefs(Context c) {
        p = c.getSharedPreferences("studio", Context.MODE_PRIVATE);
    }

    GenParams params() {
        Properties props = new Properties();
        for (String key : new GenParams().toProperties().stringPropertyNames()) {
            String value = p.getString("gen." + key, null);
            if (value != null) props.setProperty(key, value);
        }
        return GenParams.fromProperties(props);
    }

    void saveParams(GenParams g) {
        SharedPreferences.Editor e = p.edit();
        Properties props = g.toProperties();
        for (String key : props.stringPropertyNames()) e.putString("gen." + key, props.getProperty(key));
        e.apply();
    }

    String selected(String role) {
        return p.getString("model." + role, null);
    }

    void select(String role, String id) {
        p.edit().putString("model." + role, id).apply();
    }

    boolean flag(String name, boolean fallback) {
        return p.getBoolean(name, fallback);
    }

    void setFlag(String name, boolean value) {
        p.edit().putBoolean(name, value).apply();
    }

    int modelVolume() {
        return p.getInt("modelVolume", 0);
    }

    void setModelVolume(int volume) {
        p.edit().putInt("modelVolume", volume).apply();
    }

    String exportTree() {
        return p.getString("exportTree", null);
    }

    void setExportTree(String uri) {
        p.edit().putString("exportTree", uri).apply();
    }
}
