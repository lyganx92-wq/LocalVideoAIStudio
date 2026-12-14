package id.localvideo.studio.core;

/**
 * Gerakan kamera secara geometris: foto digeser, diperbesar, atau diputar sedikit untuk tiap
 * frame sebelum masuk ke model. AI lalu menggambar ulang di atas hasil itu. Model AnimateDiff
 * sendiri tidak punya kendali kamera yang bisa diandalkan.
 */
public final class CameraMotion {
    private CameraMotion() {
    }

    /** Pemetaan piksel keluaran (dari titik tengah) ke koordinat sumber pada ukuran keluaran. */
    public static final class Transform {
        public final float zoom;
        public final float offsetX;
        public final float offsetY;
        public final float angle;

        Transform(float zoom, float offsetX, float offsetY, float angle) {
            this.zoom = zoom;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.angle = angle;
        }
    }

    public static Transform transform(String mode, float amount, int frame, int frames, int width, int height) {
        float t = frames <= 1 ? 0f : frame / (float) (frames - 1);
        float zoom = 1f;
        float ox = 0f;
        float oy = 0f;
        float angle = 0f;
        float panZoom = 1f + 0.30f * amount;
        float maxX = (1f - 1f / panZoom) * width / 2f;
        float maxY = (1f - 1f / panZoom) * height / 2f;
        switch (mode) {
            case "zoom_in":
                zoom = 1f + 0.35f * amount * t;
                break;
            case "zoom_out":
                zoom = 1f + 0.35f * amount * (1f - t);
                break;
            case "pan_left":
                zoom = panZoom;
                ox = -maxX * t;
                break;
            case "pan_right":
                zoom = panZoom;
                ox = maxX * t;
                break;
            case "pan_up":
                zoom = panZoom;
                oy = -maxY * t;
                break;
            case "pan_down":
                zoom = panZoom;
                oy = maxY * t;
                break;
            case "rotate_cw":
            case "rotate_ccw":
                zoom = 1f + 0.27f * amount;
                angle = (float) Math.toRadians(10.0 * amount * t) * ("rotate_cw".equals(mode) ? 1f : -1f);
                break;
            default:
                break;
        }
        return new Transform(zoom, ox, oy, angle);
    }

    /**
     * Menggambar satu frame.
     *
     * @param argb sumber berukuran sw × sh (piksel ARGB), rasio sama dengan keluaran
     * @return RGB berselang-seling, width × height × 3 (susunan tensor [3, W, H] milik mesin)
     */
    public static byte[] render(int[] argb, int sw, int sh, int width, int height, Transform tr) {
        byte[] out = new byte[width * height * 3];
        float scaleX = sw / (float) width;
        float scaleY = sh / (float) height;
        float cos = (float) Math.cos(-tr.angle);
        float sin = (float) Math.sin(-tr.angle);
        float[] acc = new float[3];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                acc[0] = acc[1] = acc[2] = 0f;
                for (int sub = 0; sub < 4; sub++) {
                    float dx = x + ((sub & 1) == 0 ? 0.25f : 0.75f) - width / 2f;
                    float dy = y + ((sub & 2) == 0 ? 0.25f : 0.75f) - height / 2f;
                    float rx = (dx * cos - dy * sin) / tr.zoom + tr.offsetX + width / 2f;
                    float ry = (dx * sin + dy * cos) / tr.zoom + tr.offsetY + height / 2f;
                    bilinear(argb, sw, sh, rx * scaleX - 0.5f, ry * scaleY - 0.5f, acc);
                }
                int i = (y * width + x) * 3;
                out[i] = (byte) Math.min(255, Math.round(acc[0] / 4f));
                out[i + 1] = (byte) Math.min(255, Math.round(acc[1] / 4f));
                out[i + 2] = (byte) Math.min(255, Math.round(acc[2] / 4f));
            }
        }
        return out;
    }

    private static void bilinear(int[] src, int w, int h, float x, float y, float[] acc) {
        float cx = Math.max(0f, Math.min(x, w - 1f));
        float cy = Math.max(0f, Math.min(y, h - 1f));
        int x0 = (int) cx;
        int y0 = (int) cy;
        int x1 = Math.min(x0 + 1, w - 1);
        int y1 = Math.min(y0 + 1, h - 1);
        float fx = cx - x0;
        float fy = cy - y0;
        int a = src[y0 * w + x0];
        int b = src[y0 * w + x1];
        int c = src[y1 * w + x0];
        int d = src[y1 * w + x1];
        for (int k = 0; k < 3; k++) {
            int shift = 16 - 8 * k;
            float top = ((a >> shift) & 0xFF) * (1f - fx) + ((b >> shift) & 0xFF) * fx;
            float bottom = ((c >> shift) & 0xFF) * (1f - fx) + ((d >> shift) & 0xFF) * fx;
            acc[k] += top * (1f - fy) + bottom * fy;
        }
    }
}
