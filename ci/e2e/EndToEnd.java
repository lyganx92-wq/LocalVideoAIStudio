import id.localvideo.studio.NativeEngine;
import id.localvideo.studio.core.CameraMotion;
import id.localvideo.studio.core.Downloader;
import id.localvideo.studio.core.GenParams;
import id.localvideo.studio.core.ModelCatalog;
import id.localvideo.studio.core.Presets;
import id.localvideo.studio.core.ScriptBuilder;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Uji inferensi nyata di mesin x86 (GitHub Actions): jembatan JNI, skrip, dan model yang sama
 * dengan di HP. Argumen: download | run <1|2>.
 */
public final class EndToEnd {
    static final File MODELS = new File("e2e-models");

    public static void main(String[] args) throws Exception {
        MODELS.mkdirs();
        if (args[0].equals("download")) {
            for (String id : ModelCatalog.recommendedIds()) {
                ModelCatalog.Spec s = ModelCatalog.find(ModelCatalog.builtIn(), id);
                long began = System.currentTimeMillis();
                Downloader.download(s.url, new File(MODELS, s.fileName), s.size, s.sha256,
                        (phase, done, total) -> { }, new AtomicBoolean());
                System.out.println("unduhan OK (ukuran + SHA-256): " + s.fileName + " "
                        + (System.currentTimeMillis() - began) / 1000 + " dtk");
            }
            return;
        }
        boolean camera = args[1].equals("2");
        GenParams p = new GenParams();
        Presets.apply(camera ? 0 : 1, p);
        p.threads = 4;
        p.seed = 42;
        p.prompt = "mountain lake at sunset, clouds drifting, water rippling, cinematic";
        if (camera) p.camera = "zoom_in";

        BufferedImage picture = picture(p.width * 2, p.height * 2);
        int[] argb = picture.getRGB(0, 0, picture.getWidth(), picture.getHeight(), null, 0, picture.getWidth());
        byte[][] inputs = new byte[ScriptBuilder.inputImageCount(p)][];
        for (int i = 0; i < inputs.length; i++) {
            inputs[i] = CameraMotion.render(argb, picture.getWidth(), picture.getHeight(), p.width, p.height,
                    CameraMotion.transform(inputs.length == 1 ? "none" : p.camera, p.cameraAmount, i, p.frames,
                            p.width, p.height));
        }
        ScriptBuilder.Models models = new ScriptBuilder.Models(path("sd15-q8"), path("mm-v15"), path("lcm-lora"),
                path("taesd"));
        String script = ScriptBuilder.build(p, models);
        System.out.println(script);
        NativeEngine.load();
        System.out.println(NativeEngine.systemInfo());
        String[] options = {"n_threads", "4", "enable_mmap", "on", "embed_metadata", "off"};
        long began = System.currentTimeMillis();
        String[] last = {""};
        byte[][] frames;
        try {
            frames = NativeEngine.generate(NativeEngine.utf8(script), ScriptBuilder.inputNames(p), inputs,
                    p.width, p.height, NativeEngine.utf8(p.prompt), NativeEngine.utf8(p.negativePrompt),
                    ScriptBuilder.outputNames(p), options, "engine-" + args[1] + ".log",
                    (stage, done, total) -> {
                        if (stage.equals("sampling") || !stage.equals(last[0])) {
                            System.out.println((System.currentTimeMillis() - began) / 1000 + " dtk  " + stage + " "
                                    + done + "/" + total);
                            last[0] = stage;
                        }
                    });
        } finally {
            File log = new File("engine-" + args[1] + ".log");
            if (log.isFile()) System.out.println(new String(Files.readAllBytes(log.toPath()), "UTF-8"));
        }
        System.out.println("SELESAI: " + frames.length + " frame, " + (System.currentTimeMillis() - began) / 1000
                + " dtk, RAM puncak proses " + peakMb() + " MB (termasuk JVM)");
        System.out.printf("beda frame pertama vs foto: %.1f ; frame pertama vs terakhir: %.1f (skala 0-255)%n",
                difference(inputs[0], frames[0]), difference(frames[0], frames[frames.length - 1]));

        BufferedImage sheet = new BufferedImage(p.width * (frames.length + 1), p.height, BufferedImage.TYPE_INT_RGB);
        draw(sheet, inputs[0], 0, p.width, p.height);
        for (int i = 0; i < frames.length; i++) draw(sheet, frames[i], (i + 1) * p.width, p.width, p.height);
        ImageIO.write(sheet, "png", new File("hasil-uji-" + args[1] + ".png"));
    }

    static String path(String id) throws IOException {
        File f = new File(MODELS, ModelCatalog.find(ModelCatalog.builtIn(), id).fileName);
        if (!f.isFile()) throw new IOException("tidak ada: " + f);
        return f.getAbsolutePath();
    }

    static BufferedImage picture(int w, int h) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(40, 60, 140), 0, h * 0.6f, new Color(250, 150, 80)));
        g.fillRect(0, 0, w, h);
        g.setColor(new Color(255, 230, 150));
        g.fillOval(w * 6 / 10, h * 3 / 10, w / 6, h / 6);
        g.setColor(new Color(60, 40, 80));
        g.fillPolygon(new int[] {0, w / 4, w / 2, w * 3 / 4, w}, new int[] {h * 6 / 10, h * 3 / 10, h * 6 / 10,
                h * 4 / 10, h * 6 / 10}, 5);
        g.setPaint(new GradientPaint(0, h * 0.6f, new Color(180, 100, 90), 0, h, new Color(20, 30, 70)));
        g.fillRect(0, h * 6 / 10, w, h);
        g.dispose();
        return image;
    }

    static void draw(BufferedImage sheet, byte[] rgb, int left, int w, int h) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = (y * w + x) * 3;
                sheet.setRGB(left + x, y, ((rgb[i] & 0xFF) << 16) | ((rgb[i + 1] & 0xFF) << 8) | (rgb[i + 2] & 0xFF));
            }
        }
    }

    static double difference(byte[] a, byte[] b) {
        long sum = 0;
        for (int i = 0; i < a.length; i++) sum += Math.abs((a[i] & 0xFF) - (b[i] & 0xFF));
        return sum / (double) a.length;
    }

    static long peakMb() throws IOException {
        for (String line : Files.readAllLines(new File("/proc/self/status").toPath())) {
            if (line.startsWith("VmHWM:")) return Long.parseLong(line.replaceAll("[^0-9]", "")) / 1024;
        }
        return 0;
    }
}
