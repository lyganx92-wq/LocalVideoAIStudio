import id.localvideo.studio.NativeEngine;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Menguji perpindahan data Java ↔ C++ dengan mesin tiruan. Bukan uji AI. */
public class BridgeTest {
    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        System.loadLibrary("lvbridge");
        check("mock engine".equals(NativeEngine.systemInfo()), "info");

        int w = 64;
        int h = 64;
        byte[] frame = new byte[w * h * 3];
        Arrays.fill(frame, (byte) 7);
        String prompt = "angin kencang \"rambut\" 🌬";
        File log = File.createTempFile("engine", ".log");
        List<String> progress = new ArrayList<>();
        NativeEngine.ProgressListener listener = (stage, done, total) -> progress.add(stage + " " + done + "/" + total);

        for (int round = 0; round < 200; round++) {
            progress.clear();
            byte[][] out = NativeEngine.generate(NativeEngine.utf8("fn main() {}"), new String[] {"f0"},
                    new byte[][] {frame}, w, h, NativeEngine.utf8(prompt), NativeEngine.utf8("buram"),
                    new String[] {"v0", "v1"}, new String[] {"n_threads", "4"}, log.getPath(), listener);
            check(out.length == 2 && out[1].length == frame.length, "output shape");
            byte[] expected = prompt.getBytes(StandardCharsets.UTF_8);
            check(Arrays.equals(Arrays.copyOf(out[0], expected.length), expected), "utf-8 prompt");
            check(out[0][expected.length] == 7, "pixels");
            check(progress.equals(Arrays.asList("sampling 1/3", "sampling 2/3", "sampling 3/3")), "progress " + progress);
        }
        check(new String(Files.readAllBytes(log.toPath()), StandardCharsets.UTF_8).contains("mock run"), "log");

        expectFailure("engine status 8", "FAIL", new String[] {"f0"}, new byte[][] {frame}, new String[0], listener, log);
        expectFailure("rejected option", "ok", new String[] {"f0"}, new byte[][] {frame},
                new String[] {"bad_key", "1"}, listener, log);
        expectFailure("wrong size", "ok", new String[] {"f0"}, new byte[][] {new byte[5]}, new String[0], listener, log);
        expectFailure("frame count", "ok", new String[] {"f0", "f1"}, new byte[][] {frame}, new String[0], listener, log);
        System.out.println("BridgeTest OK");
    }

    static void expectFailure(String needle, String script, String[] names, byte[][] frames, String[] options,
                              NativeEngine.ProgressListener listener, File log) {
        try {
            NativeEngine.generate(NativeEngine.utf8(script), names, frames, 64, 64, NativeEngine.utf8("p"),
                    NativeEngine.utf8("n"), new String[] {"v0"}, options, log.getPath(), listener);
        } catch (RuntimeException e) {
            check(e.getMessage().contains(needle), "message: " + e.getMessage());
            return;
        }
        throw new AssertionError("expected failure: " + needle);
    }
}
