package id.localvideo.studio;

import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import id.localvideo.studio.core.ModelCatalog;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;

final class ModelsPage extends MainActivity.Page {
    private static final int IMPORT = 20;

    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout page;
    private String drawn = "";
    private String importing = "";

    ModelsPage(MainActivity activity) {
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
        drawn = "";
        tick();
    }

    /** Gambar ulang hanya bila ada yang berubah. */
    @Override
    void tick() {
        StringBuilder state = new StringBuilder(importing);
        for (ModelCatalog.Spec s : a.store.all()) {
            state.append(s.id).append(a.store.installed(s)).append(DownloadService.describe(s.id))
                    .append(DownloadService.error(s.id)).append(a.prefs.selected(s.role.name()));
        }
        if (!state.toString().equals(drawn)) {
            drawn = state.toString();
            draw();
        }
    }

    private void redraw() {
        drawn = "";
        tick();
    }

    private void draw() {
        page.removeAllViews();
        LinearLayout top = Ui.card(a, page);
        top.addView(Ui.text(a, "Paket wajib sekitar 2,7 GB. Internet hanya dipakai untuk mengunduh.", 14, Ui.TEXT));
        top.addView(Ui.button(a, "Unduh paket wajib", true, this::downloadRecommended));
        top.addView(Ui.button(a, "Impor file model dari HP", false, this::pickFile));
        top.addView(Ui.button(a, "Tambah model dari URL", false, this::askUrl));
        if (!importing.isEmpty()) top.addView(Ui.text(a, importing, 13, Ui.ACCENT));

        List<ModelCatalog.Spec> list = a.store.all();
        for (ModelCatalog.Spec s : list) {
            LinearLayout card = Ui.card(a, page);
            boolean installed = a.store.installed(s);
            ModelCatalog.Spec active = a.store.active(s.role);
            boolean used = active != null && active.id.equals(s.id);
            card.addView(Ui.text(a, s.title + (used ? "  ✓ dipakai" : ""), 16, Ui.TEXT));
            long bytes = s.size > 0 ? s.size : a.store.file(s).length();
            card.addView(Ui.text(a, String.format(Locale.ROOT, "%s · %.0f MB · %s", s.role.label, bytes / 1e6,
                    installed ? "terpasang" : "belum terpasang"), 13, Ui.MUTED));
            card.addView(Ui.text(a, s.note + " Lisensi: " + s.license + ".", 13, Ui.MUTED));
            String busy = DownloadService.describe(s.id);
            String error = DownloadService.error(s.id);
            if (busy != null) card.addView(Ui.text(a, busy, 14, Ui.ACCENT));
            else if (error != null) card.addView(Ui.text(a, error, 13, 0xFFFF8080));

            LinearLayout buttons = Ui.row(a);
            if (busy != null) {
                buttons.addView(Ui.button(a, "Jeda", false, () -> {
                    DownloadService.cancel(s.id);
                    redraw();
                }));
            } else if (!installed && !s.url.isEmpty()) {
                buttons.addView(Ui.button(a, "Unduh", true, () -> allowDownload(() -> DownloadService.enqueue(a, s.id))));
            }
            if (installed && !used) {
                buttons.addView(Ui.button(a, "Pakai", true, () -> {
                    a.prefs.select(s.role.name(), s.id);
                    redraw();
                }));
            }
            boolean partial = new File(a.store.file(s).getPath() + ".part").exists();
            if (busy == null && (installed || partial || ModelStore.isCustom(s))) {
                buttons.addView(Ui.button(a, "Hapus", false, () -> a.confirm("Hapus " + s.title + "?", () -> {
                    try {
                        a.store.delete(s);
                    } catch (IOException e) {
                        a.toast(e.getMessage());
                    }
                    redraw();
                })));
            }
            card.addView(buttons);
        }
    }

    private void allowDownload(Runnable go) {
        if (a.prefs.flag("offline", false)) {
            a.toast("Mode offline aktif. Matikan di tab Atur untuk mengunduh.");
        } else if (a.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()) {
            a.confirm("Anda memakai data seluler / jaringan berkuota. Ukuran unduhan bisa beberapa GB.", go);
        } else {
            go.run();
        }
    }

    private void downloadRecommended() {
        allowDownload(() -> {
            for (String id : ModelCatalog.recommendedIds()) {
                ModelCatalog.Spec s = ModelCatalog.find(a.store.all(), id);
                if (s != null && !a.store.installed(s)) DownloadService.enqueue(a, id);
            }
        });
    }

    private void pickFile() {
        a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORT);
    }

    private static String[] roleLabels() {
        ModelCatalog.Role[] roles = ModelCatalog.Role.values();
        String[] labels = new String[roles.length];
        for (int i = 0; i < roles.length; i++) labels[i] = roles[i].label;
        return labels;
    }

    @Override
    void onResult(int request, Intent data) {
        if (request != IMPORT) return;
        Uri uri = data.getData();
        String name = "";
        try (Cursor c = a.getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        }
        String clean = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!clean.endsWith(".safetensors") && !clean.endsWith(".gguf")) {
            a.toast("Hanya file .safetensors atau .gguf (khusus keluarga SD 1.5).");
            return;
        }
        new AlertDialog.Builder(a).setTitle("Jenis model")
                .setItems(roleLabels(), (d, which) -> copy(uri, clean, ModelCatalog.Role.values()[which]))
                .show();
    }

    private void copy(Uri uri, String name, ModelCatalog.Role role) {
        String id = "custom-" + System.currentTimeMillis();
        String fileName = id + "-" + name;
        importing = "Menyalin " + name + "…";
        redraw();
        new Thread(() -> {
            File dest = new File(a.store.dir(), fileName);
            File part = new File(dest.getPath() + ".part");
            String message = "Model diimpor.";
            try (InputStream in = a.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new IOException("File tidak bisa dibuka");
                byte[] buffer = new byte[1 << 20];
                int n;
                while ((n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
                if (!part.renameTo(dest)) throw new IOException("Tidak bisa menyimpan file");
                a.store.addCustom(id, role, name, fileName, "", "");
            } catch (IOException | RuntimeException e) {
                part.delete();
                message = "Impor gagal: " + e.getMessage();
            }
            String result = message;
            a.runOnUiThread(() -> {
                importing = "";
                a.toast(result);
                redraw();
            });
        }).start();
    }

    private void askUrl() {
        LinearLayout form = Ui.column(a);
        EditText url = Ui.input(a, "https://…/model.safetensors", 1);
        EditText hash = Ui.input(a, "SHA-256 (opsional)", 1);
        form.addView(url);
        form.addView(hash);
        new AlertDialog.Builder(a).setTitle("Tambah dari URL").setView(form)
                .setPositiveButton("Lanjut", (d, w) -> {
                    String address = url.getText().toString().trim();
                    String path = Uri.parse(address).getLastPathSegment();
                    String name = path == null ? "" : path.replaceAll("[^A-Za-z0-9._-]", "_");
                    if (!address.startsWith("https://") || !(name.endsWith(".safetensors") || name.endsWith(".gguf"))) {
                        a.toast("URL harus https dan berakhiran .safetensors atau .gguf");
                        return;
                    }
                    new AlertDialog.Builder(a).setTitle("Jenis model")
                            .setItems(roleLabels(), (d2, which) -> {
                                String id = "custom-" + System.currentTimeMillis();
                                try {
                                    a.store.addCustom(id, ModelCatalog.Role.values()[which], name, id + "-" + name,
                                            address, hash.getText().toString().trim());
                                } catch (IOException e) {
                                    a.toast(e.getMessage());
                                }
                                redraw();
                            }).show();
                })
                .setNegativeButton("Batal", null)
                .show();
    }
}
