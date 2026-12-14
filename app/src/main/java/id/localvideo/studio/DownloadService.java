package id.localvideo.studio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.StatFs;

import id.localvideo.studio.core.Downloader;
import id.localvideo.studio.core.ModelCatalog;

import java.io.File;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Mengunduh model satu per satu. Berjalan di proses layar, jadi statusnya cukup variabel statis. */
public final class DownloadService extends Service {
    private static final String ACTION_ADD = "add";
    private static final String CHANNEL = "download";

    private static final ArrayDeque<String> QUEUE = new ArrayDeque<>();
    private static final Map<String, String> ERRORS = new ConcurrentHashMap<>();
    private static final AtomicBoolean CANCEL = new AtomicBoolean();
    private static volatile String current;
    private static volatile String phase = "";
    private static volatile long done;
    private static volatile long total;

    private Thread worker;

    static void enqueue(Context c, String id) {
        ERRORS.remove(id);
        Intent i = new Intent(c, DownloadService.class).setAction(ACTION_ADD).putExtra("id", id);
        c.startForegroundService(i);
    }

    static void cancel(String id) {
        synchronized (QUEUE) {
            QUEUE.remove(id);
            if (id.equals(current)) CANCEL.set(true);
        }
    }

    static boolean busy() {
        synchronized (QUEUE) {
            return current != null || !QUEUE.isEmpty();
        }
    }

    /** Teks status untuk satu model, atau null bila tidak ada kegiatan. */
    static String describe(String id) {
        synchronized (QUEUE) {
            if (id.equals(current)) {
                if (total > 0) {
                    return String.format(Locale.ROOT, "%s %.0f%% (%.0f MB)", phase, 100.0 * done / total, done / 1e6);
                }
                return String.format(Locale.ROOT, "%s %.0f MB", phase, done / 1e6);
            }
            if (QUEUE.contains(id)) return "menunggu giliran";
        }
        return null;
    }

    static String error(String id) {
        return ERRORS.get(id);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, "Unduhan model", NotificationManager.IMPORTANCE_LOW));
    }

    private Notification notification(String text) {
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Mengunduh model AI")
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(2, notification("Menyiapkan…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        synchronized (QUEUE) {
            if (intent != null && ACTION_ADD.equals(intent.getAction())) {
                String id = intent.getStringExtra("id");
                if (id != null && !id.equals(current) && !QUEUE.contains(id)) QUEUE.add(id);
            }
            if (worker == null) {
                worker = new Thread(this::run, "download");
                worker.start();
            }
        }
        return START_NOT_STICKY;
    }

    private void run() {
        PowerManager.WakeLock lock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "studio:download");
        lock.acquire(6 * 60 * 60 * 1000L);
        try {
            while (true) {
                String id;
                synchronized (QUEUE) {
                    id = QUEUE.poll();
                    current = id;
                    CANCEL.set(false);
                    if (id == null) {
                        worker = null;
                        break;
                    }
                }
                download(id);
            }
        } finally {
            if (lock.isHeld()) lock.release();
        }
        synchronized (QUEUE) {
            if (worker == null) {
                stopForeground(STOP_FOREGROUND_REMOVE);
                stopSelf();
            }
        }
    }

    private void download(String id) {
        ModelStore store = new ModelStore(this);
        ModelCatalog.Spec spec = ModelCatalog.find(store.all(), id);
        if (spec == null) return;
        done = 0;
        total = spec.size;
        phase = "mengunduh";
        try {
            File dest = store.file(spec);
            long have = new File(dest.getPath() + ".part").length();
            long needed = Math.max(0, spec.size - have) + 200_000_000L;
            if (new StatFs(store.dir().getPath()).getAvailableBytes() < needed) {
                throw new IOException(String.format(Locale.ROOT, "Ruang penyimpanan kurang: perlu %.1f GB kosong.",
                        needed / 1e9));
            }
            NotificationManager manager = getSystemService(NotificationManager.class);
            long[] lastNotify = {0};
            Downloader.download(spec.url, dest, spec.size, spec.sha256, (p, d, t) -> {
                phase = p;
                done = d;
                total = t;
                long now = System.currentTimeMillis();
                if (now - lastNotify[0] > 1500) {
                    lastNotify[0] = now;
                    manager.notify(2, notification(spec.title + ": " + describe(id)));
                }
            }, CANCEL);
        } catch (Downloader.Cancelled e) {
            ERRORS.put(id, "Dijeda. Tekan unduh untuk melanjutkan.");
        } catch (IOException | RuntimeException e) {
            ERRORS.put(id, "Gagal: " + e.getMessage());
        }
    }
}
