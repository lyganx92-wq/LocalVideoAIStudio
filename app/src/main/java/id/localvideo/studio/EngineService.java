package id.localvideo.studio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.Process;

import id.localvideo.studio.core.CameraMotion;
import id.localvideo.studio.core.GenParams;
import id.localvideo.studio.core.HistoryStore;
import id.localvideo.studio.core.Props;
import id.localvideo.studio.core.ScriptBuilder;
import id.localvideo.studio.core.Yuv;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.util.Properties;

/**
 * Mesin AI berjalan di proses terpisah (":engine"). Bila Android mematikannya karena RAM habis,
 * layar aplikasi tetap hidup dan bisa menjelaskan apa yang terjadi. Proses dibuang setelah
 * setiap video agar seluruh memori kembali ke sistem.
 */
public final class EngineService extends Service {
    private static final String ACTION_START = "start";
    private static final String ACTION_CANCEL = "cancel";
    private static final String CHANNEL = "engine";

    private final JobStatus status = new JobStatus();
    private volatile boolean running;
    private volatile boolean finished;
    private File partialEntry;

    static void start(Context c) {
        c.startForegroundService(new Intent(c, EngineService.class).setAction(ACTION_START));
    }

    static void cancel(Context c) {
        c.startService(new Intent(c, EngineService.class).setAction(ACTION_CANCEL));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? "" : intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            stopNow("Dibatalkan oleh pengguna.");
        } else if (ACTION_START.equals(action)) {
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(CHANNEL, "Pembuatan video", NotificationManager.IMPORTANCE_LOW));
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(1, notification("Menyiapkan…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(1, notification("Menyiapkan…"));
            }
            if (!running) {
                running = true;
                new Thread(this::run, "engine").start();
            }
        } else {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Membuat video AI")
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    /** Membatalkan seketika dengan membuang proses mesin beserta seluruh memorinya. */
    private synchronized void stopNow(String reason) {
        if (running && !finished) {
            finished = true;
            status.state = JobStatus.CANCELLED;
            status.message = reason;
            status.write(this);
            if (partialEntry != null) HistoryStore.deleteRecursively(partialEntry);
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        Process.killProcess(Process.myPid());
    }

    private void run() {
        PowerManager power = getSystemService(PowerManager.class);
        PowerManager.WakeLock lock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "studio:engine");
        lock.acquire(12 * 60 * 60 * 1000L);
        JobStatus initial = JobStatus.read(this);
        status.startedAt = initial.startedAt > 0 ? initial.startedAt : System.currentTimeMillis();
        status.state = JobStatus.RUNNING;
        status.stage = "Menyiapkan";
        status.write(this);
        try {
            Properties request = Props.load(Paths.request(this));
            startHeartbeat(power, Boolean.parseBoolean(request.getProperty("stopWhenHot", "true")));
            generate(request);
        } catch (Throwable e) {
            synchronized (this) {
                if (!finished) {
                    finished = true;
                    if (partialEntry != null) HistoryStore.deleteRecursively(partialEntry);
                    status.state = JobStatus.ERROR;
                    status.message = e instanceof OutOfMemoryError
                            ? "Memori habis. Turunkan resolusi atau jumlah frame."
                            : String.valueOf(e.getMessage());
                    status.write(this);
                }
            }
        } finally {
            if (lock.isHeld()) lock.release();
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        try {
            Thread.sleep(500);
        } catch (InterruptedException ignored) {
            // lanjut keluar
        }
        Process.killProcess(Process.myPid());
    }

    private void startHeartbeat(PowerManager power, boolean stopWhenHot) {
        Thread t = new Thread(() -> {
            while (!finished) {
                synchronized (this) {
                    if (finished) return;
                    status.thermal = power.getCurrentThermalStatus();
                    status.write(this);
                }
                if (stopWhenHot && status.thermal >= PowerManager.THERMAL_STATUS_SEVERE) {
                    stopNow("Dihentikan karena HP terlalu panas. Dinginkan dulu, lalu coba lagi.");
                }
                try {
                    Thread.sleep(2000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "heartbeat");
        t.setDaemon(true);
        t.start();
    }

    private void stage(String name, long completed, long total) {
        synchronized (this) {
            if (finished) return;
            status.stage = name;
            status.completed = completed;
            status.total = total;
            status.write(this);
        }
    }

    private void generate(Properties request) throws IOException {
        if (!cpuSupported()) {
            throw new IOException("CPU HP ini tidak mendukung instruksi dotprod/fp16 yang dibutuhkan mesin.");
        }
        Properties params = new Properties();
        for (String key : request.stringPropertyNames()) {
            if (key.startsWith("gen.")) params.setProperty(key.substring(4), request.getProperty(key));
        }
        GenParams p = GenParams.fromProperties(params);
        String invalid = p.validate();
        if (invalid != null) throw new IOException(invalid);

        ScriptBuilder.Models models = new ScriptBuilder.Models(
                required(request, "base"), required(request, "motion"),
                p.useLcmLora ? required(request, "lcm") : null,
                p.tinyVae ? required(request, "tae") : null);

        stage("Menyiapkan gambar", 0, 0);
        byte[][] inputs = inputImages(p);

        NativeEngine.load();
        String script = ScriptBuilder.build(p, models);
        String[] options = {"n_threads", Integer.toString(p.threads), "enable_mmap", "on", "embed_metadata", "off"};
        long began = System.currentTimeMillis();
        stage("Memuat model", 0, 0);
        NotificationManager manager = getSystemService(NotificationManager.class);
        byte[][] frames = NativeEngine.generate(
                NativeEngine.utf8(script), ScriptBuilder.inputNames(p), inputs, p.width, p.height,
                NativeEngine.utf8(p.prompt), NativeEngine.utf8(p.negativePrompt), ScriptBuilder.outputNames(p),
                options, Paths.engineLog(this).getPath(),
                (name, completed, total) -> {
                    if ("sampling".equals(name)) {
                        stage("Membuat gerakan", completed, total);
                        manager.notify(1, notification("Langkah " + completed + " dari " + total));
                    } else if (!"Membuat gerakan".equals(status.stage) || completed == 0) {
                        stage(label(name), completed, total);
                    }
                });
        long elapsed = System.currentTimeMillis() - began;

        stage("Menyimpan video", 0, 0);
        HistoryStore history = new HistoryStore(Paths.history(this));
        File entry = history.newEntry(System.currentTimeMillis());
        partialEntry = entry;
        File video = new File(entry, "video.mp4");
        VideoEncoder.encode(frames, Yuv.playbackOrder(frames.length, p.boomerang), p.width, p.height, p.fps, video);
        saveThumbnail(frames[0], p.width, p.height, new File(entry, "thumb.jpg"));

        Properties meta = new Properties();
        meta.putAll(params);
        meta.setProperty("createdAt", Long.toString(System.currentTimeMillis()));
        meta.setProperty("elapsedMs", Long.toString(elapsed));
        meta.setProperty("peakRssMb", Long.toString(peakRssMb()));
        meta.setProperty("motionModel", new File(models.motion).getName());
        meta.setProperty("baseModel", new File(models.base).getName());
        history.commit(entry, meta);
        partialEntry = null;

        String note = "";
        if (Boolean.parseBoolean(request.getProperty("autoSave", "false"))) {
            try {
                note = Exporter.save(this, video, "video-" + entry.getName() + ".mp4",
                        request.getProperty("exportTree"));
            } catch (IOException | RuntimeException e) {
                note = "Video jadi, tetapi simpan otomatis gagal: " + e.getMessage();
            }
        }
        synchronized (this) {
            if (finished) return;
            finished = true;
            status.state = JobStatus.DONE;
            status.resultId = entry.getName();
            status.message = note;
            status.write(this);
        }
    }

    private static String label(String stage) {
        if ("loading".equals(stage)) return "Memuat model";
        if (stage.contains("vae") || stage.contains("decod")) return "Merender frame";
        if (stage.contains("encod")) return "Membaca gambar";
        return "Memproses";
    }

    private static String required(Properties request, String key) throws IOException {
        String path = request.getProperty(key);
        if (path == null || !new File(path).isFile()) {
            throw new IOException("Model belum terpasang (" + key + "). Buka tab Model.");
        }
        return path;
    }

    private byte[][] inputImages(GenParams p) throws IOException {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap source = BitmapFactory.decodeFile(Paths.source(this).getPath(), options);
        if (source == null) throw new IOException("Gambar masukan tidak bisa dibaca");
        int sw = source.getWidth();
        int sh = source.getHeight();
        int[] pixels = new int[sw * sh];
        source.getPixels(pixels, 0, sw, 0, 0, sw, sh);
        source.recycle();
        int count = ScriptBuilder.inputImageCount(p);
        byte[][] frames = new byte[count][];
        for (int i = 0; i < count; i++) {
            CameraMotion.Transform t = CameraMotion.transform(count == 1 ? "none" : p.camera, p.cameraAmount,
                    i, p.frames, p.width, p.height);
            frames[i] = CameraMotion.render(pixels, sw, sh, p.width, p.height, t);
        }
        return frames;
    }

    private static void saveThumbnail(byte[] rgb, int width, int height, File out) throws IOException {
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xFF000000 | ((rgb[i * 3] & 0xFF) << 16) | ((rgb[i * 3 + 1] & 0xFF) << 8)
                    | (rgb[i * 3 + 2] & 0xFF);
        }
        Bitmap bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        try (FileOutputStream stream = new FileOutputStream(out)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream);
        }
        bitmap.recycle();
    }

    static boolean cpuSupported() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/cpuinfo"))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("Features")) {
                    return line.contains("asimddp") && line.contains("asimdhp");
                }
            }
        } catch (IOException ignored) {
            // tidak bisa membaca: biarkan mesin mencoba
        }
        return true;
    }

    private static long peakRssMb() {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/status"))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (line.startsWith("VmHWM:")) {
                    return Long.parseLong(line.replaceAll("[^0-9]", "")) / 1024;
                }
            }
        } catch (IOException | NumberFormatException ignored) {
            // informasi tambahan saja
        }
        return 0;
    }
}
