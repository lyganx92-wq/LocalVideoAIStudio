package id.localvideo.studio.core;

/** Titik awal pengaturan. Belum pernah diukur di Vivo Y19s; semuanya bisa diubah. */
public final class Presets {
    private Presets() {
    }

    public static final String[] NAMES = {"Tes cepat", "Seimbang", "Lebih halus"};

    public static void apply(int index, GenParams p) {
        p.fps = 8;
        p.useLcmLora = true;
        p.sampler = "lcm";
        p.scheduler = "lcm";
        p.tinyVae = true;
        p.lowMemory = true;
        switch (index) {
            case 0:
                p.width = 256;
                p.height = 256;
                p.frames = 4;
                p.fps = 4;
                p.steps = 4;
                p.cfg = 1.0f;
                p.strength = 0.6f;
                break;
            case 2:
                p.width = 320;
                p.height = 320;
                p.frames = 16;
                p.steps = 10;
                p.cfg = 1.5f;
                p.strength = 0.7f;
                break;
            default:
                p.width = 256;
                p.height = 256;
                p.frames = 8;
                p.steps = 8;
                p.cfg = 1.5f;
                p.strength = 0.7f;
                break;
        }
    }

    /**
     * Perkiraan beban relatif terhadap 256×256×8 frame, 6 langkah, CFG 1. Hanya perbandingan
     * antar-pengaturan, bukan perkiraan waktu.
     */
    public static float relativeLoad(GenParams p) {
        float pixels = p.width * (float) p.height * p.frames / (256f * 256f * 8f);
        float work = pixels * p.retainedSteps() / 6f * (p.cfg > 1f ? 2f : 1f);
        return Math.max(0.05f, work);
    }

    public static String memoryRisk(GenParams p) {
        float volume = p.width * (float) p.height * p.frames / (256f * 256f * 8f);
        if (volume <= 1.01f) return "rendah";
        if (volume <= 2.3f) return "sedang: aplikasi bisa ditutup sistem";
        return "tinggi: kemungkinan besar gagal di RAM 4 GB";
    }
}
