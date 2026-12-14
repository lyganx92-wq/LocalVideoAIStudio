package id.localvideo.studio.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.sun.net.httpserver.HttpServer;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class CoreTest {

    private static GenParams ready() {
        GenParams p = new GenParams();
        p.seed = 42;
        return p;
    }

    private static ScriptBuilder.Models models() {
        return new ScriptBuilder.Models("/m/base.gguf", "/m/motion.safetensors", "/m/lcm.safetensors", "/m/tae.safetensors");
    }

    @Test
    public void defaultsAreValidAndRoundTrip() {
        GenParams p = ready();
        assertNull(p.validate());
        p.prompt = "rambut tertiup angin \"kencang\"\nbaris dua 🌬";
        p.camera = "zoom_in";
        p.cfg = 2.5f;
        GenParams q = GenParams.fromProperties(p.toProperties());
        assertEquals(p.prompt, q.prompt);
        assertEquals("zoom_in", q.camera);
        assertEquals(2.5f, q.cfg, 0f);
        assertEquals(42, q.seed);
    }

    @Test
    public void invalidValuesAreRejected() {
        GenParams p = ready();
        p.width = 250;
        assertNotNull(p.validate());
        p = ready();
        p.frames = 99;
        assertNotNull(p.validate());
        p = ready();
        p.strength = Float.NaN;
        assertNotNull(p.validate());
        p = ready();
        p.sampler = "x\") evil(";
        assertNotNull(p.validate());
    }

    @Test
    public void retainedStepsStayInRange() {
        GenParams p = ready();
        for (int steps = 1; steps <= 50; steps++) {
            for (float s = 0.05f; s <= 1f; s += 0.05f) {
                p.steps = steps;
                p.strength = s;
                assertTrue(p.retainedSteps() >= 1 && p.retainedSteps() <= steps);
            }
        }
    }

    @Test
    public void scriptWithoutCameraUsesOneImage() {
        GenParams p = ready();
        String s = ScriptBuilder.build(p, models());
        assertEquals(1, ScriptBuilder.inputImageCount(p));
        assertTrue(s.contains("fn main(f0, prompt, negative)"));
        assertTrue(s.contains("tensor::broadcast_to(l0, latent_shape"));
        assertTrue(s.contains("params_backend = \"disk\""));
        assertTrue(s.contains("denoise_mask = mask"));
        assertTrue(s.contains("v7 = vae_decode"));
        assertFalse(s.contains("v8 = "));
        assertTrue(s.contains("cfg(pos, neg, scale = 1.5000)"));
    }

    @Test
    public void scriptOptionsAreHonoured() {
        GenParams p = ready();
        p.camera = "pan_left";
        p.cfg = 1f;
        p.anchor = "free";
        p.lowMemory = false;
        p.useLcmLora = false;
        p.tinyVae = false;
        String s = ScriptBuilder.build(p, models());
        assertEquals(8, ScriptBuilder.inputImageCount(p));
        assertTrue(s.contains("fn main(f0, f1, f2, f3, f4, f5, f6, f7, prompt, negative)"));
        assertTrue(s.contains("tensor::concat([l0, l1"));
        assertFalse(s.contains("neg = "));
        assertFalse(s.contains("denoise_mask"));
        assertFalse(s.contains("params_backend"));
        assertFalse(s.contains("load_lora"));
        assertTrue(s.contains("load_vae(\"/m/base.gguf\""));
    }

    @Test
    public void scriptEscapesPathsAndNeverEmbedsPrompt() {
        GenParams p = ready();
        p.prompt = "RAHASIA";
        String s = ScriptBuilder.build(p, new ScriptBuilder.Models("/m/a\"b\\c.gguf", "/m/mm", "/m/l", "/m/t"));
        assertTrue(s.contains("\"/m/a\\\"b\\\\c.gguf\""));
        assertFalse(s.contains("RAHASIA"));
    }

    @Test
    public void maskLocksFirstFrameAndRises() {
        float[] w = FrameMask.weights("ramp", 8);
        assertEquals(0f, w[0], 0f);
        assertEquals(1f, w[7], 1e-6f);
        for (int i = 1; i < 8; i++) assertTrue(w[i] > w[i - 1]);
        assertArrayEquals(new float[] {0f, 1f, 1f}, FrameMask.weights("first", 3), 0f);
        assertNull(FrameMask.weights("free", 8));
    }

    @Test
    public void identityCameraKeepsPixels() {
        int w = 8;
        int[] src = new int[w * w];
        for (int i = 0; i < src.length; i++) src[i] = 0xFF000000 | (100 << 16) | (150 << 8) | 200;
        byte[] out = CameraMotion.render(src, w, w, w, w, CameraMotion.transform("none", 1f, 3, 8, w, w));
        assertEquals(w * w * 3, out.length);
        assertEquals(100, out[0] & 0xFF);
        assertEquals(150, out[1] & 0xFF);
        assertEquals(200, out[2] & 0xFF);
    }

    @Test
    public void cameraNeverSamplesOutsideThePhoto() {
        int width = 384;
        int height = 256;
        for (String mode : GenParams.CAMERAS) {
            if ("none".equals(mode)) continue;
            for (int frame = 0; frame < 8; frame++) {
                CameraMotion.Transform t = CameraMotion.transform(mode, 1f, frame, 8, width, height);
                float cos = (float) Math.cos(-t.angle);
                float sin = (float) Math.sin(-t.angle);
                for (int corner = 0; corner < 4; corner++) {
                    float dx = (corner & 1) == 0 ? -width / 2f : width / 2f;
                    float dy = (corner & 2) == 0 ? -height / 2f : height / 2f;
                    float x = (dx * cos - dy * sin) / t.zoom + t.offsetX + width / 2f;
                    float y = (dx * sin + dy * cos) / t.zoom + t.offsetY + height / 2f;
                    assertTrue(mode + " x=" + x, x >= -0.01f && x <= width + 0.01f);
                    assertTrue(mode + " y=" + y, y >= -0.01f && y <= height + 0.01f);
                }
            }
        }
    }

    @Test
    public void yuvConvertsPrimaries() {
        byte[] white = new byte[2 * 2 * 3];
        for (int i = 0; i < white.length; i++) white[i] = (byte) 255;
        ByteBuffer y = ByteBuffer.allocate(4);
        ByteBuffer u = ByteBuffer.allocate(1);
        ByteBuffer v = ByteBuffer.allocate(1);
        Yuv.fill(white, 2, 2, y, 2, 1, u, 1, 1, v, 1, 1);
        assertEquals(235, y.get(3) & 0xFF);
        assertEquals(128, u.get(0) & 0xFF);
        assertEquals(128, v.get(0) & 0xFF);
        assertArrayEquals(new int[] {0, 1, 2, 3, 2, 1}, Yuv.playbackOrder(4, true));
        assertArrayEquals(new int[] {0, 1, 2, 3}, Yuv.playbackOrder(4, false));
    }

    @Test
    public void historyListsOnlyFinishedEntries() throws IOException {
        File root = Files.createTempDirectory("hist").toFile();
        HistoryStore store = new HistoryStore(root);
        File done = store.newEntry(2000);
        new FileOutputStream(new File(done, "video.mp4")).close();
        Properties meta = new Properties();
        meta.setProperty("prompt", "a");
        store.commit(done, meta);
        File half = store.newEntry(3000);
        assertEquals(1, store.list().size());
        store.removeIncomplete();
        assertFalse(half.exists());
        store.delete(store.list().get(0));
        assertTrue(store.list().isEmpty());
        HistoryStore.deleteRecursively(root);
    }

    @Test
    public void catalogIsConsistent() {
        for (ModelCatalog.Spec s : ModelCatalog.builtIn()) {
            assertEquals(s.id, 64, s.sha256.length());
            assertTrue(s.sha256.matches("[0-9a-f]+"));
            assertTrue(s.url.startsWith("https://"));
            assertTrue(s.size > 1_000_000);
        }
        for (String id : ModelCatalog.recommendedIds()) assertNotNull(ModelCatalog.find(ModelCatalog.builtIn(), id));
    }

    /** Server lokal: pengalihan, Range, lalu verifikasi. */
    @Test
    public void downloaderResumesThroughRedirectAndVerifies() throws Exception {
        final byte[] payload = new byte[3 * 1024 * 1024 + 17];
        new java.util.Random(7).nextBytes(payload);
        final AtomicInteger ranged = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/start", x -> {
            x.getResponseHeaders().add("Location", "/file");
            x.sendResponseHeaders(302, -1);
            x.close();
        });
        server.createContext("/file", x -> {
            String range = x.getRequestHeaders().getFirst("Range");
            int from = 0;
            if (range != null) {
                from = Integer.parseInt(range.substring(6, range.length() - 1));
                ranged.incrementAndGet();
            }
            x.sendResponseHeaders(range == null ? 200 : 206, payload.length - from);
            try (OutputStream out = x.getResponseBody()) {
                out.write(payload, from, payload.length - from);
            }
        });
        server.start();
        try {
            File dir = Files.createTempDirectory("dl").toFile();
            File source = new File(dir, "source");
            try (FileOutputStream out = new FileOutputStream(source)) {
                out.write(payload);
            }
            String hash = Downloader.sha256Of(source, (a, b, c) -> { }, new AtomicBoolean());
            File dest = new File(dir, "model.bin");
            try (FileOutputStream out = new FileOutputStream(dest.getPath() + ".part")) {
                out.write(payload, 0, 1000);
            }
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/start";
            Downloader.download(url, dest, payload.length, hash, (a, b, c) -> { }, new AtomicBoolean());
            assertEquals(1, ranged.get());
            assertArrayEquals(payload, Files.readAllBytes(dest.toPath()));

            File bad = new File(dir, "bad.bin");
            try {
                Downloader.download(url, bad, payload.length, hash.replace(hash.charAt(0), hash.charAt(0) == '0' ? '1' : '0'),
                        (a, b, c) -> { }, new AtomicBoolean());
                fail("hash salah harus ditolak");
            } catch (IOException expected) {
                assertTrue(expected.getMessage().contains("SHA-256"));
            }
            assertFalse(bad.exists());
            assertFalse(new File(bad.getPath() + ".part").exists());

            try {
                Downloader.download(url, new File(dir, "c.bin"), payload.length, hash, (a, b, c) -> { }, new AtomicBoolean(true));
                fail("pembatalan harus melempar");
            } catch (Downloader.Cancelled expected) {
                // benar
            }
            HistoryStore.deleteRecursively(dir);
        } finally {
            server.stop(0);
        }
    }
}
