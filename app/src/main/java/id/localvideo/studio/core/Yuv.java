package id.localvideo.studio.core;

import java.nio.ByteBuffer;

/** Konversi RGB ke YUV 4:2:0 (BT.601, rentang terbatas) untuk encoder video. */
public final class Yuv {
    private Yuv() {
    }

    public static void fill(byte[] rgb, int width, int height,
                            ByteBuffer y, int yRowStride, int yPixelStride,
                            ByteBuffer u, int uRowStride, int uPixelStride,
                            ByteBuffer v, int vRowStride, int vPixelStride) {
        for (int row = 0; row < height; row++) {
            for (int col = 0; col < width; col++) {
                int i = (row * width + col) * 3;
                int r = rgb[i] & 0xFF;
                int g = rgb[i + 1] & 0xFF;
                int b = rgb[i + 2] & 0xFF;
                int luma = ((66 * r + 129 * g + 25 * b + 128) >> 8) + 16;
                y.put(row * yRowStride + col * yPixelStride, (byte) luma);
            }
        }
        for (int row = 0; row < height / 2; row++) {
            for (int col = 0; col < width / 2; col++) {
                int r = 0;
                int g = 0;
                int b = 0;
                for (int k = 0; k < 4; k++) {
                    int i = ((row * 2 + (k >> 1)) * width + col * 2 + (k & 1)) * 3;
                    r += rgb[i] & 0xFF;
                    g += rgb[i + 1] & 0xFF;
                    b += rgb[i + 2] & 0xFF;
                }
                r = (r + 2) / 4;
                g = (g + 2) / 4;
                b = (b + 2) / 4;
                int cb = ((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128;
                int cr = ((112 * r - 94 * g - 18 * b + 128) >> 8) + 128;
                u.put(row * uRowStride + col * uPixelStride, (byte) cb);
                v.put(row * vRowStride + col * vPixelStride, (byte) cr);
            }
        }
    }

    /** Urutan frame yang ditampilkan; boomerang = maju lalu mundur tanpa mengulang ujung. */
    public static int[] playbackOrder(int frames, boolean boomerang) {
        int count = boomerang && frames > 2 ? frames * 2 - 2 : frames;
        int[] order = new int[count];
        for (int i = 0; i < count; i++) order[i] = i < frames ? i : 2 * frames - 2 - i;
        return order;
    }
}
