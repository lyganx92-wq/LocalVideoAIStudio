package id.localvideo.studio.core;

/**
 * Bobot "kebebasan" tiap frame: 0 = dikunci ke foto asli, 1 = bebas digambar ulang AI.
 * Inilah yang membuat video berangkat dari foto pengguna, bukan sekadar terinspirasi.
 */
public final class FrameMask {
    private FrameMask() {
    }

    /** null berarti tanpa penguncian. */
    public static float[] weights(String mode, int frames) {
        if ("free".equals(mode)) return null;
        float[] w = new float[frames];
        for (int i = 1; i < frames; i++) {
            if ("ramp".equals(mode)) {
                w[i] = 0.25f + 0.75f * i / (float) (frames - 1);
            } else {
                w[i] = 1f;
            }
        }
        return w;
    }
}
