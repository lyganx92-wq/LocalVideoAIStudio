package id.localvideo.studio;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.VideoView;

import id.localvideo.studio.core.GenParams;
import id.localvideo.studio.core.HistoryStore;
import id.localvideo.studio.core.ModelCatalog;
import id.localvideo.studio.core.Presets;
import id.localvideo.studio.core.Props;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
import java.util.Random;

final class CreatePage extends MainActivity.Page {
    private static final int PICK = 10;
    private static final int[][] SIZES = {{256, 256}, {256, 384}, {384, 256}, {320, 320}, {384, 384}, {512, 512}};
    private static final String[] CAMERA_LABELS = {
            "Diam", "Zoom masuk", "Zoom keluar", "Geser kiri", "Geser kanan", "Geser atas", "Geser bawah",
            "Putar searah jarum jam", "Putar berlawanan"
    };
    private static final String[] ANCHOR_LABELS = {
            "Bertahap: mulai dari foto", "Hanya frame pertama dikunci", "Bebas (paling jauh dari foto)"
    };

    private final MainActivity a;
    private final ScrollView scroll;
    private final ImageView preview;
    private final Spinner crop;
    private final EditText prompt;
    private final EditText negative;
    private final EditText seed;
    private final Spinner preset;
    private final Spinner camera;
    private final Spinner anchor;
    private final Spinner size;
    private final Spinner sampler;
    private final Spinner scheduler;
    private final Ui.Slider cameraAmount;
    private final Ui.Slider strength;
    private final Ui.Slider frames;
    private final Ui.Slider fps;
    private final Ui.Slider steps;
    private final Ui.Slider cfg;
    private final Ui.Slider loraWeight;
    private final Switch lcm;
    private final Switch tinyVae;
    private final Switch boomerang;
    private final TextView info;
    private final TextView statusText;
    private final ProgressBar progress;
    private final Button generate;
    private final Button cancel;
    private final LinearLayout result;
    private final VideoView video;
    private String shownResult = "";
    private boolean busy;

    CreatePage(MainActivity activity) {
        a = activity;
        GenParams p = a.prefs.params();
        LinearLayout page = Ui.column(a);
        page.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        scroll = new ScrollView(a);
        scroll.addView(page);

        LinearLayout image = Ui.card(a, page);
        preview = new ImageView(a);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(Ui.dp(a, 320));
        image.addView(preview);
        image.addView(Ui.button(a, "Pilih gambar", true, this::pick));
        crop = Ui.spinner(a, image, "Cara memotong foto",
                new String[] {"Tengah", "Atas / kiri", "Bawah / kanan"}, a.prefs.flag("cropTop", false) ? 1 : 0);

        LinearLayout words = Ui.card(a, page);
        words.addView(Ui.text(a, "Prompt (bahasa Inggris jauh lebih dipahami model)", 13, Ui.MUTED));
        prompt = Ui.input(a, "mis. hair blowing in the wind, gentle smile, cinematic", 3);
        prompt.setText(p.prompt);
        words.addView(prompt);
        negative = Ui.input(a, "Negative prompt (aktif bila CFG > 1)", 2);
        negative.setText(p.negativePrompt);
        words.addView(negative);

        LinearLayout motion = Ui.card(a, page);
        preset = Ui.spinner(a, motion, "Preset", Presets.NAMES, 1);
        motion.addView(Ui.button(a, "Terapkan preset", false, () -> {
            GenParams g = collect();
            Presets.apply(preset.getSelectedItemPosition(), g);
            apply(g);
        }));
        camera = Ui.spinner(a, motion, "Gerakan kamera (geometris, lalu digambar ulang AI)", CAMERA_LABELS,
                GenParams.indexOf(GenParams.CAMERAS, p.camera));
        cameraAmount = new Ui.Slider(a, motion, "Kekuatan gerakan kamera", 0, 1, 0.05f, p.cameraAmount);
        strength = new Ui.Slider(a, motion, "Intensitas gerak (makin besar, makin berubah)", 0.05f, 1, 0.05f, p.strength);
        anchor = Ui.spinner(a, motion, "Jangkar foto", ANCHOR_LABELS, GenParams.indexOf(GenParams.ANCHORS, p.anchor));

        LinearLayout more = Ui.card(a, page);
        LinearLayout advanced = Ui.column(a);
        advanced.setVisibility(View.GONE);
        more.addView(Ui.button(a, "Pengaturan lanjutan", false, () ->
                advanced.setVisibility(advanced.getVisibility() == View.GONE ? View.VISIBLE : View.GONE)));
        more.addView(advanced);
        String[] sizes = new String[SIZES.length];
        int selected = 0;
        for (int i = 0; i < SIZES.length; i++) {
            sizes[i] = SIZES[i][0] + " × " + SIZES[i][1];
            if (SIZES[i][0] == p.width && SIZES[i][1] == p.height) selected = i;
        }
        size = Ui.spinner(a, advanced, "Resolusi", sizes, selected);
        frames = new Ui.Slider(a, advanced, "Jumlah frame", 2, GenParams.MAX_FRAMES, 1, p.frames);
        fps = new Ui.Slider(a, advanced, "FPS", 1, 24, 1, p.fps);
        steps = new Ui.Slider(a, advanced, "Langkah", 1, 30, 1, p.steps);
        cfg = new Ui.Slider(a, advanced, "CFG (>1 = dua kali lebih lama)", 1, 12, 0.5f, p.cfg);
        advanced.addView(Ui.text(a, "Seed (-1 = acak)", 13, Ui.MUTED));
        seed = Ui.input(a, "-1", 1);
        seed.setText(Long.toString(p.seed));
        advanced.addView(seed);
        sampler = Ui.spinner(a, advanced, "Sampler", GenParams.SAMPLERS,
                GenParams.indexOf(GenParams.SAMPLERS, p.sampler));
        scheduler = Ui.spinner(a, advanced, "Scheduler", GenParams.SCHEDULERS,
                GenParams.indexOf(GenParams.SCHEDULERS, p.scheduler));
        lcm = Ui.toggle(a, advanced, "Akselerator LCM (matikan untuk euler 20+ langkah, CFG 7)", p.useLcmLora);
        loraWeight = new Ui.Slider(a, advanced, "Bobot LCM", 0, 1.5f, 0.05f, p.loraWeight);
        tinyVae = Ui.toggle(a, advanced, "Decoder ringan TAESD", p.tinyVae);
        boomerang = Ui.toggle(a, advanced, "Putar maju-mundur (durasi hampir 2×)", p.boomerang);

        LinearLayout run = Ui.card(a, page);
        info = Ui.text(a, "", 13, Ui.MUTED);
        run.addView(info);
        generate = Ui.button(a, "Generate video", true, this::start);
        run.addView(generate);
        cancel = Ui.button(a, "Batalkan", false, () -> EngineService.cancel(a));
        run.addView(cancel);
        progress = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        run.addView(progress);
        statusText = Ui.text(a, "", 14, Ui.TEXT);
        run.addView(statusText);
        run.addView(Ui.button(a, "Salin log mesin", false, this::copyLog));

        result = Ui.card(a, page);
        video = new VideoView(a);
        result.addView(video, new LinearLayout.LayoutParams(-1, Ui.dp(a, 300)));
        video.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            video.start();
        });
        result.addView(Ui.button(a, "Simpan ke galeri HP", true, this::save));
        result.setVisibility(View.GONE);

        for (Ui.Slider s : new Ui.Slider[] {frames, fps, steps, cfg, strength}) s.onChange = this::updateInfo;
        cancel.setVisibility(View.GONE);
        progress.setVisibility(View.GONE);
        showPicked();
        updateInfo();
    }

    @Override
    View view() {
        return scroll;
    }

    @Override
    void onShow() {
        updateInfo();
    }

    private GenParams collect() {
        GenParams p = a.prefs.params();
        p.prompt = prompt.getText().toString();
        p.negativePrompt = negative.getText().toString();
        int[] s = SIZES[size.getSelectedItemPosition()];
        p.width = s[0];
        p.height = s[1];
        p.frames = frames.getInt();
        p.fps = fps.getInt();
        p.steps = steps.getInt();
        p.cfg = cfg.get();
        p.strength = Math.min(1f, strength.get());
        try {
            p.seed = Long.parseLong(seed.getText().toString().trim());
        } catch (NumberFormatException e) {
            p.seed = -1;
        }
        p.sampler = GenParams.SAMPLERS[sampler.getSelectedItemPosition()];
        p.scheduler = GenParams.SCHEDULERS[scheduler.getSelectedItemPosition()];
        p.useLcmLora = lcm.isChecked();
        p.loraWeight = loraWeight.get();
        p.tinyVae = tinyVae.isChecked();
        p.boomerang = boomerang.isChecked();
        p.camera = GenParams.CAMERAS[camera.getSelectedItemPosition()];
        p.cameraAmount = cameraAmount.get();
        p.anchor = GenParams.ANCHORS[anchor.getSelectedItemPosition()];
        return p;
    }

    void apply(GenParams p) {
        prompt.setText(p.prompt);
        negative.setText(p.negativePrompt);
        for (int i = 0; i < SIZES.length; i++) {
            if (SIZES[i][0] == p.width && SIZES[i][1] == p.height) size.setSelection(i);
        }
        frames.set(p.frames);
        fps.set(p.fps);
        steps.set(p.steps);
        cfg.set(p.cfg);
        strength.set(p.strength);
        seed.setText(Long.toString(p.seed));
        sampler.setSelection(Math.max(0, GenParams.indexOf(GenParams.SAMPLERS, p.sampler)));
        scheduler.setSelection(Math.max(0, GenParams.indexOf(GenParams.SCHEDULERS, p.scheduler)));
        lcm.setChecked(p.useLcmLora);
        loraWeight.set(p.loraWeight);
        tinyVae.setChecked(p.tinyVae);
        boomerang.setChecked(p.boomerang);
        camera.setSelection(Math.max(0, GenParams.indexOf(GenParams.CAMERAS, p.camera)));
        cameraAmount.set(p.cameraAmount);
        anchor.setSelection(Math.max(0, GenParams.indexOf(GenParams.ANCHORS, p.anchor)));
        a.prefs.saveParams(p);
        updateInfo();
    }

    void remember() {
        a.prefs.saveParams(collect());
        a.prefs.setFlag("cropTop", crop.getSelectedItemPosition() == 1);
    }

    private void updateInfo() {
        if (info == null || boomerang == null) return;
        GenParams p = collect();
        info.setText(String.format(Locale.ROOT, "Durasi %.1f dtk · beban %.1f× preset dasar · risiko RAM %s",
                p.durationSeconds(), Presets.relativeLoad(p), Presets.memoryRisk(p)));
    }

    private void pick() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        a.startActivityForResult(i, PICK);
    }

    @Override
    void onResult(int request, Intent data) {
        if (request != PICK) return;
        Uri uri = data.getData();
        new Thread(() -> {
            try {
                Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(), uri),
                        (decoder, imageInfo, source) -> {
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            int longest = Math.max(imageInfo.getSize().getWidth(), imageInfo.getSize().getHeight());
                            decoder.setTargetSampleSize(Math.max(1, longest / 1536));
                        });
                try (FileOutputStream out = new FileOutputStream(Paths.picked(a))) {
                    b.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                a.runOnUiThread(this::showPicked);
            } catch (IOException | RuntimeException e) {
                a.runOnUiThread(() -> a.toast("Gambar tidak bisa dibuka: " + e.getMessage()));
            }
        }).start();
    }

    private void showPicked() {
        File f = Paths.picked(a);
        if (!f.isFile()) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = 2;
        preview.setImageBitmap(BitmapFactory.decodeFile(f.getPath(), o));
    }

    /** Potong sesuai rasio keluaran, lalu simpan pada 2× resolusi agar gerakan kamera tetap tajam. */
    private void prepareSource(int width, int height, int cropMode) throws IOException {
        Bitmap full = BitmapFactory.decodeFile(Paths.picked(a).getPath());
        if (full == null) throw new IOException("Gambar belum bisa dibaca");
        float ratio = width / (float) height;
        int cw = full.getWidth();
        int ch = Math.round(cw / ratio);
        if (ch > full.getHeight()) {
            ch = full.getHeight();
            cw = Math.round(ch * ratio);
        }
        cw = Math.max(1, Math.min(cw, full.getWidth()));
        ch = Math.max(1, Math.min(ch, full.getHeight()));
        float where = cropMode == 0 ? 0.5f : cropMode == 1 ? 0f : 1f;
        int x = Math.round((full.getWidth() - cw) * where);
        int y = Math.round((full.getHeight() - ch) * where);
        Bitmap part = Bitmap.createBitmap(full, x, y, cw, ch);
        Bitmap scaled = Bitmap.createScaledBitmap(part, width * 2, height * 2, true);
        try (FileOutputStream out = new FileOutputStream(Paths.source(a))) {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void start() {
        if (busy) return;
        if (!Paths.picked(a).isFile()) {
            a.toast("Pilih gambar dulu.");
            return;
        }
        GenParams p = collect();
        a.prefs.saveParams(p);
        String invalid = p.validate();
        if (invalid != null) {
            a.toast(invalid);
            return;
        }
        ModelCatalog.Spec base = a.store.active(ModelCatalog.Role.BASE);
        ModelCatalog.Spec motion = a.store.active(ModelCatalog.Role.MOTION);
        ModelCatalog.Spec lora = a.store.active(ModelCatalog.Role.LCM_LORA);
        ModelCatalog.Spec tae = a.store.active(ModelCatalog.Role.TINY_VAE);
        if (base == null || motion == null || (p.useLcmLora && lora == null) || (p.tinyVae && tae == null)) {
            a.toast("Model belum lengkap. Unduh paket wajib di tab Model.");
            a.show(1);
            return;
        }
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        a.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        Runnable go = () -> launch(p, base, motion, lora, tae);
        if (memory.availMem < 1_200_000_000L) {
            a.confirm(String.format(Locale.ROOT, "RAM tersedia hanya %.1f GB. Tutup aplikasi lain agar tidak gagal.",
                    memory.availMem / 1e9), go);
        } else {
            go.run();
        }
    }

    private void launch(GenParams p, ModelCatalog.Spec base, ModelCatalog.Spec motion, ModelCatalog.Spec lora,
                        ModelCatalog.Spec tae) {
        busy = true;
        generate.setEnabled(false);
        statusText.setText("Menyiapkan…");
        result.setVisibility(View.GONE);
        video.stopPlayback();
        int cropMode = crop.getSelectedItemPosition();
        if (p.seed < 0) p.seed = new Random().nextInt(Integer.MAX_VALUE);
        new Thread(() -> {
            try {
                prepareSource(p.width, p.height, cropMode);
                Properties request = new Properties();
                Properties params = p.toProperties();
                for (String key : params.stringPropertyNames()) request.setProperty("gen." + key, params.getProperty(key));
                request.setProperty("base", a.store.file(base).getPath());
                request.setProperty("motion", a.store.file(motion).getPath());
                if (lora != null) request.setProperty("lcm", a.store.file(lora).getPath());
                if (tae != null) request.setProperty("tae", a.store.file(tae).getPath());
                request.setProperty("autoSave", Boolean.toString(a.prefs.flag("autoSave", false)));
                request.setProperty("stopWhenHot", Boolean.toString(a.prefs.flag("stopWhenHot", true)));
                if (a.prefs.exportTree() != null) request.setProperty("exportTree", a.prefs.exportTree());
                Props.save(request, Paths.request(a));
                JobStatus s = new JobStatus();
                s.state = JobStatus.RUNNING;
                s.stage = "Menyiapkan";
                s.startedAt = System.currentTimeMillis();
                s.write(a);
                a.runOnUiThread(() -> EngineService.start(a));
            } catch (IOException | RuntimeException e) {
                a.runOnUiThread(() -> {
                    busy = false;
                    generate.setEnabled(true);
                    statusText.setText("Gagal: " + e.getMessage());
                });
            }
        }).start();
    }

    @Override
    void tick() {
        JobStatus s = JobStatus.read(a);
        boolean running = JobStatus.RUNNING.equals(s.state);
        long now = System.currentTimeMillis();
        if (running && now - s.startedAt > 20_000 && now - s.updatedAt > 8_000 && !engineAlive()) {
            s.state = JobStatus.ERROR;
            s.message = exitReason(s.startedAt);
            s.write(a);
            running = false;
        }
        if (s.state.isEmpty()) return;
        busy = running;
        generate.setEnabled(!running);
        cancel.setVisibility(running ? View.VISIBLE : View.GONE);
        progress.setVisibility(running ? View.VISIBLE : View.GONE);
        if (running) {
            progress.setIndeterminate(s.total <= 0);
            if (s.total > 0) progress.setProgress((int) (1000 * s.completed / s.total));
            long seconds = (now - s.startedAt) / 1000;
            String count = "Membuat gerakan".equals(s.stage) && s.total > 0 ? " " + s.completed + "/" + s.total : "";
            statusText.setText(s.stage + count + " · " + seconds / 60 + " mnt " + seconds % 60 + " dtk"
                    + (s.thermal >= 2 ? " · HP mulai panas" : ""));
        } else if (JobStatus.DONE.equals(s.state)) {
            statusText.setText("Selesai. " + s.message);
            if (!s.resultId.equals(shownResult)) {
                HistoryStore.Item item = new HistoryStore(Paths.history(a)).find(s.resultId);
                if (item != null) {
                    shownResult = s.resultId;
                    result.setVisibility(View.VISIBLE);
                    video.setVideoPath(item.video().getPath());
                }
            }
        } else {
            statusText.setText((JobStatus.CANCELLED.equals(s.state) ? "" : "Gagal: ") + s.message);
        }
    }

    private boolean engineAlive() {
        ActivityManager manager = a.getSystemService(ActivityManager.class);
        String name = a.getPackageName() + ":engine";
        for (ActivityManager.RunningAppProcessInfo info : manager.getRunningAppProcesses()) {
            if (name.equals(info.processName)) return true;
        }
        return false;
    }

    private String exitReason(long since) {
        ActivityManager manager = a.getSystemService(ActivityManager.class);
        for (ApplicationExitInfo e : manager.getHistoricalProcessExitReasons(a.getPackageName(), 0, 8)) {
            if (e.getTimestamp() < since || !e.getProcessName().endsWith(":engine")) continue;
            if (e.getReason() == ApplicationExitInfo.REASON_LOW_MEMORY
                    || (e.getReason() == ApplicationExitInfo.REASON_SIGNALED && e.getStatus() == 9)) {
                return "Android mematikan mesin, kemungkinan karena RAM habis. Pakai preset Tes cepat.";
            }
            return "Mesin berhenti (kode " + e.getReason() + "/" + e.getStatus() + " " + e.getDescription()
                    + "). Salin log mesin untuk diperiksa.";
        }
        return "Mesin berhenti mendadak. Salin log mesin untuk diperiksa.";
    }

    private void save() {
        HistoryStore.Item item = new HistoryStore(Paths.history(a)).find(shownResult);
        if (item == null) return;
        try {
            a.toast(Exporter.save(a, item.video(), "video-" + item.id() + ".mp4", a.prefs.exportTree()));
        } catch (IOException | RuntimeException e) {
            a.toast("Gagal menyimpan: " + e.getMessage());
        }
    }

    private void copyLog() {
        File log = Paths.engineLog(a);
        String text = JobStatus.read(a).message + "\n";
        if (log.isFile()) {
            try (FileInputStream in = new FileInputStream(log); RandomAccessFile file = new RandomAccessFile(log, "r")) {
                int length = (int) Math.min(file.length(), 16_000);
                byte[] tail = new byte[length];
                file.seek(file.length() - length);
                file.readFully(tail);
                text += new String(tail, StandardCharsets.UTF_8);
            } catch (IOException e) {
                text += e.getMessage();
            }
        }
        ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("log mesin", text));
        a.toast("Log disalin.");
    }
}
