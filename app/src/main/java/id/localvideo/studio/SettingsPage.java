package id.localvideo.studio;

import android.app.ActivityManager;
import android.content.Intent;
import android.net.Uri;
import android.os.StatFs;
import android.view.View;
import android.widget.AdapterView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import id.localvideo.studio.core.GenParams;
import id.localvideo.studio.core.HistoryStore;

import java.io.File;
import java.util.Locale;

final class SettingsPage extends MainActivity.Page {
    private static final int FOLDER = 30;

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout page;

    SettingsPage(MainActivity activity) {
        a = activity;
        page = Ui.column(a);
        page.setPadding(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12));
        scroll = new ScrollView(a);
        scroll.addView(page);
    }

    @Override
    View view() {
        return scroll;
    }

    @Override
    void onShow() {
        page.removeAllViews();
        GenParams p = a.prefs.params();

        LinearLayout performance = Ui.card(a, page);
        Ui.Slider threads = new Ui.Slider(a, performance, "Thread CPU (coba 4, 6, 8)", 1, 8, 1, p.threads);
        threads.onChange = () -> {
            GenParams g = a.prefs.params();
            g.threads = threads.getInt();
            a.prefs.saveParams(g);
        };
        Switch low = Ui.toggle(a, performance, "Hemat RAM (model dibaca dari penyimpanan)", p.lowMemory);
        low.setOnCheckedChangeListener((v, on) -> {
            GenParams g = a.prefs.params();
            g.lowMemory = on;
            a.prefs.saveParams(g);
        });
        flag(performance, "Hentikan bila HP terlalu panas", "stopWhenHot", true);
        flag(performance, "Mode offline (blokir unduhan)", "offline", false);

        LinearLayout storage = Ui.card(a, page);
        flag(storage, "Simpan otomatis ke galeri HP", "autoSave", false);
        String tree = a.prefs.exportTree();
        storage.addView(Ui.text(a, "Folder ekspor: "
                + (tree == null ? "Movies/LocalVideoAI" : Uri.parse(tree).getLastPathSegment()), 13, Ui.MUTED));
        storage.addView(Ui.button(a, "Pilih folder lain", false, () -> a.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), FOLDER)));
        storage.addView(Ui.button(a, "Pakai folder bawaan", false, () -> {
            a.prefs.setExportTree(null);
            onShow();
        }));
        File[] volumes = a.getExternalFilesDirs(null);
        if (volumes.length > 1) {
            String[] labels = new String[volumes.length];
            for (int i = 0; i < volumes.length; i++) labels[i] = i == 0 ? "Penyimpanan internal" : "Kartu SD " + i;
            Spinner where = Ui.spinner(a, storage, "Lokasi model (file lama tidak ikut dipindah)", labels,
                    a.prefs.modelVolume());
            where.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                @Override
                public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                    a.prefs.setModelVolume(position);
                }

                @Override
                public void onNothingSelected(AdapterView<?> parent) {
                }
            });
        }

        LinearLayout usage = Ui.card(a, page);
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        a.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        StatFs fs = new StatFs(a.store.dir().getPath());
        TextView text = Ui.text(a, String.format(Locale.ROOT,
                "RAM tersedia %.1f dari %.1f GB\nRuang kosong %.1f GB\nModel %.1f GB · Video %.0f MB · File sementara %.0f MB\n"
                        + "CPU mendukung mesin: %s",
                memory.availMem / 1e9, memory.totalMem / 1e9, fs.getAvailableBytes() / 1e9,
                HistoryStore.sizeOf(a.store.dir()) / 1e9, HistoryStore.sizeOf(Paths.history(a)) / 1e6,
                HistoryStore.sizeOf(Paths.job(a)) / 1e6, EngineService.cpuSupported() ? "ya" : "TIDAK"), 14, Ui.TEXT);
        usage.addView(text);
        usage.addView(Ui.button(a, "Bersihkan cache dan file sementara", false, this::clean));

        LinearLayout license = Ui.card(a, page);
        license.addView(Ui.text(a, "Lisensi: mesin stable-diffusion.cpp (MIT). Stable Diffusion 1.5 memakai "
                + "CreativeML OpenRAIL-M: ada larangan penggunaan, antara lain untuk merugikan atau menipu orang dan "
                + "konten yang mengeksploitasi anak. Anda bertanggung jawab atas foto dan video yang dibuat.",
                13, Ui.MUTED));
    }

    private void flag(LinearLayout parent, String label, String name, boolean fallback) {
        Switch s = Ui.toggle(a, parent, label, a.prefs.flag(name, fallback));
        s.setOnCheckedChangeListener((v, on) -> a.prefs.setFlag(name, on));
    }

    private void clean() {
        if (JobStatus.RUNNING.equals(JobStatus.read(a).state) || DownloadService.busy()) {
            a.toast("Tunggu proses atau unduhan selesai.");
            return;
        }
        a.confirm("Hapus gambar kerja, log, unduhan parsial, dan cache? Model dan video tetap ada.", () -> {
            for (File f : new File[] {Paths.picked(a), Paths.source(a), Paths.engineLog(a), Paths.request(a),
                    Paths.status(a)}) {
                f.delete();
            }
            File[] parts = a.store.dir().listFiles((dir, name) -> name.endsWith(".part"));
            if (parts != null) {
                for (File f : parts) f.delete();
            }
            File[] cache = a.getCacheDir().listFiles();
            if (cache != null) {
                for (File f : cache) HistoryStore.deleteRecursively(f);
            }
            new HistoryStore(Paths.history(a)).removeIncomplete();
            onShow();
        });
    }

    @Override
    void onResult(int request, Intent data) {
        if (request != FOLDER) return;
        Uri uri = data.getData();
        a.getContentResolver().takePersistableUriPermission(uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        a.prefs.setExportTree(uri.toString());
        onShow();
    }
}
