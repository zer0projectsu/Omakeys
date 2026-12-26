package nl.omarchy.keyboard;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    private LinearLayout list;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Themes.Theme t = current();
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(t.bg);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        scroll.addView(root);

        root.addView(text("OMAKEYS", t.accent, 20));
        root.addView(text(getString(R.string.subtitle), t.text, 14));

        root.addView(text(getString(R.string.activate_title), t.green, 15));
        root.addView(text(getString(R.string.activate_body), t.text, 14));

        Button settings = button(getString(R.string.open_keyboard_settings), t);
        settings.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        root.addView(settings);

        Button picker = button(getString(R.string.choose_default_keyboard), t);
        picker.setOnClickListener(v -> {
            InputMethodManager imm = getSystemService(InputMethodManager.class);
            if (imm != null) imm.showInputMethodPicker();
        });
        root.addView(picker);

        root.addView(text(getString(R.string.settings_title), t.green, 15));
        root.addView(text(getString(R.string.settings_intro), t.text, 13));
        root.addView(toggleRow(getString(R.string.pref_suggestions), OmarchyImeService.PREF_SUGGESTIONS, t));
        root.addView(toggleRow(getString(R.string.pref_autocorrect), OmarchyImeService.PREF_AUTOCORRECT, t));
        root.addView(toggleRow(getString(R.string.pref_autocap), OmarchyImeService.PREF_AUTOCAP, t));
        root.addView(scaleRow(t));
        root.addView(cornersRow(t));
        root.addView(toggleRow(getString(R.string.pref_hide_on_enter), OmarchyImeService.PREF_HIDE_ON_ENTER, t));
        root.addView(toggleRow(getString(R.string.pref_haptics), OmarchyImeService.PREF_HAPTICS, t));
        root.addView(toggleRow(getString(R.string.pref_learn), OmarchyImeService.PREF_LEARN, t));
        root.addView(languageRow(t));
        Button clear = button(getString(R.string.clear_learned), t);
        clear.setOnClickListener(v -> {
            Words.clearLearned(getSharedPreferences(
                    OmarchyImeService.PREFS, MODE_PRIVATE));
            recreate();
        });
        root.addView(clear);
        root.addView(text(getString(R.string.accents_hint), t.text, 13));

        String crash = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE)
                .getString(OmarchyImeService.PREF_LAST_CRASH, null);
        if (crash != null) {
            root.addView(text(getString(R.string.last_crash_title), t.red, 15));
            root.addView(text(crash, t.text, 11));
            Button copy = button(getString(R.string.copy_crash), t);
            copy.setOnClickListener(v -> {
                android.content.ClipboardManager cm =
                        getSystemService(android.content.ClipboardManager.class);
                if (cm != null) cm.setPrimaryClip(
                        android.content.ClipData.newPlainText(getString(R.string.crash_clip_label), crash));
            });
            root.addView(copy);
            Button clearCrash = button(getString(R.string.clear_crash), t);
            clearCrash.setOnClickListener(v -> {
                getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE)
                        .edit().remove(OmarchyImeService.PREF_LAST_CRASH).apply();
                recreate();
            });
            root.addView(clearCrash);
        }

        root.addView(text(getString(R.string.test_field_title), t.green, 15));
        EditText test = new EditText(this);
        test.setHint(R.string.test_field_hint);
        test.setTypeface(Typeface.MONOSPACE);
        test.setTextColor(t.text);
        test.setHintTextColor(t.border);
        test.setBackgroundColor(t.key);
        root.addView(test);

        root.addView(text(getString(R.string.theme_title), t.green, 15));
        root.addView(text(getString(R.string.theme_intro), t.text, 13));

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        buildList();

        setContentView(scroll);
    }


    private LinearLayout toggleRow(String label, String pref, Themes.Theme t) {
        SharedPreferences p = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE);
        boolean on = p.getBoolean(pref, true);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(t.key);
        int pad = dp(10);
        row.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(2));
        row.setLayoutParams(lp);
        TextView name = text(label, t.text, 14);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(name);
        row.addView(text(getString(on ? R.string.on : R.string.off), on ? t.green : t.red, 14));
        row.setOnClickListener(v -> {
            p.edit().putBoolean(pref, !on).apply();
            recreate();
        });
        return row;
    }

    /** Schuifregelaar toetsenbordgrootte 80-130% in stappen van 5%. */
    private LinearLayout scaleRow(Themes.Theme t) {
        SharedPreferences p = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE);
        int percent = OmarchyImeService.clampScale(
                p.getInt(OmarchyImeService.PREF_SCALE, 100));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(t.key);
        int pad = dp(10);
        box.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(2));
        box.setLayoutParams(lp);
        final TextView label = text(getString(R.string.keyboard_size, percent), t.text, 14);
        box.addView(label);
        SeekBar bar = new SeekBar(this);
        bar.setMax(10); // 80,85,...,130
        bar.setProgress((percent - 80) / 5);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(t.accent));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(t.accent));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress,
                    boolean fromUser) {
                int value = 80 + progress * 5;
                label.setText(getString(R.string.keyboard_size, value));
                if (fromUser) {
                    p.edit().putInt(OmarchyImeService.PREF_SCALE, value).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });
        box.addView(bar);
        return box;
    }

    /** Hoekstijl: Scherp (edge) / Zacht (soft) / Rond (round),
     *  met preview-rij voorbeeldtoetsen in het gekozen thema. */
    private LinearLayout cornersRow(Themes.Theme t) {
        SharedPreferences p = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE);
        int corners = OmarchyImeService.clampCorners(
                p.getInt(OmarchyImeService.PREF_CORNERS, OmarchyImeService.CORNER_EDGE));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(t.key);
        int pad = dp(10);
        box.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(2));
        box.setLayoutParams(lp);
        box.addView(text(getString(R.string.corners_label), t.text, 14));

        String[] labels = {getString(R.string.corner_sharp), getString(R.string.corner_soft), getString(R.string.corner_round)};
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int value = i;
            TextView b = text(labels[i], i == corners ? t.bg : t.text, 14);
            b.setGravity(Gravity.CENTER);
            GradientDrawable d = new GradientDrawable();
            d.setColor(i == corners ? t.accent : t.bg);
            d.setStroke(Math.max(1, dp(1) / 2), t.border);
            d.setCornerRadius(dp(OmarchyImeService.cornerRadiusDp(corners)));
            b.setBackground(d);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            bp.setMargins(dp(1), dp(4), dp(1), dp(4));
            b.setLayoutParams(bp);
            b.setPadding(0, dp(8), 0, dp(8));
            b.setOnClickListener(v -> {
                p.edit().putInt(OmarchyImeService.PREF_CORNERS, value).apply();
                recreate();
            });
            seg.addView(b);
        }
        box.addView(seg);

        // Preview: voorbeeldtoetsen in gekozen thema + hoekstijl.
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setBackgroundColor(t.bg);
        preview.setPadding(dp(4), dp(4), dp(4), dp(4));
        String[] sample = {"q", "w", "e", getString(R.string.space_key), "\u23ce"};
        float[] weights = {1f, 1f, 1f, 2.4f, 1.2f};
        for (int i = 0; i < sample.length; i++) {
            TextView k = text(sample[i], i == sample.length - 1 ? t.green : t.text, 15);
            k.setGravity(Gravity.CENTER);
            GradientDrawable d = new GradientDrawable();
            d.setColor(t.key);
            d.setStroke(Math.max(1, dp(1) / 2), t.border);
            d.setCornerRadius(dp(OmarchyImeService.cornerRadiusDp(corners)));
            k.setBackground(d);
            LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(0,
                    dp(42), weights[i]);
            kp.setMargins(dp(1), dp(2), dp(1), dp(2));
            k.setLayoutParams(kp);
            preview.addView(k);
        }
        box.addView(preview);
        return box;
    }

    private LinearLayout languageRow(Themes.Theme t) {
        SharedPreferences p = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE);
        String lang = p.getString(OmarchyImeService.PREF_LANGUAGE, "auto");
        String label = "nl".equals(lang) ? getString(R.string.language_nl)
                : "en".equals(lang) ? getString(R.string.language_en)
                : getString(R.string.language_auto);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(t.key);
        int pad = dp(10);
        row.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(2));
        row.setLayoutParams(lp);
        TextView name = text(getString(R.string.language_label), t.text, 14);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(name);
        row.addView(text("[" + label + "]", t.accent, 14));
        row.setOnClickListener(v -> {
            String next = "auto".equals(lang) ? "nl"
                    : "nl".equals(lang) ? "en" : "auto";
            p.edit().putString(OmarchyImeService.PREF_LANGUAGE, next).apply();
            recreate();
        });
        return row;
    }

    private Themes.Theme current() {
        SharedPreferences p = getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE);
        return Themes.byId(p.getString(OmarchyImeService.PREF_THEME, "tokyo-night"));
    }

    private void buildList() {
        list.removeAllViews();
        String selected = current().id;
        for (Themes.Theme th : Themes.ALL) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(th.bg);
            int pad = dp(10);
            row.setPadding(pad, pad, pad, pad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(2), 0, dp(2));
            row.setLayoutParams(lp);

            TextView mark = text(th.id.equals(selected) ? "● " : "○ ", th.accent, 15);
            row.addView(mark);
            TextView name = text(th.title, th.text, 15);
            name.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(name);
            for (int c : new int[]{th.accent, th.green, th.red, th.key}) {
                TextView sw = new TextView(this);
                sw.setBackgroundColor(c);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(dp(18), dp(18));
                sp.setMargins(dp(2), 0, dp(2), 0);
                sw.setLayoutParams(sp);
                row.addView(sw);
            }
            row.setOnClickListener(v -> {
                getSharedPreferences(OmarchyImeService.PREFS, MODE_PRIVATE).edit()
                        .putString(OmarchyImeService.PREF_THEME, th.id).apply();
                recreate();
            });
            list.addView(row);
        }
    }

    private TextView text(String s, int color, int sp) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(color);
        v.setTextSize(sp);
        v.setTypeface(Typeface.MONOSPACE);
        v.setPadding(0, dp(4), 0, dp(4));
        return v;
    }

    private Button button(String s, Themes.Theme t) {
        Button b = new Button(this);
        b.setText(s);
        b.setTypeface(Typeface.MONOSPACE);
        b.setTextColor(t.bg);
        b.setBackgroundColor(t.accent);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
