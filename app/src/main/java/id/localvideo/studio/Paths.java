package id.localvideo.studio;

import android.content.Context;

import java.io.File;

/** Lokasi file aplikasi. Semuanya di penyimpanan lokal milik aplikasi. */
final class Paths {
    private Paths() {
    }

    /** Folder kerja untuk komunikasi antara layar aplikasi dan proses mesin. */
    static File job(Context c) {
        return dir(new File(c.getFilesDir(), "job"));
    }

    static File request(Context c) {
        return new File(job(c), "request.properties");
    }

    static File status(Context c) {
        return new File(job(c), "status.properties");
    }

    static File source(Context c) {
        return new File(job(c), "source.png");
    }

    static File picked(Context c) {
        return new File(job(c), "picked.png");
    }

    static File engineLog(Context c) {
        return new File(job(c), "engine.log");
    }

    static File history(Context c) {
        File base = c.getExternalFilesDir(null);
        return dir(new File(base != null ? base : c.getFilesDir(), "history"));
    }

    /** Volume 0 = penyimpanan internal bersama; volume lain (bila ada) = kartu SD. */
    static File models(Context c, int volume) {
        File[] volumes = c.getExternalFilesDirs(null);
        File base = null;
        if (volume >= 0 && volume < volumes.length) base = volumes[volume];
        if (base == null) base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        return dir(new File(base, "models"));
    }

    private static File dir(File f) {
        if (!f.isDirectory()) f.mkdirs();
        return f;
    }
}
