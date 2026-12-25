package app.kohi;

import java.util.List;
import java.util.Locale;

/**
 * The taste compass's words and rules (the grid itself is drawn by Compass).
 *
 * Shared with the Two Tone launcher: the same file is in both apps (package app.kohi),
 * so the coffee section there works exactly like this app. Change both copies together.
 */
public final class Taste {

    public static final String[] TASTES = {"Sour", "Balanced", "Bitter"};
    public static final String[] STRENGTHS = {"Strong", "Just right", "Weak"};   // top to bottom

    /** The words in each cell, by row (strength) then column (taste). */
    public static final String[][] WORDS = {
            {"sour, heavy", "heavy, intense", "bitter, harsh"},
            {"sour, salty, sharp", "balanced, sweet", "bitter, dry, ashy"},
            {"sour, watery", "watery, thin", "bitter, hollow"},
    };

    public static final String FOOTNOTE = "If a fault stays after a few changes, it may come from the beans "
            + "or the roast rather than from how you brewed.";

    public static final String ESPRESSO_NOTE = "Espresso: a longer shot (more in the cup) is weaker and more "
            + "extracted; a shorter one stronger and less extracted. Grinding finer helps only up to a "
            + "point. Sour and bitter at once usually means the water ran unevenly through the puck: "
            + "spread and tamp more evenly before changing the grind.";

    public static final String SOUP_NOTE = "Soup shot: find the grind by timing first, then set the ratio to "
            + "taste. A longer shot is lighter and more extracted, a shorter one heavier. Sour and bitter at "
            + "once usually means the grind is too fine: go coarser.";

    /** The note under the compass for this brew. */
    public static String note(Brew b) {
        if (b != null && Methods.isSoup(b)) return SOUP_NOTE;
        return b != null && b.method.equals(Methods.ESPRESSO.name) ? ESPRESSO_NOTE : FOOTNOTE;
    }

    // Words you might use for a cup, and where they point. "" leaves that axis as it is.
    private static final String[][] LOOKUP = {
            // word, taste, strength
            {"sour", "Sour", ""}, {"tart", "Sour", ""}, {"lemony", "Sour", ""}, {"sharp", "Sour", ""},
            {"salty", "Sour", ""}, {"grassy", "Sour", ""}, {"peanut", "Sour", ""}, {"raw", "Sour", ""},
            {"underdeveloped", "Sour", ""}, {"under", "Sour", ""}, {"zuur", "Sour", ""},
            {"bitter", "Bitter", ""}, {"harsh", "Bitter", ""}, {"dry", "Bitter", ""}, {"drying", "Bitter", ""},
            {"astringent", "Bitter", ""}, {"ashy", "Bitter", ""}, {"burnt", "Bitter", ""},
            {"chalky", "Bitter", ""}, {"woody", "Bitter", ""}, {"over", "Bitter", ""}, {"bitterig", "Bitter", ""},
            {"hollow", "Bitter", "Weak"}, {"empty", "Bitter", "Weak"},
            {"muddy", "Bitter", "Strong"}, {"murky", "Bitter", "Strong"},
            {"watery", "", "Weak"}, {"thin", "", "Weak"}, {"weak", "", "Weak"}, {"tea-like", "", "Weak"},
            {"tealike", "", "Weak"}, {"light", "", "Weak"}, {"flat", "", "Weak"}, {"waterig", "", "Weak"},
            {"slap", "", "Weak"},
            {"strong", "", "Strong"}, {"heavy", "", "Strong"}, {"intense", "", "Strong"},
            {"overpowering", "", "Strong"}, {"thick", "", "Strong"}, {"sterk", "", "Strong"},
            {"balanced", "Balanced", "Just right"}, {"sweet", "Balanced", "Just right"},
            {"smooth", "Balanced", "Just right"}, {"juicy", "Balanced", "Just right"},
            {"clean", "Balanced", "Just right"}, {"round", "Balanced", "Just right"},
            {"perfect", "Balanced", "Just right"}, {"good", "Balanced", "Just right"},
    };

    private Taste() {}

    /** {taste, strength} the words point to; either may be "" when the words say nothing about it. */
    public static String[] lookup(String words) {
        String taste = "", strength = "";
        for (String w : words.toLowerCase(Locale.ROOT).split("[^\\p{L}-]+")) {
            if (w.isEmpty()) continue;
            String[] hit = null;
            for (String[] row : LOOKUP) {
                if (w.equals(row[0])) { hit = row; break; }      // an exact word wins
            }
            if (hit == null && w.length() > 4) {
                for (String[] row : LOOKUP) {                       // else the longest word it starts with
                    if (w.startsWith(row[0]) && (hit == null || row[0].length() > hit[0].length())) hit = row;
                }
            }
            if (hit == null) continue;
            if (!hit[1].isEmpty()) taste = hit[1];
            if (!hit[2].isEmpty()) strength = hit[2];
        }
        return new String[]{taste, strength};
    }

    public static String describe(String taste, String strength) {
        int r = index(STRENGTHS, strength), c = index(TASTES, taste);
        if (r < 0 && c < 0) return "";
        if (r < 0) return taste.toLowerCase(Locale.ROOT);
        if (c < 0) return strength.toLowerCase(Locale.ROOT);
        return WORDS[r][c];
    }

    public static int index(String[] list, String value) {
        for (int i = 0; i < list.length; i++) if (list[i].equals(value)) return i;
        return -1;
    }

    /** How many of these brews landed in each cell (only brews with both axes noted). */
    public static int[][] counts(List<Brew> brews) {
        int[][] n = new int[3][3];
        for (Brew b : brews) {
            int r = index(STRENGTHS, b.strength), c = index(TASTES, b.taste);
            if (r >= 0 && c >= 0) n[r][c]++;
        }
        return n;
    }
}
