package id.localvideo.studio;

import android.app.Dialog;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.VideoView;

import id.localvideo.studio.core.GenParams;
import id.localvideo.studio.core.HistoryStore;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Riwayat generasi. */
final class GalleryPage extends MainActivity.Page {
    private final MainActivity a;
    private final ScrollView scroll;
    private final LinearLayout page;

    GalleryPage(MainActivity activity) {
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
        HistoryStore history = new HistoryStore(Paths.history(a));
        List<HistoryStore.Item> items = history.list();
        if (items.isEmpty()) page.addView(Ui.text(a, "Belum ada video.", 15, Ui.MUTED));
        for (HistoryStore.Item item : items) {
            GenParams p = GenParams.fromProperties(item.meta);
            LinearLayout card = Ui.card(a, page);
            ImageView thumbnail = new ImageView(a);
            thumbnail.setImageBitmap(BitmapFactory.decodeFile(item.thumbnail().getPath()));
            card.addView(thumbnail, new LinearLayout.LayoutParams(-1, Ui.dp(a, 180)));
            long created = number(item, "createdAt");
            long seconds = number(item, "elapsedMs") / 1000;
            card.addView(Ui.text(a, new SimpleDateFormat("d MMM yyyy HH:mm", new Locale("id")).format(new Date(created)),
                    13, Ui.MUTED));
            card.addView(Ui.text(a, String.format(Locale.ROOT,
                    "%d×%d · %d frame · %.1f dtk · proses %d mnt %d dtk · RAM puncak %d MB · seed %d",
                    p.width, p.height, p.frames, p.durationSeconds(), seconds / 60, seconds % 60,
                    number(item, "peakRssMb"), p.seed), 13, Ui.MUTED));
            card.addView(Ui.text(a, p.prompt, 14, Ui.TEXT));

            LinearLayout first = Ui.row(a);
            first.addView(Ui.button(a, "Putar", true, () -> play(item)));
            first.addView(Ui.button(a, "Simpan", false, () -> {
                try {
                    a.toast(Exporter.save(a, item.video(), "video-" + item.id() + ".mp4", a.prefs.exportTree()));
                } catch (IOException | RuntimeException e) {
                    a.toast("Gagal menyimpan: " + e.getMessage());
                }
            }));
            card.addView(first);
            LinearLayout second = Ui.row(a);
            second.addView(Ui.button(a, "Pakai pengaturan", false, () -> {
                a.create.apply(p);
                a.show(0);
            }));
            second.addView(Ui.button(a, "Hapus", false, () -> a.confirm("Hapus video ini?", () -> {
                history.delete(item);
                onShow();
            })));
            card.addView(second);
        }
    }

    private void play(HistoryStore.Item item) {
        Dialog dialog = new Dialog(a);
        VideoView video = new VideoView(a);
        video.setVideoPath(item.video().getPath());
        video.setOnPreparedListener(mp -> {
            mp.setLooping(true);
            video.start();
        });
        dialog.setContentView(video);
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, Ui.dp(a, 360));
    }

    private static long number(HistoryStore.Item item, String key) {
        try {
            return Long.parseLong(item.meta.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
