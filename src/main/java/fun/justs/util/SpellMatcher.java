package fun.justs.util;

import fun.justs.config.PhoneticProfile;
import fun.justs.config.VoiceConfig;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;

public final class SpellMatcher {
    public record Match(String spell, String heard, double cost, double error) {}
    public record Vocabulary(Collection<String> all, Set<String> known, VoiceConfig.KnownWordsMode mode) {}

    private SpellMatcher() {}
    public static @Nullable Match match(List<String> alternatives, Vocabulary vocabulary,
                                        Predicate<String> isValidSpell, PhoneticProfile language, VoiceConfig config) {
        for (Match m : rank(alternatives, vocabulary, language, config)) if (isValidSpell.test(m.spell())) return m;
        return null;
    }

    public static List<Match> rank(List<String> alternatives, Vocabulary vocabulary,
                                   PhoneticProfile language, VoiceConfig config) {
        List<Entry> entries = entries(vocabulary, language, config);
        if (entries.isEmpty()) return List.of();
        int slack = Math.max(0, config.matcher.slack);
        int maxKey = entries.stream().mapToInt(e -> e.key.length).max().orElse(0);
        double[] prev = new double[maxKey + slack + 1], cur = new double[maxKey + slack + 1];

        Map<String, Match> bySpell = new HashMap<>();
        for (String heard : alternatives) {
            Match m = segment(heard, entries, language, config.matcher, slack, prev, cur);
            if (m != null) bySpell.merge(m.spell(), m, (a, b) -> a.cost() <= b.cost() ? a : b);
        }
        List<Match> out = new ArrayList<>(bySpell.values());
        out.sort(Comparator.comparingDouble(Match::cost));
        return out;
    }

    public static Map<String, List<String>> homophones(Collection<String> words, PhoneticProfile language) {
        Map<String, List<String>> byKey = new TreeMap<>();
        for (String w : words) byKey.computeIfAbsent(language.key(w), k -> new ArrayList<>()).add(w);
        byKey.values().removeIf(l -> l.size() < 2);
        return byKey;
    }

    private record Entry(String word, char[] key, double extra) {}

    private static List<Entry> entries(Vocabulary v, PhoneticProfile language, VoiceConfig config) {
        boolean only = v.mode() == VoiceConfig.KnownWordsMode.ONLY;
        boolean prefer = v.mode() == VoiceConfig.KnownWordsMode.PREFER && !v.known().isEmpty();
        List<Entry> out = new ArrayList<>();
        for (String w : v.all()) {
            boolean known = v.known().contains(w);
            if (only && !known) continue;
            char[] k = language.key(w).toCharArray();
            if (k.length == 0) continue;
            out.add(new Entry(w, k, prefer && !known ? config.unknownWordPenalty : 0));
        }
        return out;
    }

    private static @Nullable Match segment(String heard, List<Entry> entries, PhoneticProfile language,
                                           VoiceConfig.Matcher config, int slack, double[] prev, double[] cur) {
        char[] s = language.key(heard).toCharArray();
        int n = s.length;
        if (n == 0) return null;

        double[] best = new double[n + 1], err = new double[n + 1];
        int[] from = new int[n + 1], word = new int[n + 1];
        java.util.Arrays.fill(best, Double.POSITIVE_INFINITY);
        best[0] = 0;

        for (int j = 0; j < n; j++) {
            if (best[j] == Double.POSITIVE_INFINITY) continue;
            for (int w = 0; w < entries.size(); w++) {
                Entry e = entries.get(w);
                int len = e.key.length;
                int maxM = Math.min(n - j, len + slack);
                int minM = Math.max(1, len - slack);
                if (maxM < minM) continue;
                for (int c = 0; c <= maxM; c++) prev[c] = c;
                for (int r = 1; r <= len; r++) {
                    cur[0] = r;
                    char kc = e.key[r - 1];
                    for (int c = 1; c <= maxM; c++) {
                        double v = Math.min(prev[c] + 1, cur[c - 1] + 1);
                        cur[c] = Math.min(v, prev[c - 1] + sub(kc, s[j + c - 1], language, config.nearCost));
                    }
                    double[] t = prev; prev = cur; cur = t;
                }
                for (int m = minM; m <= maxM; m++) {
                    double c = best[j] + prev[m] + config.wordPenalty + e.extra;
                    if (c < best[j + m]) {
                        best[j + m] = c;
                        err[j + m] = err[j] + prev[m];
                        from[j + m] = j;
                        word[j + m] = w;
                    }
                }
            }
        }
        if (best[n] == Double.POSITIVE_INFINITY || err[n] > config.maxErrorPerChar * n) return null;

        List<String> words = new ArrayList<>();
        for (int i = n; i > 0; i = from[i]) words.add(entries.get(word[i]).word);
        java.util.Collections.reverse(words);
        return new Match(String.join(" ", words), heard, best[n] / n, err[n] / n);
    }

    private static double sub(char a, char b, PhoneticProfile language, double nearCost) {
        if (a == b) return 0;
        return language.near(a, b) ? nearCost : 1;
    }
}
