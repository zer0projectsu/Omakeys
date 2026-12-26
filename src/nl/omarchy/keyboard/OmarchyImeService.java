package nl.omarchy.keyboard;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Echte IME. Logt niets, verstuurt niets, heeft geen internetpermissie.
 *
 *  View-hierarchie wordt een keer gebouwd en labels/kleuren/suggesties
 *  worden in-place bijgewerkt. Herbouwen gebeurt alleen bij thema- of
 *  laagwissel, uitgesteld via post(), nooit tijdens een touch-gesture
 *  of lifecycle-callback. De accent-popup is een overlay die de
 *  aangeraakte toets niet verwijdert.
 *
 *  Functies: suggesties + autocorrect NL/EN (lokale woordenlijsten),
 *  emoji-laag, lang indrukken voor accenten, cijferrij, instelbare
 *  schaal (80-130%), automatische hoofdletters aan het begin van een
 *  zin. Letters committen bij loslaten, zodat lang indrukken voor
 *  accenten robuust blijft (geen terugdraaien van een al gecommitte
 *  letter nodig); andere toetsen committen direct bij indrukken.
 *
 *  v5: swipe-typen volledig verwijderd op verzoek van de gebruiker
 *  (werkte niet betrouwbaar op zijn toestel).
 *  v6: toetsenbord klapt in na enter die verstuurt/bevestigt
 *  (instelbaar, standaard aan); nieuwe regel laat het open.
 *  v7: tandwielknop in suggestiebalk opent instellingen; geen
 *  Log-aanroepen meer; emoji-backspace grapheme-bewust.
 *  v11: hoekstijl instelbaar (scherp/zacht/rond), standaard scherp. */
public class OmarchyImeService extends InputMethodService {
    static final String PREFS = "omarchy_keyboard";
    static final String PREF_THEME = "theme";
    static final String PREF_AUTOCORRECT = "autocorrect";
    static final String PREF_SUGGESTIONS = "suggestions";
    static final String PREF_HAPTICS = "haptics";
    static final String PREF_LEARN = "learn";
    static final String PREF_LANGUAGE = "language"; // auto | nl | en
    static final String PREF_SCALE = "scale_percent"; // 80..130, stap 5
    static final String PREF_AUTOCAP = "autocap";
    static final String PREF_HIDE_ON_ENTER = "hide_on_enter";
    static final String PREF_LAST_CRASH = "last_crash";
    static final String PREF_CORNERS = "corners"; // 0 scherp, 1 zacht, 2 rond
    static final int CORNER_EDGE = 0, CORNER_SOFT = 1, CORNER_ROUND = 2;

    static int clampCorners(int v) {
        return v < CORNER_EDGE ? CORNER_EDGE
                : v > CORNER_ROUND ? CORNER_ROUND : v;
    }

    /** Hoekradius in dp per stand: scherp 0, zacht 6, rond 14. */
    static int cornerRadiusDp(int corners) {
        switch (clampCorners(corners)) {
            case CORNER_SOFT: return 6;
            case CORNER_ROUND: return 14;
            default: return 0;
        }
    }

    private static final int LAYER_LETTERS = 0, LAYER_SYMBOLS = 1, LAYER_EMOJI = 2;

    private int layer = LAYER_LETTERS;
    private boolean shift = false;
    private boolean caps = false;
    private long lastShiftTap = 0;

    // Instellingen (gelezen bij openen; defaults = alles aan, taal auto).
    private boolean optAutocorrect = true, optSuggestions = true,
            optHaptics = true, optLearn = true,
            optAutoCap = true, optHideOnEnter = true;
    private int optLanguage = Words.LANG_AUTO;
    private int optScalePercent = 100;
    private int optCorners = CORNER_EDGE;
    private boolean sensitiveField = false;
    // Automatische hoofdletters: veld staat het toe (geen wachtwoord/
    // e-mail/URL, wel tekst), editor vraagt CAP_SENTENCES/CAP_WORDS of
    // gewoon tekstveld. autoCap = nu actief (zinbegin), suppress = door
    // gebruiker met shift uitgezet voor dit woord.
    private boolean capAllowed = false;
    private boolean capWords = false;
    private boolean autoCap = false;
    private boolean autoCapSuppressed = false;

    private KeyboardRoot root;
    private LinearLayout column;
    private LinearLayout suggestionBar;
    private final TextView[] suggestionViews = new TextView[3];
    private TextView settingsButton;
    private LinearLayout popup;
    private Themes.Theme builtTheme;
    private int builtLayer = -1;
    private boolean builtSuggestions = true;
    private int builtScalePercent = 100;
    private int builtCorners = CORNER_EDGE;
    private final List<Key> keys = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable repeat;
    private boolean rebuildQueued = false;

    private final Words words = new Words();

    // Suggestiebalk-modus.
    private static final int SUG_NONE = 0, SUG_PREFIX = 1, SUG_REVERT = 2;
    private int suggestionMode = SUG_NONE;
    private final List<String> suggestionWords = new ArrayList<>();
    private String revertOriginal, revertCorrected, revertSep;

    // Gesture-status (een vinger tegelijk), centraal afgehandeld in
    // KeyboardRoot.dispatchTouchEvent met root-coördinaten.
    private String downKey;
    private TextView downView;
    private int downPointerId = -1;
    private float downX, downY;       // root-coördinaten
    private boolean letterPending = false;
    private boolean emojiPending = false;
    // Toetsvakken in root-coördinaten, ververst bij elke ACTION_DOWN.
    private final List<Object[]> keyRects = new ArrayList<>(); // {id, view, l,t,r,b}
    private Runnable longPress;
    private String[] popupVariants;
    private int popupIndex = 0;

    private static final class Key {
        final String id;
        final TextView view;
        Key(String id, TextView view) { this.id = id; this.view = view; }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private Themes.Theme theme() {
        return Themes.byId(prefs().getString(PREF_THEME, "tokyo-night"));
    }

    private void readSettings() {
        SharedPreferences p = prefs();
        optAutocorrect = p.getBoolean(PREF_AUTOCORRECT, true);
        optSuggestions = p.getBoolean(PREF_SUGGESTIONS, true);
        optHaptics = p.getBoolean(PREF_HAPTICS, true);
        optLearn = p.getBoolean(PREF_LEARN, true);
        optAutoCap = p.getBoolean(PREF_AUTOCAP, true);
        optHideOnEnter = p.getBoolean(PREF_HIDE_ON_ENTER, true);
        optScalePercent = clampScale(p.getInt(PREF_SCALE, 100));
        optCorners = clampCorners(p.getInt(PREF_CORNERS, CORNER_EDGE));
        String lang = p.getString(PREF_LANGUAGE, "auto");
        optLanguage = "nl".equals(lang) ? Words.LANG_NL
                : "en".equals(lang) ? Words.LANG_EN : Words.LANG_AUTO;
    }

    /** Crash-vangnet: sla alleen de stacktrace van de crash zelf lokaal
     *  op (nooit getypte tekst), zichtbaar/kopieerbaar in de app. */
    private void recordCrash(String where, Throwable e) {
        try {
            java.io.StringWriter sw = new java.io.StringWriter();
            e.printStackTrace(new java.io.PrintWriter(sw));
            prefs().edit().putString(PREF_LAST_CRASH,
                    where + " @ " + new java.util.Date() + "\n" + sw).apply();
        } catch (Throwable ignored) { }
    }

    @Override public void onCreate() {
        super.onCreate();
        try {
            readSettings();
            words.loadLearned(prefs());
        } catch (Throwable e) {
            recordCrash("onCreate", e);
        }
        new Thread(() -> {
            try {
                words.load(getApplicationContext());
                handler.post(() -> {
                    try { updateSuggestions(); }
                    catch (Throwable e) { recordCrash("updateSuggestions", e); }
                });
            } catch (Throwable e) {
                recordCrash("words.load", e);
            }
        }, "keyboard-words").start();
    }

    @Override public View onCreateInputView() {
        try {
            return createInputViewInternal();
        } catch (Throwable e) {
            recordCrash("onCreateInputView", e);
            return emergencyView();
        }
    }

    /** Kale maar werkende noodweergave als de normale bouw faalt. */
    private View emergencyView() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(0xFF1A1B26);
        TextView msg = new TextView(this);
        msg.setText(R.string.emergency_mode);
        msg.setTextColor(0xFFC0CAF5);
        msg.setPadding(dp(8), dp(8), dp(8), dp(8));
        col.addView(msg);
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (String row : rows) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (char c : row.toCharArray()) {
                TextView k = new TextView(this);
                k.setText(String.valueOf(c));
                k.setTextColor(0xFFC0CAF5);
                k.setGravity(Gravity.CENTER);
                k.setPadding(0, dp(14), 0, dp(14));
                k.setLayoutParams(new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                final char ch = c;
                k.setOnClickListener(v -> {
                    InputConnection ic = getCurrentInputConnection();
                    if (ic != null) ic.commitText(String.valueOf(ch), 1);
                });
                r.addView(k);
            }
            col.addView(r);
        }
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        TextView space = new TextView(this);
        space.setText(R.string.space_key);
        space.setTextColor(0xFFC0CAF5);
        space.setGravity(Gravity.CENTER);
        space.setPadding(0, dp(14), 0, dp(14));
        space.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 3f));
        space.setOnClickListener(v -> {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.commitText(" ", 1);
        });
        r.addView(space);
        TextView back = new TextView(this);
        back.setText("⌫");
        back.setTextColor(0xFFF7768E);
        back.setGravity(Gravity.CENTER);
        back.setPadding(0, dp(14), 0, dp(14));
        back.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        back.setOnClickListener(v -> {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.deleteSurroundingText(1, 0);
        });
        r.addView(back);
        col.addView(r);
        return col;
    }

    private View createInputViewInternal() {
        readSettings();
        root = new KeyboardRoot();
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(column);

        popup = new LinearLayout(this);
        popup.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sdp(52));
        pp.gravity = Gravity.TOP;
        pp.setMargins(dp(4), dp(2), dp(4), 0);
        popup.setLayoutParams(pp);
        popup.setVisibility(View.GONE);
        popup.setClickable(false);
        root.addView(popup);


        build();
        return root;
    }

    @Override public boolean onEvaluateInputViewShown() { return true; }
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        sensitiveField = isSensitive(info);
        readCapFlags(info);
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        try {
            startInputViewInternal(info, restarting);
        } catch (Throwable e) {
            recordCrash("onStartInputView", e);
        }
    }

    private void startInputViewInternal(EditorInfo info, boolean restarting) {
        sensitiveField = isSensitive(info);
        readCapFlags(info);
        readSettings();
        if (!restarting) {
            layer = LAYER_LETTERS; shift = false; caps = false;
            suggestionMode = SUG_NONE;
            autoCapSuppressed = false;
            // Editor vraagt expliciet alleen hoofdletters.
            if (info != null && (info.inputType
                    & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0) {
                caps = true;
            }
        }
        if (root == null) return;
        if (column.getChildCount() == 0 || builtTheme == null
                || !builtTheme.id.equals(theme().id) || builtLayer != layer
                || builtSuggestions != optSuggestions
                || builtScalePercent != optScalePercent
                || builtCorners != optCorners) {
            queueRebuild();
        } else {
            updateAutoCap();
            refreshLabels();
            updateSuggestions();
        }
    }

    /** Hoofdletter-vlaggen uit EditorInfo. capAllowed is bewust smaller
     *  dan sensitiveField: NO_SUGGESTIONS-velden mogen wel autocap,
     *  wachtwoord/e-mail/URL en niet-tekstvelden niet. */
    private void readCapFlags(EditorInfo info) {
        capAllowed = false;
        capWords = false;
        if (info == null) return;
        int type = info.inputType;
        if (type == InputType.TYPE_NULL) return;
        if ((type & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        switch (variation) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_URI:
                return;
            default:
                break;
        }
        capAllowed = true;
        capWords = (type & InputType.TYPE_TEXT_FLAG_CAP_WORDS) != 0;
        // CAP_SENTENCES en gewone tekstvelden: zelfde zinbegin-logica.
    }

    /** Wachtwoord/e-mail/URL/filter/numeriek: geen suggesties, geen
     *  autocorrect, niets leren. */
    private boolean isSensitive(EditorInfo info) {
        if (info == null) return true;
        int type = info.inputType;
        if (type == InputType.TYPE_NULL) return true;
        int cls = type & InputType.TYPE_MASK_CLASS;
        if (cls != InputType.TYPE_CLASS_TEXT) return true;
        if ((type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) return true;
        int variation = type & InputType.TYPE_MASK_VARIATION;
        switch (variation) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_URI:
            case InputType.TYPE_TEXT_VARIATION_FILTER:
                return true;
            default:
                return false;
        }
    }

    @Override public void onUpdateSelection(int oldSelStart, int oldSelEnd,
            int newSelStart, int newSelEnd, int candidatesStart, int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                candidatesStart, candidatesEnd);
        // Alleen tekst in de balk bijwerken (in-place), nooit herbouwen.
        if (popup == null || popup.getVisibility() != View.VISIBLE) {
            if (updateAutoCap()) refreshLabels();
            updateSuggestions();
        }
    }

    /** Bepaalt of de volgende letter automatisch hoofdletter wordt:
     *  start van veld, na . ! ? … (met eventuele aanhalingstekens) +
     *  spatie, of na een nieuwe regel. Bij CAP_WORDS na elke spatie.
     *  Geeft true als de staat veranderde (labels verversen). */
    private boolean updateAutoCap() {
        boolean want = false;
        if (optAutoCap && capAllowed && layer == LAYER_LETTERS) {
            InputConnection ic = getCurrentInputConnection();
            CharSequence before = ic != null ? ic.getTextBeforeCursor(64, 0) : null;
            if (before != null) {
                want = isSentenceStart(before.toString());
            }
        }
        if (!want) autoCapSuppressed = false;
        boolean effective = want && !autoCapSuppressed;
        if (effective != autoCap) {
            autoCap = effective;
            return true;
        }
        return false;
    }

    private boolean isSentenceStart(String before) {
        int end = before.length();
        if (end == 0) return true;
        char last = before.charAt(end - 1);
        if (last == '\n') return true;
        if (!Character.isWhitespace(last)) return false;
        int i = end;
        while (i > 0 && Character.isWhitespace(before.charAt(i - 1))) i--;
        if (i == 0) return true; // alleen witruimte in veld
        if (capWords) return true;
        // Aanhalingstekens/haakjes na het leesteken overslaan.
        while (i > 0 && "\"'”’)]»".indexOf(before.charAt(i - 1)) >= 0) i--;
        if (i == 0) return true;
        char c = before.charAt(i - 1);
        return c == '.' || c == '!' || c == '?' || c == '…';
    }

    /** Effectieve hoofdletterstaat voor weergave en commit. */
    private boolean upperActive() {
        return shift || caps || autoCap;
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        stopRepeat(); cancelLongPress(); hidePopup();
        super.onFinishInputView(finishingInput);
    }

    /** Instellingen openen vanuit de IME: nieuwe taak, eigen app.
     *  Toetsenbord komt daarna vanzelf terug bij het tekstveld. */
    private void openSettings() {
        try {
            stopRepeat(); cancelLongPress(); hidePopup();
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
        } catch (Throwable ignored) {
            // Nooit crashen vanuit het toetsenbord.
        }
    }

    @Override public void onDestroy() {
        stopRepeat(); cancelLongPress();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void onWindowHidden() {
        stopRepeat(); cancelLongPress(); hidePopup();
        super.onWindowHidden();
    }

    private void queueRebuild() {
        if (root == null || rebuildQueued) return;
        rebuildQueued = true;
        root.post(() -> {
            rebuildQueued = false;
            try {
                build();
            } catch (Throwable e) {
                /* stil falen, geen logging */
                emergencyBuild();
            }
        });
    }

    private void build() {
        Themes.Theme t = theme();
        builtTheme = t;
        builtLayer = layer;
        builtSuggestions = optSuggestions;
        builtScalePercent = optScalePercent;
        builtCorners = optCorners;
        keys.clear();
        column.removeAllViews();
        root.setBackgroundColor(t.bg);
        if (popup != null) {
            ViewGroup.LayoutParams pp = popup.getLayoutParams();
            pp.height = sdp(52);
            popup.setLayoutParams(pp);
        }
        updateAutoCap();
        int pad = dp(4);
        column.setPadding(pad, pad, pad, pad);

        // Suggestiebalk: vaste hoogte, tekst wordt in-place bijgewerkt.
        suggestionBar = new LinearLayout(this);
        suggestionBar.setOrientation(LinearLayout.HORIZONTAL);
        // Vast tandwiel aan de linkerrand: opent app-instellingen.
        // Suggesties houden hun 3 vakken; balk blijft altijd zichtbaar
        // zodat de knop ook bereikbaar is als suggesties uit staan.
        settingsButton = new TextView(this);
        settingsButton.setGravity(Gravity.CENTER);
        settingsButton.setTypeface(android.graphics.Typeface.MONOSPACE);
        settingsButton.setTextSize(scaledText(16));
        settingsButton.setText("\u2699");
        settingsButton.setFocusable(false);
        settingsButton.setLayoutParams(new LinearLayout.LayoutParams(
                sdp(40), ViewGroup.LayoutParams.MATCH_PARENT));
        settingsButton.setOnClickListener(view -> openSettings());
        suggestionBar.addView(settingsButton);
        for (int i = 0; i < 3; i++) {
            final int slot = i;
            TextView v = new TextView(this);
            v.setGravity(Gravity.CENTER);
            v.setTypeface(android.graphics.Typeface.MONOSPACE);
            v.setTextSize(scaledText(15));
            v.setSingleLine(true);
            v.setFocusable(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            lp.setMargins(dp(1), dp(1), dp(1), dp(1));
            v.setLayoutParams(lp);
            v.setOnClickListener(view -> {
                try { onSuggestionTap(slot); }
                catch (Throwable e) { /* stil falen, geen logging */ }
            });
            suggestionViews[i] = v;
            suggestionBar.addView(v);
        }
        suggestionBar.setVisibility(View.VISIBLE);
        column.addView(suggestionBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sdp(34)));

        if (layer == LAYER_EMOJI) {
            buildEmoji(t);
        } else {
            String[][] rows = layer == LAYER_SYMBOLS ? SYMBOL_ROWS : LETTER_ROWS;
            for (int i = 0; i < rows.length; i++) {
                LinearLayout r = new LinearLayout(this);
                r.setOrientation(LinearLayout.HORIZONTAL);
                for (String k : rows[i]) r.addView(keyView(k, t, i == 0));
                column.addView(r, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, sdp(i == 0 ? 38 : 42)));
            }
        }
        refreshLabels();
        paintSuggestionBar();
        updateSuggestions();
    }

    private void buildEmoji(Themes.Theme t) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        int perRow = 8;
        for (int i = 0; i < EMOJI.length; i += perRow) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int j = i; j < Math.min(i + perRow, EMOJI.length); j++) {
                r.addView(keyView(EMOJI[j], t, false));
            }
            grid.addView(r, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, sdp(46)));
        }
        scroll.addView(grid);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sdp(38 + 3 * 42)));
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        for (String k : new String[]{"ABC", "BACK", "SPACE", "ENTER"}) {
            bottom.addView(keyView(k, t, false));
        }
        column.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, sdp(42)));
    }

    private void emergencyBuild() {
        try {
            keys.clear();
            column.removeAllViews();
            root.setBackgroundColor(0xFF1A1B26);
            Themes.Theme t = Themes.byId("tokyo-night");
            builtTheme = t;
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (String k : new String[]{"a", "b", "c", "BACK", "SPACE", "ENTER"}) {
                r.addView(keyView(k, t, false));
            }
            column.addView(r, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, sdp(54)));
            refreshLabels();
        } catch (Throwable e) {
            /* stil falen, geen logging */
        }
    }

    private static final String[] NUMBER_ROW =
        {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0"};
    private static final String[][] LETTER_ROWS = {
        NUMBER_ROW,
        {"q", "w", "e", "r", "t", "y", "u", "i", "o", "p"},
        {"a", "s", "d", "f", "g", "h", "j", "k", "l"},
        {"SHIFT", "z", "x", "c", "v", "b", "n", "m", "BACK"},
        {"123", "EMOJI", ",", "SPACE", ".", "ENTER"},
    };
    private static final String[][] SYMBOL_ROWS = {
        NUMBER_ROW,
        {"@", "#", "€", "%", "&", "-", "+", "(", ")"},
        {"*", "\"", "'", "/", ":", ";", "!", "?", "BACK"},
        {"=", "<", ">", "[", "]", "{", "}", "_", "~"},
        {"ABC", "EMOJI", ",", "SPACE", ".", "ENTER"},
    };
    private static final String[] EMOJI = {
        "😀", "😁", "😂", "🤣", "😊", "😍", "😘", "😎",
        "🤔", "😅", "😴", "🤯", "🥳", "😢", "😭", "😡",
        "👍", "👎", "👏", "🙏", "💪", "👌", "✌️", "🤞",
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "💔",
        "🔥", "✨", "🎉", "🎂", "🎁", "⚽", "🏆", "🚗",
        "☕", "🍺", "🍕", "🍔", "🍟", "🍎", "🍌", "🍓",
        "🐶", "🐱", "🐰", "🦊", "🐼", "🌸", "🌞", "🌙",
        "⭐", "☁️", "🌧️", "❄️", "⚡", "🌈", "🏠", "✈️",
        "📱", "💻", "🎮", "🎵", "📷", "💡", "🔑", "💰",
        "✅", "❌", "⚠️", "❓", "❗", "💯", "👀", "🙈",
        "😇", "🥰", "😋", "🤤", "😐", "🙄", "😬", "🤫",
        "🫡", "🤝", "🖐️", "👋", "🤙", "🫶", "💤", "🚀",
        "🎄", "🎃", "👻", "🤖", "👽", "💀", "🦄", "🐙",
        "🍀", "🌻", "🌊", "🏖️", "⛰️", "🚲", "🏍️", "⌚",
        "📚", "✏️", "📌", "📅", "⏰", "🔔", "🔕", "♻️",
        "🇳🇱", "🇧🇪", "🇩🇪", "🇬🇧", "🇺🇸", "🇫🇷", "🇪🇸", "🇮🇹",
    };
    private static final Map<String, String[]> VARIANTS = new HashMap<>();
    static {
        VARIANTS.put("a", new String[]{"á", "à", "â", "ä", "ã", "å", "æ"});
        VARIANTS.put("e", new String[]{"é", "è", "ê", "ë"});
        VARIANTS.put("i", new String[]{"í", "ì", "î", "ï"});
        VARIANTS.put("o", new String[]{"ó", "ò", "ô", "ö", "õ", "ø", "œ"});
        VARIANTS.put("u", new String[]{"ú", "ù", "û", "ü"});
        VARIANTS.put("y", new String[]{"ý", "ÿ"});
        VARIANTS.put("c", new String[]{"ç"});
        VARIANTS.put("n", new String[]{"ñ"});
        VARIANTS.put("s", new String[]{"ß"});
        VARIANTS.put("l", new String[]{"ł"});
        VARIANTS.put("d", new String[]{"ð"});
    }

    private float weight(String k) {
        switch (k) {
            case "SPACE": return 4.2f;
            case "SHIFT": case "BACK": case "ENTER": return 1.5f;
            case "123": case "ABC": return 1.3f;
            case "EMOJI": return 1.1f;
            default: return 1f;
        }
    }

    private boolean isLetterKey(String k) {
        return layer == LAYER_LETTERS && k.length() == 1
                && k.charAt(0) >= 'a' && k.charAt(0) <= 'z';
    }

    private TextView keyView(final String k, final Themes.Theme t, boolean numberRow) {
        TextView v = new TextView(this);
        v.setGravity(Gravity.CENTER);
        v.setTypeface(android.graphics.Typeface.MONOSPACE);
        v.setTextSize(scaledText(layer == LAYER_EMOJI && k.length() > 1
                && !isControl(k) ? 24 : numberRow ? 15 : 17));
        v.setFocusable(false);
        v.setFocusableInTouchMode(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, weight(k));
        lp.setMargins(dp(1), dp(1), dp(1), dp(1));
        v.setLayoutParams(lp);
        v.setPadding(0, 0, 0, dp(2));
        keys.add(new Key(k, v));
        // Alleen de emoji-laag gebruikt per-toets touch (scrollen).
        // Letters/symbolen gaan centraal via KeyboardRoot.
        v.setOnTouchListener((view, ev) -> {
            try {
                return onKeyTouch(k, (TextView) view, ev);
            } catch (Throwable e) {
                /* stil falen, geen logging */
                cleanupGesture();
                refreshLabels();
                return true;
            }
        });
        return v;
    }

    private boolean isControl(String k) {
        switch (k) {
            case "SHIFT": case "BACK": case "ENTER": case "SPACE":
            case "123": case "ABC": case "EMOJI": return true;
            default: return false;
        }
    }

    /** Emoji-laag: per-toets touch, zodat de ScrollView kan scrollen
     *  (scrollen geeft ACTION_CANCEL en commit niets). */
    private boolean onKeyTouch(String k, TextView view, MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downKey = k;
                emojiPending = layer == LAYER_EMOJI && !isControl(k);
                letterPending = false;
                paintPressed(view);
                haptic(view);
                if (!emojiPending) {
                    onKey(k);
                    if (k.equals("BACK")) startRepeat();
                }
                return true;
            case MotionEvent.ACTION_UP:
                stopRepeat();
                if (emojiPending && downKey != null) onKey(downKey);
                cleanupGesture();
                refreshLabels();
                return true;
            case MotionEvent.ACTION_CANCEL:
                stopRepeat();
                cleanupGesture();
                refreshLabels();
                return true;
            default:
                return true;
        }
    }

    /** Root die touches voor letters/symbolen centraal afhandelt met
     *  coördinaten-naar-toets-mapping, zodat lang indrukken en de
     *  accent-popup de vinger kunnen volgen. Suggestiebalk (klikken) en
     *  emoji-laag (scrollen) gaan via de normale dispatch. */
    private final class KeyboardRoot extends FrameLayout {
        KeyboardRoot() { super(OmarchyImeService.this); }

        @Override public boolean dispatchTouchEvent(MotionEvent ev) {
            try {
                if (layer == LAYER_EMOJI || inSuggestionBar(ev)) {
                    return super.dispatchTouchEvent(ev);
                }
                return handleCentralTouch(ev);
            } catch (Throwable e) {
                /* stil falen, geen logging */
                stopRepeat();
                cancelLongPress();
                hidePopup();
                cleanupGesture();
                refreshLabels();
                return true;
            }
        }

        private boolean inSuggestionBar(MotionEvent ev) {
            if (suggestionBar == null
                    || suggestionBar.getVisibility() != View.VISIBLE) {
                return false;
            }
            if (ev.getActionMasked() != MotionEvent.ACTION_DOWN
                    && downPointerId != -1) {
                return false; // lopende gesture blijft centraal
            }
            android.graphics.Rect r = new android.graphics.Rect();
            suggestionBar.getDrawingRect(r);
            offsetDescendantRectToMyCoords(suggestionBar, r);
            return r.contains((int) ev.getX(), (int) ev.getY());
        }
    }

    private boolean handleCentralTouch(MotionEvent ev) {
        int action = ev.getActionMasked();
        int index = ev.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN: {
                downPointerId = ev.getPointerId(0);
                cacheKeyRects();
                Object[] hit = hitKey(ev.getX(), ev.getY());
                if (hit == null) { downKey = null; return true; }
                downKey = (String) hit[0];
                downView = (TextView) hit[1];
                downX = ev.getX(); downY = ev.getY();
                letterPending = isLetterKey(downKey);
                emojiPending = false;
                paintPressed(downView);
                haptic(downView);
                if (letterPending) {
                    String[] variants = VARIANTS.get(downKey);
                    if (variants != null) {
                        final String base = downKey;
                        longPress = () -> {
                            // Alleen popup als de vinger nog stil op de
                            // toets staat; beweging annuleert dit.
                            if (letterPending) {
                                showPopup(base, variants);
                            }
                        };
                        handler.postDelayed(longPress, 400);
                    }
                } else {
                    onKey(downKey);
                    if (downKey.equals("BACK")) startRepeat();
                }
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (downKey == null || !letterPending) return true;
                int pi = ev.findPointerIndex(downPointerId);
                if (pi < 0) return true;
                float x = ev.getX(pi), y = ev.getY(pi);
                float rawX = x + (ev.getRawX() - ev.getX());
                if (popup.getVisibility() == View.VISIBLE) {
                    updatePopupSelection(rawX);
                    return true;
                }
                if (Math.hypot(x - downX, y - downY) > dp(14)) {
                    // Beweging: geen accent-popup meer.
                    cancelLongPress();
                }
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                return true; // extra vingers negeren
            case MotionEvent.ACTION_POINTER_UP: {
                if (ev.getPointerId(index) != downPointerId) return true;
                return finishCentralGesture(ev, index);
            }
            case MotionEvent.ACTION_UP:
                return finishCentralGesture(ev, 0);
            case MotionEvent.ACTION_CANCEL:
                stopRepeat();
                cancelLongPress();
                hidePopup();
                cleanupGesture();
                refreshLabels();
                return true;
            default:
                return true;
        }
    }

    private boolean finishCentralGesture(MotionEvent ev, int index) {
        stopRepeat();
        cancelLongPress();
        if (letterPending && downKey != null) {
            if (popup.getVisibility() == View.VISIBLE) {
                String chosen = popupVariants[popupIndex];
                hidePopup();
                commitLetter(chosen);
            } else {
                commitLetter(downKey);
            }
        }
        cleanupGesture();
        refreshLabels();
        updateSuggestions();
        return true;
    }

    private void cleanupGesture() {
        letterPending = false;
        emojiPending = false;
        downKey = null;
        downView = null;
        downPointerId = -1;
    }

    private void haptic(View v) {
        if (optHaptics) {
            // View-haptiek heeft geen VIBRATE-permissie nodig.
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }
    }

    /** Toetsvakken in root-coördinaten voor de centrale touch-handler. */
    private void cacheKeyRects() {
        keyRects.clear();
        for (Key key : keys) {
            android.graphics.Rect r = new android.graphics.Rect();
            key.view.getDrawingRect(r);
            root.offsetDescendantRectToMyCoords(key.view, r);
            keyRects.add(new Object[]{key.id, key.view,
                    (float) r.left, (float) r.top, (float) r.right, (float) r.bottom});
        }
    }

    private Object[] hitKey(float x, float y) {
        for (Object[] r : keyRects) {
            if (x >= (Float) r[2] && x < (Float) r[4]
                    && y >= (Float) r[3] && y < (Float) r[5]) {
                return r;
            }
        }
        return null;
    }


    // ---- accent-popup (overlay, verwijdert geen toetsen) ----

    private void showPopup(String base, String[] variants) {
        Themes.Theme t = builtTheme != null ? builtTheme : theme();
        popupVariants = new String[variants.length + 1];
        popupVariants[0] = base;
        System.arraycopy(variants, 0, popupVariants, 1, variants.length);
        popupIndex = 0;
        popup.removeAllViews();
        for (String s : popupVariants) {
            TextView v = new TextView(this);
            v.setGravity(Gravity.CENTER);
            v.setTypeface(android.graphics.Typeface.MONOSPACE);
            v.setTextSize(scaledText(22));
            v.setText(displayLetter(s));
            v.setClickable(false);
            v.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            popup.addView(v);
        }
        popup.setBackgroundColor(t.bg);
        paintPopup();
        popup.setVisibility(View.VISIBLE);
        haptic(popup);
    }

    private void paintPopup() {
        Themes.Theme t = builtTheme != null ? builtTheme : theme();
        for (int i = 0; i < popup.getChildCount(); i++) {
            TextView v = (TextView) popup.getChildAt(i);
            GradientDrawable d = new GradientDrawable();
            d.setColor(i == popupIndex ? t.accent : t.key);
            d.setStroke(Math.max(1, dp(1) / 2), t.border);
            d.setCornerRadius(cornerRadiusPx());
            v.setBackground(d);
            v.setTextColor(i == popupIndex ? t.bg : t.text);
        }
    }

    private void updatePopupSelection(float rawX) {
        int[] loc = new int[2];
        popup.getLocationOnScreen(loc);
        int w = popup.getWidth();
        if (w <= 0 || popupVariants == null) return;
        int idx = (int) ((rawX - loc[0]) / (float) w * popupVariants.length);
        idx = Math.max(0, Math.min(popupVariants.length - 1, idx));
        if (idx != popupIndex) {
            popupIndex = idx;
            paintPopup();
        }
    }

    private void hidePopup() {
        if (popup == null) return;
        popup.setVisibility(View.GONE);
        popupVariants = null;
    }

    private void cancelLongPress() {
        if (longPress != null) handler.removeCallbacks(longPress);
        longPress = null;
    }

    // ---- labels / suggestiebalk schilderen (in-place) ----

    /** Actuele hoekradius in px, schaalt mee met toetsenbordgrootte. */
    private float cornerRadiusPx() {
        return sdp(cornerRadiusDp(optCorners));
    }

    private void paintPressed(TextView v) {
        if (v == null) return;
        Themes.Theme t = builtTheme != null ? builtTheme : theme();
        GradientDrawable d = new GradientDrawable();
        d.setColor(t.accent);
        d.setCornerRadius(cornerRadiusPx());
        v.setBackground(d);
        v.setTextColor(t.bg);
    }

    private String displayLetter(String s) {
        if (upperActive() && s.length() == 1 && Character.isLetter(s.charAt(0))) {
            return s.toUpperCase();
        }
        return s;
    }

    private void refreshLabels() {
        Themes.Theme t = builtTheme != null ? builtTheme : theme();
        for (Key key : keys) {
            TextView v = key.view;
            GradientDrawable d = new GradientDrawable();
            d.setColor(t.key);
            d.setStroke(Math.max(1, dp(1) / 2), t.border);
            d.setCornerRadius(cornerRadiusPx());
            v.setBackground(d);
            String label;
            int color = t.text;
            switch (key.id) {
                case "SHIFT":
                    label = caps ? "⇪" : "⇧";
                    // Accentkleur toont ook automatische hoofdletterstaat.
                    color = upperActive() ? t.accent : t.green;
                    break;
                case "BACK": label = "⌫"; color = t.red; break;
                case "ENTER": label = "⏎"; color = t.green; break;
                case "SPACE": label = getString(R.string.space_key); color = t.border; v.setTextSize(scaledText(13)); break;
                case "EMOJI": label = "☺"; color = t.accent; break;
                default:
                    label = layer == LAYER_LETTERS ? displayLetter(key.id) : key.id;
            }
            v.setText(label);
            v.setTextColor(color);
        }
        paintSuggestionBar();
    }

    private void paintSuggestionBar() {
        if (suggestionBar == null) return;
        Themes.Theme t = builtTheme != null ? builtTheme : theme();
        if (settingsButton != null) {
            GradientDrawable gd = new GradientDrawable();
            gd.setColor(t.key);
            gd.setStroke(Math.max(1, dp(1) / 2), t.border);
            gd.setCornerRadius(cornerRadiusPx());
            settingsButton.setBackground(gd);
            settingsButton.setTextColor(t.accent);
        }
        for (int i = 0; i < 3; i++) {
            TextView v = suggestionViews[i];
            if (v == null) continue;
            GradientDrawable d = new GradientDrawable();
            d.setColor(t.key);
            d.setStroke(Math.max(1, dp(1) / 2), t.border);
            d.setCornerRadius(cornerRadiusPx());
            v.setBackground(d);
            v.setTextColor(i == 0 && suggestionMode == SUG_REVERT ? t.red : t.text);
        }
    }

    // ---- suggesties / autocorrect ----

    /** Huidig woord voor de cursor, of null. Stopt bij alles wat geen
     *  letter/apostrof is; een @, . of / ervoor betekent e-mail/URL-achtig
     *  en geeft ook null. */
    private String currentWord(InputConnection ic) {
        if (ic == null) return null;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) return null;
        CharSequence before = ic.getTextBeforeCursor(48, 0);
        if (before == null || before.length() == 0) return null;
        int end = before.length();
        int start = end;
        while (start > 0) {
            char c = before.charAt(start - 1);
            if (Character.isLetter(c) || c == '\'' || c == '’' || c == '-') start--;
            else break;
        }
        if (start == end) return null;
        if (start > 0) {
            char prev = before.charAt(start - 1);
            if (prev == '@' || prev == '.' || prev == '/' || prev == '_'
                    || Character.isDigit(prev)) return null;
        }
        return before.subSequence(start, end).toString();
    }

    private void setSuggestions(int mode, List<String> wordsList) {
        suggestionMode = mode;
        suggestionWords.clear();
        suggestionWords.addAll(wordsList);
        for (int i = 0; i < 3; i++) {
            if (suggestionViews[i] == null) continue;
            suggestionViews[i].setText(i < wordsList.size() ? wordsList.get(i) : "");
        }
        paintSuggestionBar();
    }

    private void updateSuggestions() {
        if (suggestionBar == null) return;
        if (!optSuggestions || sensitiveField || !words.loaded
                || layer == LAYER_EMOJI) {
            if (suggestionMode != SUG_NONE) setSuggestions(SUG_NONE, new ArrayList<>());
            return;
        }
        InputConnection ic = getCurrentInputConnection();
        // Net gecorrigeerd: origineel tonen om terug te draaien.
        if (revertCorrected != null && ic != null) {
            CharSequence before = ic.getTextBeforeCursor(64, 0);
            if (before != null && before.toString()
                    .endsWith(revertCorrected + revertSep)) {
                List<String> l = new ArrayList<>();
                l.add("↩ " + revertOriginal);
                setSuggestions(SUG_REVERT, l);
                return;
            }
            revertCorrected = null;
        }
        String word = currentWord(ic);
        if (word == null || word.length() < 2) {
            setSuggestions(SUG_NONE, new ArrayList<>());
            return;
        }
        String lower = word.toLowerCase();
        List<String> sug = words.suggest(lower, optLanguage, 3);
        if (sug.isEmpty() && lower.length() >= 3
                && word.equals(lower) && !words.contains(lower, optLanguage)) {
            List<String> corr = words.corrections(lower, optLanguage);
            sug = corr.subList(0, Math.min(3, corr.size()));
        }
        // Hoofdletter aan het begin van het woord meenemen in suggesties.
        if (Character.isUpperCase(word.charAt(0))) {
            List<String> cap = new ArrayList<>();
            for (String s : sug) {
                cap.add(s.isEmpty() ? s
                        : Character.toUpperCase(s.charAt(0)) + s.substring(1));
            }
            sug = cap;
        }
        setSuggestions(sug.isEmpty() ? SUG_NONE : SUG_PREFIX, sug);
    }

    private void onSuggestionTap(int slot) {
        if (slot >= suggestionWords.size()) return;
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        String chosen = suggestionWords.get(slot);
        if (suggestionMode == SUG_REVERT) {
            String tail = revertCorrected + revertSep;
            ic.deleteSurroundingText(tail.length(), 0);
            ic.commitText(revertOriginal + revertSep, 1);
            revertCorrected = null;
            setSuggestions(SUG_NONE, new ArrayList<>());
            return;
        }
        String word = currentWord(ic);
        if (word == null) return;
        ic.deleteSurroundingText(word.length(), 0);
        ic.commitText(chosen + " ", 1);
        if (optLearn) words.learn(prefs(), chosen.toLowerCase());
        if (updateAutoCap()) refreshLabels();
        setSuggestions(SUG_NONE, new ArrayList<>());
    }

    /** Staat dit woord aan het begin van een zin (of veld)? */
    private boolean isWordSentenceInitial(InputConnection ic, String word) {
        if (ic == null) return false;
        CharSequence before = ic.getTextBeforeCursor(64 + word.length(), 0);
        if (before == null || !before.toString().endsWith(word)) return false;
        String prefix = before.subSequence(0, before.length() - word.length())
                .toString();
        return prefix.isEmpty() || isSentenceStart(prefix + " ");
    }

    /** Autocorrect bij spatie/leesteken. Alleen als het duidelijk is:
     *  woord staat niet in de lijst, is volledig kleine letters (geen
     *  namen/hoofdletterwoorden), geen apostrof, en er is een kandidaat op
     *  afstand 1 die of de enige is of een veelgebruikt woord. */
    private boolean maybeAutocorrect(InputConnection ic, String sep) {
        if (!optAutocorrect || sensitiveField || !words.loaded) return false;
        String word = currentWord(ic);
        if (word == null || word.length() < 3) return false;
        if (word.indexOf('\'') >= 0 || word.indexOf('’') >= 0
                || word.indexOf('-') >= 0) return false;
        // Hoofdletterwoord alleen corrigeren als het aan het begin van
        // een zin staat (automatische hoofdletter), nooit namen midden
        // in een zin. De correctie krijgt dan ook een hoofdletter.
        boolean capitalized = Character.isUpperCase(word.charAt(0))
                && word.substring(1).equals(word.substring(1).toLowerCase());
        String lower = word.toLowerCase();
        if (!word.equals(lower) && !(capitalized && isWordSentenceInitial(ic, word))) {
            return false;
        }
        if (words.contains(lower, optLanguage)) {
            if (optLearn) words.learn(prefs(), lower);
            return false;
        }
        List<String> corr = words.corrections(lower, optLanguage);
        if (corr.isEmpty()) {
            // Onbekend maar geen duidelijke correctie: laten staan, wel leren.
            if (optLearn) words.learn(prefs(), lower);
            return false;
        }
        String bestLower = corr.get(0);
        boolean clear = corr.size() == 1 || words.rankOf(bestLower, optLanguage) < 3000;
        if (!clear) return false;
        String best = capitalized
                ? Character.toUpperCase(bestLower.charAt(0)) + bestLower.substring(1)
                : bestLower;
        ic.deleteSurroundingText(word.length(), 0);
        ic.commitText(best, 1);
        revertOriginal = word;
        revertCorrected = best;
        revertSep = sep;
        return true;
    }

    // ---- toetsen ----

    private void startRepeat() {
        stopRepeat();
        repeat = new Runnable() {
            @Override public void run() { backspace(); handler.postDelayed(this, 60); }
        };
        handler.postDelayed(repeat, 400);
    }
    private void stopRepeat() { if (repeat != null) handler.removeCallbacks(repeat); }

    private void commitLetter(String s) {
        InputConnection ic = getCurrentInputConnection();
        String out = displayLetter(s);
        if (ic != null) ic.commitText(out, 1);
        revertCorrected = null;
        if (shift && !caps) shift = false;
        updateAutoCap();
        refreshLabels();
    }

    private void onKey(String k) {
        InputConnection ic = getCurrentInputConnection();
        switch (k) {
            case "SHIFT": {
                long now = System.currentTimeMillis();
                if (now - lastShiftTap < 350) { caps = !caps; shift = false; }
                else if (caps) { caps = false; }
                else if (autoCap && !shift) {
                    // Automatische hoofdletter voor dit woord uitzetten.
                    autoCapSuppressed = true;
                    autoCap = false;
                }
                else shift = !shift;
                lastShiftTap = now;
                refreshLabels();
                break;
            }
            case "BACK":
                revertCorrected = null;
                        backspace();
                break;
            case "123": layer = LAYER_SYMBOLS; queueRebuild(); break;
            case "ABC": layer = LAYER_LETTERS; queueRebuild(); break;
            case "EMOJI": layer = LAYER_EMOJI; queueRebuild(); break;
            case "SPACE":
                maybeAutocorrect(ic, " ");
                commit(ic, " ");
                if (updateAutoCap()) refreshLabels();
                updateSuggestions();
                break;
            case "ENTER":
                enter(ic);
                if (updateAutoCap()) refreshLabels();
                break;
            default: {
                // Leestekens uit de lagen: eerst autocorrect, dan het teken.
                if (k.length() == 1 && ",.!?;:".contains(k)) {
                    maybeAutocorrect(ic, k);
                } else {
                    revertCorrected = null;
                            }
                commit(ic, k);
                if (updateAutoCap()) refreshLabels();
                updateSuggestions();
            }
        }
    }

    private void commit(InputConnection ic, String s) {
        if (ic != null) ic.commitText(s, 1);
    }

    private void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        CharSequence sel = ic.getSelectedText(0);
        if (sel != null && sel.length() > 0) ic.commitText("", 1);
        else {
            ic.deleteSurroundingText(graphemeLength(ic), 0);
        }
        if (updateAutoCap()) refreshLabels();
        updateSuggestions();
    }

    /** Lengte van het laatste zichtbare teken: emoji met huidskleur,
     *  variation selector, vlag (regional indicators) en ZWJ-reeksen
     *  heel verwijderen in plaats van halve tekens achter te laten. */
    private int graphemeLength(InputConnection ic) {
        CharSequence before = ic.getTextBeforeCursor(32, 0);
        if (before == null || before.length() == 0) return 1;
        String s = before.toString();
        int end = s.length();
        int start = end;
        while (start > 0) {
            int cp = s.codePointBefore(start);
            int len = Character.charCount(cp);
            start -= len;
            // Variation selector / huidskleur hoort bij vorige basis.
            if (cp == 0xFE0F || (cp >= 0x1F3FB && cp <= 0x1F3FF)) continue;
            // ZWJ ervoor: hele reeks meenemen.
            if (start > 0 && s.codePointBefore(start) == 0x200D) {
                start -= 1;
                continue;
            }
            // Vlag: tweede regional indicator erbij.
            if (cp >= 0x1F1E6 && cp <= 0x1F1FF && start > 0) {
                int prev = s.codePointBefore(start);
                if (prev >= 0x1F1E6 && prev <= 0x1F1FF) {
                    // Alleen paren: tel RI's ervoor.
                    int count = 0, i = start;
                    while (i > 0) {
                        int p = s.codePointBefore(i);
                        if (p < 0x1F1E6 || p > 0x1F1FF) break;
                        count++; i -= Character.charCount(p);
                    }
                    if (count % 2 == 1) start -= Character.charCount(prev);
                }
            }
            break;
        }
        return Math.max(1, end - start);
    }

    /** Enter-gedrag (v6):
     *  - Editor-actie SEND/DONE/GO/SEARCH: actie uitvoeren en daarna
     *    inklappen (bericht verstuurd/bevestigd). Ook in multiline
     *    velden: wie expliciet een actie zet, wil die actie, geen
     *    nieuwe regel. IME_FLAG_NO_ENTER_ACTION respecteert de editor:
     *    dan is enter een gewone nieuwe regel. (Browser-adresbalk met
     *    GO/SEARCH klapte in v5 al in doordat de browser zelf verbergt;
     *    dit gedrag blijft gelijk, alleen nu ook expliciet van ons.)
     *  - Andere acties (NEXT/PREVIOUS/NONE/UNSPECIFIED) of multiline
     *    zonder actie: KEYCODE_ENTER sturen, zoals v5. Chat-apps zoals
     *    Muse gebruiken vaak een multiline composer zonder editor-
     *    actie en versturen op het enter-event, waarna het veld leeg
     *    wordt. Heuristiek: stond er tekst in het veld en is het veld
     *    kort na enter leeg, dan is er verstuurd en klappen we in.
     *    Wordt er een nieuwe regel ingevoegd, dan blijft de tekst
     *    staan en blijft het toetsenbord open. Leeg veld + enter doet
     *    niets (niets verstuurd, niet verbergen).
     *  Uitzetten kan via instelling "Toetsenbord verbergen na enter". */
    private void enter(InputConnection ic) {
        if (ic == null) return;
        EditorInfo ei = getCurrentInputEditorInfo();
        int action = ei != null ? (ei.imeOptions & EditorInfo.IME_MASK_ACTION) : 0;
        boolean noEnterAction = ei != null
                && (ei.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        boolean confirmAction = action == EditorInfo.IME_ACTION_SEND
                || action == EditorInfo.IME_ACTION_DONE
                || action == EditorInfo.IME_ACTION_GO
                || action == EditorInfo.IME_ACTION_SEARCH;
        if (confirmAction && !noEnterAction) {
            ic.performEditorAction(action);
            if (optHideOnEnter) hideAfterEnter();
            return;
        }
        boolean hadText = fieldHasText(ic);
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        if (optHideOnEnter && hadText) {
            // Even wachten tot de app het bericht heeft verwerkt en
            // het veld heeft leeggemaakt; alleen dan verbergen.
            handler.postDelayed(() -> {
                InputConnection cur = getCurrentInputConnection();
                if (cur != null && !fieldHasText(cur)) requestHideSelf(0);
            }, 300);
        }
    }

    private void hideAfterEnter() {
        // Uitgesteld, nooit tijdens de touch-gesture zelf.
        handler.postDelayed(() -> requestHideSelf(0), 120);
    }

    private boolean fieldHasText(InputConnection ic) {
        try {
            CharSequence before = ic.getTextBeforeCursor(200, 0);
            if (before != null && before.toString().trim().length() > 0) return true;
            CharSequence after = ic.getTextAfterCursor(200, 0);
            return after != null && after.toString().trim().length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    static int clampScale(int percent) {
        int p = Math.max(80, Math.min(130, percent));
        return Math.round(p / 5f) * 5;
    }

    private float scaleFactor() { return optScalePercent / 100f; }

    /** dp inclusief gebruikersschaal: alle rijhoogtes en teksten. */
    private int sdp(int v) {
        return Math.max(1, Math.round(dp(v) * scaleFactor()));
    }

    private float scaledText(float sp) { return sp * scaleFactor(); }
}
