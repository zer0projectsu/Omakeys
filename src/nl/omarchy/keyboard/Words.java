package nl.omarchy.keyboard;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Lokale woordenlijsten NL + EN (assets, frequentievolgorde), suggesties,
 *  autocorrect-kandidaten en lokaal geleerde woorden.
 *  Bronnen: zie tools/wordlists.py en README. Niets verlaat het toestel. */
final class Words {
    static final int LANG_AUTO = 0, LANG_NL = 1, LANG_EN = 2;

    private final List<String> nl = new ArrayList<>();
    private final List<String> en = new ArrayList<>();
    private final Map<String, Integer> rankNl = new HashMap<>();
    private final Map<String, Integer> rankEn = new HashMap<>();
    volatile boolean loaded = false;

    /** Geleerde woorden: woord -> aantal keer gebruikt. Alleen lokaal. */
    final Map<String, Integer> learned = new HashMap<>();
    private static final String PREF_LEARNED = "learned_words";
    private static final int LEARNED_CAP = 400;

    void load(Context ctx) {
        try {
            read(ctx, "words_nl.txt", nl, rankNl);
            read(ctx, "words_en.txt", en, rankEn);
        } catch (Throwable ignored) {
            // Zonder lijst werkt het toetsenbord gewoon zonder suggesties.
        }
        loaded = true;
    }

    private void read(Context ctx, String asset, List<String> list,
                      Map<String, Integer> rank) throws Exception {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                ctx.getAssets().open(asset), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty() && !rank.containsKey(line)) {
                    rank.put(line, list.size());
                    list.add(line);
                }
            }
        }
    }

    int sizeNl() { return nl.size(); }
    int sizeEn() { return en.size(); }

    private List<List<String>> lists(int lang) {
        List<List<String>> out = new ArrayList<>(2);
        if (lang != LANG_EN) out.add(nl);
        if (lang != LANG_NL) out.add(en);
        return out;
    }

    private Integer rank(String w, int lang) {
        Integer best = null;
        if (lang != LANG_EN) best = rankNl.get(w);
        if (lang != LANG_NL) {
            Integer r = rankEn.get(w);
            if (r != null && (best == null || r < best)) best = r;
        }
        return best;
    }

    boolean contains(String w, int lang) {
        return rank(w, lang) != null || learned.containsKey(w);
    }

    /** Top-suggesties voor een prefix, op frequentie. Geleerde woorden met
     *  >=3 keer gebruik gaan voor; eenmalig geleerde vullen alleen aan. */
    List<String> suggest(String prefix, int lang, int limit) {
        List<String> out = new ArrayList<>();
        if (!loaded || prefix.isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        // Sterk geleerd eerst.
        List<Map.Entry<String, Integer>> strong = new ArrayList<>();
        for (Map.Entry<String, Integer> e : learned.entrySet()) {
            if (e.getValue() >= 3 && e.getKey().startsWith(prefix)
                    && !e.getKey().equals(prefix)) strong.add(e);
        }
        Collections.sort(strong, (a, b) -> b.getValue() - a.getValue());
        for (Map.Entry<String, Integer> e : strong) {
            if (out.size() >= limit) return out;
            if (seen.add(e.getKey())) out.add(e.getKey());
        }
        // Woordenboek, samengevoegd op rang.
        List<String[]> cand = new ArrayList<>(); // [rang, woord]
        for (List<String> list : lists(lang)) {
            for (int i = 0; i < list.size(); i++) {
                String w = list.get(i);
                if (w.length() > prefix.length() && w.startsWith(prefix)) {
                    cand.add(new String[]{String.valueOf(i), w});
                    if (cand.size() > 400) break;
                }
            }
        }
        Collections.sort(cand, (a, b) ->
                Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0])));
        for (String[] c : cand) {
            if (out.size() >= limit) return out;
            if (seen.add(c[1])) out.add(c[1]);
        }
        // Zwak geleerd als aanvulling.
        for (Map.Entry<String, Integer> e : learned.entrySet()) {
            if (out.size() >= limit) break;
            if (e.getKey().startsWith(prefix) && !e.getKey().equals(prefix)
                    && seen.add(e.getKey())) out.add(e.getKey());
        }
        return out;
    }

    /** Autocorrect-kandidaten op edit-afstand 1 (verwijderen, omwisselen,
     *  vervangen, invoegen), gesorteerd op frequentie. Leeg als het woord
     *  zelf in de lijst staat. */
    List<String> corrections(String word, int lang) {
        List<String> out = new ArrayList<>();
        if (!loaded || contains(word, lang)) return out;
        Set<String> edits = new HashSet<>();
        String alpha = "abcdefghijklmnopqrstuvwxyzàáâäèéêëìíîïòóôöùúûüçñß";
        for (int i = 0; i < word.length(); i++) {
            edits.add(word.substring(0, i) + word.substring(i + 1)); // verwijderen
            if (i + 1 < word.length()) { // omwisselen
                edits.add(word.substring(0, i) + word.charAt(i + 1)
                        + word.charAt(i) + word.substring(i + 2));
            }
            for (int a = 0; a < alpha.length(); a++) { // vervangen
                if (alpha.charAt(a) != word.charAt(i)) {
                    edits.add(word.substring(0, i) + alpha.charAt(a)
                            + word.substring(i + 1));
                }
            }
        }
        for (int i = 0; i <= word.length(); i++) { // invoegen
            for (int a = 0; a < alpha.length(); a++) {
                edits.add(word.substring(0, i) + alpha.charAt(a) + word.substring(i));
            }
        }
        List<String[]> cand = new ArrayList<>();
        for (String e : edits) {
            Integer r = rank(e, lang);
            if (r != null) cand.add(new String[]{String.valueOf(r), e});
        }
        Collections.sort(cand, (a, b) ->
                Integer.compare(Integer.parseInt(a[0]), Integer.parseInt(b[0])));
        for (String[] c : cand) out.add(c[1]);
        return out;
    }

    int rankOf(String w, int lang) {
        Integer r = rank(w, lang);
        return r == null ? Integer.MAX_VALUE : r;
    }

    // ---- geleerde woorden (alleen lokaal, uit te zetten en te wissen) ----

    void loadLearned(SharedPreferences p) {
        learned.clear();
        String s = p.getString(PREF_LEARNED, "");
        if (s == null || s.isEmpty()) return;
        for (String part : s.split(";")) {
            int colon = part.lastIndexOf(':');
            if (colon <= 0) continue;
            try {
                learned.put(part.substring(0, colon),
                        Integer.parseInt(part.substring(colon + 1)));
            } catch (NumberFormatException ignored) { }
        }
    }

    void learn(SharedPreferences p, String word) {
        if (word == null || word.length() < 3 || word.length() > 24) return;
        for (int i = 0; i < word.length(); i++) {
            if (!Character.isLetter(word.charAt(i))) return;
        }
        Integer c = learned.get(word);
        learned.put(word, c == null ? 1 : c + 1);
        if (learned.size() > LEARNED_CAP) {
            // Zwakste eruit.
            String weakest = null; int min = Integer.MAX_VALUE;
            for (Map.Entry<String, Integer> e : learned.entrySet()) {
                if (e.getValue() < min) { min = e.getValue(); weakest = e.getKey(); }
            }
            if (weakest != null) learned.remove(weakest);
        }
        saveLearned(p);
    }

    private void saveLearned(SharedPreferences p) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : learned.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        p.edit().putString(PREF_LEARNED, sb.toString()).apply();
    }

    static void clearLearned(SharedPreferences p) {
        p.edit().remove(PREF_LEARNED).apply();
    }
}
