package id.localvideo.studio.core;

import java.util.Properties;

/** Semua pengaturan satu kali generasi. Murni Java agar bisa diuji tanpa Android. */
public final class GenParams {
    public static final String[] SAMPLERS = {"lcm", "euler", "euler_a", "dpm++2m", "ddim_trailing"};
    public static final String[] SCHEDULERS = {"lcm", "discrete", "karras", "sgm_uniform", "simple"};
    public static final String[] ANCHORS = {"ramp", "first", "free"};
    public static final String[] CAMERAS = {
            "none", "zoom_in", "zoom_out", "pan_left", "pan_right", "pan_up", "pan_down", "rotate_cw", "rotate_ccw"
    };
    public static final int MAX_FRAMES = 24;

    public String prompt = "";
    public String negativePrompt = "";
    public int width = 256;
    public int height = 256;
    public int frames = 8;
    public int fps = 8;
    public int steps = 8;
    public float cfg = 1.5f;
    public float strength = 0.7f;
    /** -1 berarti acak; dipastikan bernilai >= 0 sebelum mesin dijalankan. */
    public long seed = -1;
    public String sampler = "lcm";
    public String scheduler = "lcm";
    public boolean useLcmLora = true;
    public float loraWeight = 1.0f;
    public String anchor = "ramp";
    public String camera = "none";
    public float cameraAmount = 0.5f;
    public boolean tinyVae = true;
    public int threads = 6;
    public boolean lowMemory = true;
    public boolean boomerang = false;

    /** Jumlah langkah yang benar-benar dijalankan (strength memangkas awal jadwal). */
    public int retainedSteps() {
        int retained = (int) Math.floor(steps * (double) strength) + 1;
        return Math.max(1, Math.min(retained, steps));
    }

    public float durationSeconds() {
        int shown = boomerang && frames > 2 ? frames * 2 - 2 : frames;
        return shown / (float) fps;
    }

    /** Mengembalikan pesan kesalahan, atau null bila valid. */
    public String validate() {
        if (width % 64 != 0 || height % 64 != 0 || width < 192 || height < 192 || width > 768 || height > 768) {
            return "Lebar dan tinggi harus kelipatan 64, antara 192 dan 768.";
        }
        if (frames < 2 || frames > MAX_FRAMES) return "Jumlah frame harus 2 sampai " + MAX_FRAMES + ".";
        if (fps < 1 || fps > 30) return "FPS harus 1 sampai 30.";
        if (steps < 1 || steps > 50) return "Langkah harus 1 sampai 50.";
        if (!(strength >= 0.05f && strength <= 1.0f)) return "Intensitas gerak harus 0,05 sampai 1.";
        if (!(cfg >= 1.0f && cfg <= 12.0f)) return "CFG harus 1 sampai 12.";
        if (!(loraWeight >= 0f && loraWeight <= 1.5f)) return "Bobot LCM harus 0 sampai 1,5.";
        if (!(cameraAmount >= 0f && cameraAmount <= 1f)) return "Kekuatan kamera harus 0 sampai 1.";
        if (threads < 1 || threads > 16) return "Jumlah thread harus 1 sampai 16.";
        if (seed < -1 || seed > Integer.MAX_VALUE) return "Seed harus -1 (acak) sampai 2147483647.";
        if (!contains(SAMPLERS, sampler)) return "Sampler tidak dikenal: " + sampler;
        if (!contains(SCHEDULERS, scheduler)) return "Scheduler tidak dikenal: " + scheduler;
        if (!contains(ANCHORS, anchor)) return "Mode jangkar foto tidak dikenal: " + anchor;
        if (!contains(CAMERAS, camera)) return "Gerakan kamera tidak dikenal: " + camera;
        return null;
    }

    public static boolean contains(String[] values, String value) {
        return indexOf(values, value) >= 0;
    }

    public static int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(value)) return i;
        }
        return -1;
    }

    public Properties toProperties() {
        Properties p = new Properties();
        p.setProperty("prompt", prompt);
        p.setProperty("negativePrompt", negativePrompt);
        p.setProperty("width", Integer.toString(width));
        p.setProperty("height", Integer.toString(height));
        p.setProperty("frames", Integer.toString(frames));
        p.setProperty("fps", Integer.toString(fps));
        p.setProperty("steps", Integer.toString(steps));
        p.setProperty("cfg", Float.toString(cfg));
        p.setProperty("strength", Float.toString(strength));
        p.setProperty("seed", Long.toString(seed));
        p.setProperty("sampler", sampler);
        p.setProperty("scheduler", scheduler);
        p.setProperty("useLcmLora", Boolean.toString(useLcmLora));
        p.setProperty("loraWeight", Float.toString(loraWeight));
        p.setProperty("anchor", anchor);
        p.setProperty("camera", camera);
        p.setProperty("cameraAmount", Float.toString(cameraAmount));
        p.setProperty("tinyVae", Boolean.toString(tinyVae));
        p.setProperty("threads", Integer.toString(threads));
        p.setProperty("lowMemory", Boolean.toString(lowMemory));
        p.setProperty("boomerang", Boolean.toString(boomerang));
        return p;
    }

    public static GenParams fromProperties(Properties p) {
        GenParams g = new GenParams();
        g.prompt = p.getProperty("prompt", g.prompt);
        g.negativePrompt = p.getProperty("negativePrompt", g.negativePrompt);
        g.width = intOf(p, "width", g.width);
        g.height = intOf(p, "height", g.height);
        g.frames = intOf(p, "frames", g.frames);
        g.fps = intOf(p, "fps", g.fps);
        g.steps = intOf(p, "steps", g.steps);
        g.cfg = floatOf(p, "cfg", g.cfg);
        g.strength = floatOf(p, "strength", g.strength);
        try {
            g.seed = Long.parseLong(p.getProperty("seed", "-1").trim());
        } catch (NumberFormatException e) {
            g.seed = -1;
        }
        g.sampler = p.getProperty("sampler", g.sampler);
        g.scheduler = p.getProperty("scheduler", g.scheduler);
        g.useLcmLora = boolOf(p, "useLcmLora", g.useLcmLora);
        g.loraWeight = floatOf(p, "loraWeight", g.loraWeight);
        g.anchor = p.getProperty("anchor", g.anchor);
        g.camera = p.getProperty("camera", g.camera);
        g.cameraAmount = floatOf(p, "cameraAmount", g.cameraAmount);
        g.tinyVae = boolOf(p, "tinyVae", g.tinyVae);
        g.threads = intOf(p, "threads", g.threads);
        g.lowMemory = boolOf(p, "lowMemory", g.lowMemory);
        g.boomerang = boolOf(p, "boomerang", g.boomerang);
        return g;
    }

    private static int intOf(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, "").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float floatOf(Properties p, String key, float fallback) {
        try {
            return Float.parseFloat(p.getProperty(key, "").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean boolOf(Properties p, String key, boolean fallback) {
        String v = p.getProperty(key);
        return v == null ? fallback : Boolean.parseBoolean(v.trim());
    }
}
