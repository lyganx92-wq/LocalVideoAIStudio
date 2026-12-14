package id.localvideo.studio;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/** Komponen tampilan sederhana tanpa pustaka tambahan. */
final class Ui {
    static final int BG = 0xFF0F1117;
    static final int CARD = 0xFF1A1D27;
    static final int ACCENT = 0xFF7C5CFF;
    static final int TEXT = 0xFFECEEF5;
    static final int MUTED = 0xFF9AA0B4;

    private Ui() {
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        return new LinearLayout(c);
    }

    static LinearLayout card(Context c, LinearLayout parent) {
        LinearLayout l = column(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(CARD);
        bg.setCornerRadius(dp(c, 16));
        l.setBackground(bg);
        l.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(c, 12);
        parent.addView(l, lp);
        return l;
    }

    static TextView text(Context c, String value, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(c, 3), 0, dp(c, 3));
        return t;
    }

    static Button button(Context c, String label, boolean primary, Runnable action) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(TEXT);
        b.setBackgroundTintList(ColorStateList.valueOf(primary ? ACCENT : 0xFF2C3040));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    static EditText input(Context c, String hint, int lines) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setMinLines(lines);
        e.setSingleLine(lines == 1);
        return e;
    }

    static Spinner spinner(Context c, LinearLayout parent, String label, String[] labels, int selected) {
        parent.addView(text(c, label, 13, MUTED));
        Spinner s = new Spinner(c);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(c, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
        s.setSelection(Math.max(0, selected));
        parent.addView(s);
        return s;
    }

    static Switch toggle(Context c, LinearLayout parent, String label, boolean checked) {
        Switch s = new Switch(c);
        s.setText(label);
        s.setTextColor(TEXT);
        s.setChecked(checked);
        s.setPadding(0, dp(c, 8), 0, dp(c, 8));
        parent.addView(s);
        return s;
    }

    /** SeekBar berlabel dengan nilai pecahan. */
    static final class Slider {
        private final float min;
        private final float step;
        private final SeekBar bar;
        private final TextView label;
        private final String name;
        Runnable onChange = () -> { };

        Slider(Context c, LinearLayout parent, String name, float min, float max, float step, float value) {
            this.name = name;
            this.min = min;
            this.step = step;
            label = text(c, "", 13, MUTED);
            bar = new SeekBar(c);
            bar.setMax(Math.round((max - min) / step));
            parent.addView(label);
            parent.addView(bar);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                    show();
                    onChange.run();
                }

                @Override
                public void onStartTrackingTouch(SeekBar s) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar s) {
                }
            });
            set(value);
        }

        float get() {
            return min + bar.getProgress() * step;
        }

        int getInt() {
            return Math.round(get());
        }

        void set(float value) {
            bar.setProgress(Math.round((value - min) / step));
            show();
        }

        private void show() {
            String v = step >= 1 ? Integer.toString(getInt()) : String.format(Locale.ROOT, "%.2f", get());
            label.setText(name + ": " + v);
        }
    }
}
