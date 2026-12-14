package id.localvideo.studio;

import java.nio.charset.StandardCharsets;

/** Jembatan JNI ke stable-diffusion.cpp. Hanya dipakai di proses ":engine". */
public final class NativeEngine {

    public interface ProgressListener {
        /** Dipanggil dari thread yang menjalankan {@link #generate}. total 0 = tidak diketahui. */
        void onProgress(String stage, long completed, long total);
    }

    private static boolean loaded;

    private NativeEngine() {
    }

    public static synchronized void load() {
        if (!loaded) {
            System.loadLibrary("lvbridge");
            loaded = true;
        }
    }

    public static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    public static native String systemInfo();

    /**
     * Menjalankan satu skrip pipeline.
     *
     * @param frames      tiap elemen RGB berselang-seling width × height × 3
     * @param options     pasangan kunci, nilai untuk konteks mesin
     * @return satu array RGB per nama di outputNames
     * @throws RuntimeException berisi pesan kesalahan dari mesin
     */
    public static native byte[][] generate(byte[] script, String[] frameNames, byte[][] frames, int width, int height,
                                           byte[] prompt, byte[] negative, String[] outputNames, String[] options,
                                           String logPath, ProgressListener listener);
}
