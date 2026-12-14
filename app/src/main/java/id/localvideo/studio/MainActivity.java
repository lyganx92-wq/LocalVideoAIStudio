package id.localvideo.studio;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Satu layar dengan empat tab: Buat, Model, Galeri, Pengaturan. */
public final class MainActivity extends Activity {

    abstract static class Page {
        abstract View view();

        void onShow() {
        }

        void tick() {
        }

        void onResult(int request, Intent data) {
        }
    }

    Prefs prefs;
    ModelStore store;
    CreatePage create;
    private Page[] pages;
    private final Button[] tabs = new Button[4];
    private FrameLayout content;
    private int current;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            pages[current].tick();
            handler.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = new Prefs(this);
        store = new ModelStore(this);
        create = new CreatePage(this);
        pages = new Page[] {create, new ModelsPage(this), new GalleryPage(this), new SettingsPage(this)};

        LinearLayout root = Ui.column(this);
        root.setBackgroundColor(Ui.BG);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout nav = Ui.row(this);
        String[] names = {"Buat", "Model", "Galeri", "Atur"};
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            tabs[i] = Ui.button(this, names[i], false, () -> show(index));
            nav.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1));
        }
        root.addView(nav);
        // Android 15 menggambar sampai tepi layar; beri jarak untuk status bar dan keyboard.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        show(0);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    void show(int index) {
        current = index;
        content.removeAllViews();
        content.addView(pages[index].view());
        for (int i = 0; i < tabs.length; i++) tabs[i].setAlpha(i == index ? 1f : 0.55f);
        pages[index].onShow();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        create.remember();
        super.onPause();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        // Layar bisa dibuat ulang saat pemilih file terbuka, jadi tiap halaman memeriksa kodenya sendiri.
        for (Page page : pages) page.onResult(request, data);
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    void confirm(String message, Runnable yes) {
        new AlertDialog.Builder(this).setMessage(message)
                .setPositiveButton("Lanjut", (d, w) -> yes.run())
                .setNegativeButton("Batal", null)
                .show();
    }
}
