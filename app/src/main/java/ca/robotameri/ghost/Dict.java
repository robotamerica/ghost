package ca.robotameri.ghost;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class Dict {

    static final class Sug {
        final String word;
        final double score;
        final boolean exact;

        Sug(String w, double s, boolean e) {
            word = w;
            score = s;
            exact = e;
        }
    }

    private static final String[] ROWS = {"qwertyuiop", "asdfghjklñ", "zxcvbnm"};
    private static final Map<Character, int[]> POS = new HashMap<>();

    static {
        for (int r = 0; r < ROWS.length; r++)
            for (int c = 0; c < ROWS[r].length(); c++) POS.put(ROWS[r].charAt(c), new int[]{r, c});
    }

    private static final String[][] FIX = {
            {"dont", "don't"}, {"cant", "can't"}, {"wont", "won't"}, {"im", "I'm"}, {"ive", "I've"},
            {"youre", "you're"}, {"theyre", "they're"}, {"isnt", "isn't"}, {"doesnt", "doesn't"},
            {"didnt", "didn't"}, {"wasnt", "wasn't"}, {"couldnt", "couldn't"}, {"shouldnt", "shouldn't"},
            {"wouldnt", "wouldn't"}, {"thats", "that's"}, {"whats", "what's"}, {"aint", "ain't"},
            {"arent", "aren't"}, {"havent", "haven't"}, {"hasnt", "hasn't"}, {"weve", "we've"},
            {"theyve", "they've"}, {"youve", "you've"}, {"ill", "I'll"}, {"i", "I"}
    };

    private final Map<String, Integer> freq = new HashMap<>();
    private final Map<String, String> fixes = new HashMap<>();
    private final Map<Character, List<String>> buckets = new HashMap<>();
    private String[] sorted = new String[0];
    private final Map<String, Integer> learned = new HashMap<>();
    private final Map<String, Map<String, Integer>> bigrams = new HashMap<>();
    private final Map<String, List<String>> variants = new HashMap<>();
    private double maxLog = 1;
    private double[][] dp = new double[34][34];
    private static final char[] BASE = new char[0x250];

    static {
        for (int i = 0; i < BASE.length; i++) {
            char c = (char) i;
            String n = Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD);
            BASE[i] = c == 'ñ' || c == 'Ñ' || n.isEmpty() ? c : n.charAt(0);
        }
    }

    static char bc(char c) {
        return c < BASE.length ? BASE[c] : c;
    }

    void load(InputStream... streams) {
        for (InputStream in : streams) {
            if (in == null) continue;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    int sp = line.indexOf(' ');
                    if (sp <= 0) continue;
                    String w = line.substring(0, sp);
                    int c;
                    try {
                        c = Integer.parseInt(line.substring(sp + 1).trim());
                    } catch (NumberFormatException e) {
                        continue;
                    }
                    Integer old = freq.get(w);
                    freq.put(w, old == null ? c : Math.max(old, c));
                }
            } catch (Exception ignored) {
            }
        }
        for (String[] f : FIX) fixes.put(f[0], f[1]);
        rebuild();
    }

    private void rebuild() {
        buckets.clear();
        variants.clear();
        List<String> all = new ArrayList<>(freq.keySet());
        for (String w : learned.keySet()) if (!freq.containsKey(w)) all.add(w);
        sorted = all.toArray(new String[0]);
        Arrays.sort(sorted);
        int mx = 1;
        for (int v : freq.values()) mx = Math.max(mx, v);
        maxLog = Math.log(mx + 1);
        for (String w : sorted) {
            String bw = base(w);
            if (!bw.equals(w) || variants.containsKey(bw)) {
                List<String> v = variants.get(bw);
                if (v == null) {
                    v = new ArrayList<>();
                    variants.put(bw, v);
                }
                v.add(w);
            }
            char k = bw.charAt(0);
            List<String> b = buckets.get(k);
            if (b == null) {
                b = new ArrayList<>();
                buckets.put(k, b);
            }
            b.add(w);
        }
    }

    static String base(String s) {
        char[] a = s.toCharArray();
        for (int i = 0; i < a.length; i++) a[i] = bc(a[i]);
        return new String(a);
    }

    boolean known(String w) {
        String l = w.toLowerCase(Locale.ROOT);
        if (freq.containsKey(l)) return true;
        Integer u = learned.get(l);
        return u != null && u >= 2;
    }

    private double weight(String w) {
        Integer f = freq.get(w);
        double s = f == null ? 0 : Math.log(f + 1) / maxLog;
        Integer u = learned.get(w);
        if (u != null) s += 0.25 + 0.1 * Math.min(u, 10);
        return s;
    }

    private static double sub(char a, char b) {
        if (a == b) return 0;
        char ba = bc(a), bb = bc(b);
        if (ba == bb) return 0.15;
        int[] pa = POS.get(ba), pb = POS.get(bb);
        if (pa != null && pb != null && Math.abs(pa[0] - pb[0]) <= 1 && Math.abs(pa[1] - pb[1]) <= 1) return 0.55;
        return 1;
    }

    double dist(String a, String b, double cap) {
        int n = a.length(), m = b.length();
        if (Math.abs(n - m) > cap + 0.01) return 99;
        if (n + 1 > dp.length || m + 1 > dp[0].length) dp = new double[Math.max(n, m) + 2][Math.max(n, m) + 2];
        double[][] d = dp;
        for (int i = 0; i <= n; i++) d[i][0] = i;
        for (int j = 0; j <= m; j++) d[0][j] = j;
        for (int i = 1; i <= n; i++) {
            double rowMin = 99;
            for (int j = 1; j <= m; j++) {
                double v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + sub(a.charAt(i - 1), b.charAt(j - 1)));
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1))
                    v = Math.min(v, d[i - 2][j - 2] + 0.6);
                d[i][j] = v;
                rowMin = Math.min(rowMin, v);
            }
            if (rowMin > cap) return 99;
        }
        return d[n][m];
    }

    List<Sug> suggest(String typed, String prev, int n) {
        String t = typed.toLowerCase(Locale.ROOT);
        List<Sug> out = new ArrayList<>();
        if (t.isEmpty()) return out;
        Map<String, Integer> bi = prev == null ? null : bigrams.get(prev.toLowerCase(Locale.ROOT));
        Map<String, Double> best = new HashMap<>();

        int lo = lower(t);
        int scanned = 0;
        for (Map.Entry<String, Integer> e : learned.entrySet()) {
            String w = e.getKey();
            if (w.startsWith(t) && !freq.containsKey(w) && e.getValue() >= 2) put(best, w, weight(w) - 0.04 * (w.length() - t.length()) + (w.equals(t) ? 0.6 : 0));
        }
        for (int i = lo; i < sorted.length && sorted[i].startsWith(t) && scanned < 2500; i++, scanned++) {
            String w = sorted[i];
            double s = weight(w) - 0.04 * (w.length() - t.length());
            if (w.equals(t)) s += 0.6;
            if (bi != null && bi.containsKey(w)) s += 0.3 + 0.05 * Math.min(bi.get(w), 10);
            put(best, w, s);
        }

        String bt = base(t);
        if (t.length() >= 2) {
            double cap = t.length() <= 3 ? 1.0 : t.length() <= 6 ? 1.6 : 2.2;
            List<Character> keys = new ArrayList<>();
            keys.add(bt.charAt(0));
            for (char k : keys) {
                List<String> b = buckets.get(k);
                if (b == null) continue;
                for (String w : b) {
                    if (Math.abs(w.length() - t.length()) > 2) continue;
                    if (bagDiff(bt, w) > cap * 2 + 1.01) continue;
                    double d = dist(t, w, cap);
                    if (d > cap) continue;
                    double s = weight(w) - 0.55 * d + (k == bt.charAt(0) ? 0 : -0.15);
                    if (bi != null && bi.containsKey(w)) s += 0.3;
                    put(best, w, s);
                }
            }
        }
        String fx = fixes.get(t);
        if (fx != null) put(best, fx, 2.0);

        List<Map.Entry<String, Double>> es = new ArrayList<>(best.entrySet());
        es.sort((x, y) -> Double.compare(y.getValue(), x.getValue()));
        for (Map.Entry<String, Double> e : es) {
            if (out.size() >= n) break;
            out.add(new Sug(e.getKey(), e.getValue(), e.getKey().equals(t)));
        }
        return out;
    }

    private final int[] bag = new int[64];

    private double bagDiff(String bt, String w) {
        java.util.Arrays.fill(bag, 0);
        for (int i = 0; i < bt.length(); i++) bag[bc(bt.charAt(i)) & 63]++;
        for (int i = 0; i < w.length(); i++) bag[bc(w.charAt(i)) & 63]--;
        int s = 0;
        for (int v : bag) s += Math.abs(v);
        return s;
    }

    private static void put(Map<String, Double> m, String w, double s) {
        Double o = m.get(w);
        if (o == null || s > o) m.put(w, s);
    }

    private int lower(String t) {
        int lo = 0, hi = sorted.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted[mid].compareTo(t) < 0) lo = mid + 1;
            else hi = mid;
        }
        return lo;
    }

    String autocorrect(String typed, String prev) {
        if (typed.length() < 2) return typed.equals("i") ? "I" : null;
        String t = typed.toLowerCase(Locale.ROOT);
        String fx = fixes.get(t);
        if (fx != null) return caseLike(typed, fx);
        if (known(t)) {
            List<String> vs = variants.get(base(t));
            Integer ft = freq.get(t);
            if (vs != null && ft != null) {
                String best = null;
                int bf = ft * 4;
                for (String v : vs) {
                    Integer fv = freq.get(v);
                    if (!v.equals(t) && fv != null && fv > bf) {
                        best = v;
                        bf = fv;
                    }
                }
                Integer lt = learned.get(t);
                if (best != null && (lt == null || lt < 5)) return caseLike(typed, best);
            }
            return null;
        }
        if (t.length() > 1 && t.equals(t.toUpperCase(Locale.ROOT)) && !t.equals(t.toLowerCase(Locale.ROOT))) return null;
        List<Sug> s = suggest(t, prev, 3);
        if (s.isEmpty()) return null;
        Sug top = s.get(0);
        if (top.word.equals(t)) return null;
        double d = dist(t, top.word.toLowerCase(Locale.ROOT), 2.5);
        double cap = t.length() <= 3 ? 0.6 : t.length() <= 6 ? 1.2 : 1.8;
        if (d > cap) return null;
        if (s.size() > 1 && top.score - s.get(1).score < 0.08 && d > 0.3) return null;
        return caseLike(typed, top.word);
    }

    static String caseLike(String typed, String w) {
        if (typed.isEmpty() || w.isEmpty()) return w;
        if (typed.length() > 1 && typed.equals(typed.toUpperCase(Locale.ROOT)) && !typed.equals(typed.toLowerCase(Locale.ROOT)))
            return w.toUpperCase(Locale.ROOT);
        if (Character.isUpperCase(typed.charAt(0)))
            return Character.toUpperCase(w.charAt(0)) + w.substring(1);
        return w;
    }

    List<String> next(String prev, int n) {
        List<String> out = new ArrayList<>();
        if (prev == null) return out;
        Map<String, Integer> bi = bigrams.get(prev.toLowerCase(Locale.ROOT));
        if (bi == null) return out;
        List<Map.Entry<String, Integer>> es = new ArrayList<>(bi.entrySet());
        es.sort((x, y) -> y.getValue() - x.getValue());
        for (Map.Entry<String, Integer> e : es) {
            if (out.size() >= n) break;
            if (e.getValue() >= 2) out.add(e.getKey());
        }
        return out;
    }

    boolean learn(String word, String prev) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.isEmpty() || w.length() > 24 || !w.matches("[\\p{L}']+")) return false;
        boolean isNew = !freq.containsKey(w) && !learned.containsKey(w);
        Integer c = learned.get(w);
        learned.put(w, c == null ? 1 : c + 1);
        if (prev != null && !prev.isEmpty()) {
            String p = prev.toLowerCase(Locale.ROOT);
            Map<String, Integer> b = bigrams.get(p);
            if (b == null) {
                b = new HashMap<>();
                bigrams.put(p, b);
            }
            Integer bc = b.get(w);
            b.put(w, bc == null ? 1 : bc + 1);
        }
        return isNew;
    }

    void keep(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        boolean isNew = !freq.containsKey(w) && !learned.containsKey(w);
        Integer c = learned.get(w);
        learned.put(w, Math.max(5, c == null ? 0 : c));
    }

    String quickFix(String typed) {
        String t = typed.toLowerCase(Locale.ROOT);
        String fx = fixes.get(t);
        return fx == null ? null : caseLike(typed, fx);
    }

    void clearLearned() {
        learned.clear();
        bigrams.clear();
    }

    void forget(String word) {
        learned.remove(word.toLowerCase(Locale.ROOT));
        rebuild();
    }

    String dumpLearned() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : learned.entrySet())
            sb.append("u ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
        for (Map.Entry<String, Map<String, Integer>> e : bigrams.entrySet())
            for (Map.Entry<String, Integer> f : e.getValue().entrySet())
                sb.append("b ").append(e.getKey()).append(' ').append(f.getKey()).append(' ').append(f.getValue()).append('\n');
        return sb.toString();
    }

    void loadLearned(String s) {
        if (s == null) return;
        for (String line : s.split("\n")) {
            String[] p = line.split(" ");
            try {
                if (p.length == 3 && p[0].equals("u")) learned.put(p[1], Integer.parseInt(p[2]));
                else if (p.length == 4 && p[0].equals("b")) {
                    Map<String, Integer> b = bigrams.get(p[1]);
                    if (b == null) {
                        b = new HashMap<>();
                        bigrams.put(p[1], b);
                    }
                    b.put(p[2], Integer.parseInt(p[3]));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        rebuild();
    }
}
