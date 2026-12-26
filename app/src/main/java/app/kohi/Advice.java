package app.kohi;

// Shared with the Two Tone launcher: the same file is in both apps (package app.kohi),
// so its coffee section works exactly like this app. Change both copies together.
/**
 * One plain suggestion for the next brew, from where it landed on the taste compass and how long
 * it took. Sour usually means too little was drawn out of the coffee, bitter too much; weak or
 * strong is about how much coffee went in for the water. Same rules as the iPhone app.
 */
public final class Advice {

    private Advice() {}

    public static String next(Brew b) {
        return next(b, null);
    }

    /**
     * The same, knowing which coffee it was (null when unknown): its roast, its roast date and
     * the shots before this one say more about an espresso than the shot alone.
     */
    public static String next(Brew b, Bean bean) {
        if (Methods.isSoup(b)) return soup(b, bean) + extraction(b);
        if (b.method.equals(Methods.ESPRESSO.name)) {
            String s = espresso(b);
            if (bean != null && "Light".equals(bean.roast) && b.taste.equals("Sour")) {
                s += " Or try this light roast as a soup shot: coarser, faster and longer (Shot style: Soup).";
            }
            return s + extraction(b);
        }
        StringBuilder out = new StringBuilder();
        switch (b.taste) {
            case "Sour": add(out, drawMore(b)); break;
            case "Bitter": add(out, drawLess(b)); break;
            case "Balanced": break;
            default: add(out, timing(b)); break;
        }
        if (b.strength.equals("Weak")) add(out, stronger(b));
        else if (b.strength.equals("Strong")) add(out, weaker(b));
        if (out.length() == 0 && b.taste.equals("Balanced")) return "Tasted right: keep these settings.";
        return out.toString();
    }

    // ---- espresso ----------------------------------------------------------------------------
    // On the espresso compass the ratio is the main lever: a longer shot (more in the cup) is
    // weaker and more extracted, a shorter one stronger and less extracted. The grind moves the
    // shot to another line, but finer only helps up to a point. After Barista Hustle's Espresso Compass.

    private static String espresso(Brew b) {
        String t = b.taste, s = b.strength;
        Double secs = seconds(b.time);
        double r = ratio(b);
        String longer = r > 0 ? " (about 1:" + Methods.number(r + 0.5) + ")" : "";
        String shorter = r > 0 ? " (about 1:" + Methods.number(Math.max(1, r - 0.5)) + ")" : "";
        if (t.equals("Sour") && secs != null && secs >= 32) {
            return "Sour even though it ran long: the puck is probably clogged and the water runs through it unevenly. "
                    + "Grind coarser first, at the same yield. If it stays sour, pull a longer shot" + longer
                    + " or use hotter water." + lowerPressure(b);
        }
        if (t.equals("Bitter") && secs != null && secs <= 22) {
            return "Bitter even though it ran fast: the water is likely finding a way through the puck. "
                    + "Spread and tamp more evenly, then try slightly cooler water.";
        }
        switch (t + "|" + s) {
            case "Sour|Strong": return "Sour and heavy: pull a longer shot" + longer + ". More water through the puck draws out more and thins it.";
            case "Sour|Just right": case "Sour|": return "Sour: grind a little finer. If finer starts to taste worse, go back and pull a slightly longer shot instead.";
            case "Sour|Weak": return "Sour and thin: grind finer, or use a gram more coffee, at the same ratio.";
            case "Balanced|Strong": case "|Strong": return "Heavy: pull a longer shot" + longer + ". If it turns bitter, grind a touch coarser.";
            case "Balanced|Weak": case "|Weak": return "Thin: pull a shorter shot" + shorter + ". If it turns sour, grind a touch finer.";
            case "Bitter|Strong": return "Bitter and harsh: grind coarser, at the same ratio.";
            case "Bitter|Just right": case "Bitter|": return "Bitter: grind a little coarser, or pull a slightly shorter shot.";
            case "Bitter|Weak": return "Bitter and hollow: pull a shorter shot" + shorter + ".";
            case "Balanced|Just right": case "Balanced|": case "|Just right": return "Tasted right: keep these settings." + lessCoffee(b);
            default: return timing(b);
        }
    }

    // After Cameron et al. 2020, "Systematically Improving Espresso" (doi.org/10.1016/j.matt.2019.12.019):
    // ground too fine, the puck clogs in places and extraction falls again; 6 bar clogged less than 9;
    // and 15 g instead of 20 g for the same 40 g, ground much coarser, extracts as much in under 15 s.

    private static final double LEAST_DOSE = 16;    // g; no suggestion to use less than this already is

    /** The way to clog less without touching the grind, unless the pressure noted is already low. */
    private static String lowerPressure(Brew b) {
        double bar = Bean.firstNumber(b.extras.get("pressure"));
        return bar > 0 && bar <= 7 ? "" : " If your machine allows it, about 6 bar clogs less than 9.";
    }

    /** For a shot that tasted right: the same yield from a quarter less coffee, or "" when that makes no sense. */
    private static String lessCoffee(Brew b) {
        double d = Bean.firstNumber(b.dose), w = Bean.firstNumber(b.water);
        double less = Math.round(d * 0.75 * 2) / 2.0;       // to half a gram
        if (d < LEAST_DOSE || w <= 0 || w / less > 3.5) return "";
        return " To use less coffee, try " + Methods.number(less) + " g for the same " + Methods.number(w)
                + " g, ground much coarser" + (Methods.isSoup(b) ? "" : " (Shot style: Soup)") + ": a lighter, faster shot.";
    }

    /** What a refractometer reading adds when the shot did not taste right; taste always decides. */
    private static String extraction(Brew b) {
        double e = Methods.extraction(b);
        if (e <= 0 || b.taste.isEmpty() || b.taste.equals("Balanced")) return "";
        if (e < 17) return " Extraction was " + Methods.number(e) + "%, which is low: 17–23% is usual.";
        if (e > 23) return " Extraction was " + Methods.number(e) + "%, which is high: 17–23% is usual.";
        return "";
    }

    // ---- soup shots --------------------------------------------------------------------------
    // Espresso ground so coarse that the water runs through at nearly the pump's full flow, with
    // hardly any pressure. The grind is found by timing: at the same coffee and yield, go coarser
    // until the shot gets no faster, then finer until the time just starts to rise. Only then is
    // the ratio adjusted to taste. 25-30 seconds is no goal here; the flow (g/s) says more.

    private static final double SLOW_FLOW = 2.5;      // g/s; under this the puck is holding the water back
    private static final double SAME_TIME = 1;      // seconds; less than this is no real difference
    private static final double BIG_JUMP = 3;       // seconds; more than this overshot "just rises"
    private static final int MIN_REST = 7;          // days after roasting

    private static String soup(Brew b, Bean bean) {
        boolean right = (b.taste.equals("Balanced") && (b.strength.isEmpty() || b.strength.equals("Just right")))
                || (b.taste.isEmpty() && b.strength.equals("Just right"));
        if (right) return "Tasted right: keep these settings." + lessCoffee(b);
        StringBuilder out = new StringBuilder();
        Brew before = shotBefore(b, bean);
        double flow = Methods.flow(b);
        String grind = flow > 0 && flow < SLOW_FLOW
                ? "Slow for a soup shot (" + Methods.number(flow) + " g/s): grind coarser, at the same yield."
                : grindStep(b, before);
        if (!grind.isEmpty()) add(out, grind);
        else if (b.taste.isEmpty() && b.strength.isEmpty()) {
            add(out, before == null
                    ? "Find the grind first: go a step coarser at the same coffee and yield, and see if the shot gets faster."
                    : "Now adjust the ratio to taste.");
        } else add(out, soupTaste(b));
        long rest = restedDays(b, bean);
        if (rest >= 0 && rest < MIN_REST) {
            add(out, "The beans were only " + rest + (rest == 1 ? " day" : " days") + " off roast: give them at least "
                    + MIN_REST + ", longer for a light roast.");
        }
        return out.toString();
    }

    /** What the time says about the grind, against the soup shot before it; "" when it says nothing (more). */
    private static String grindStep(Brew b, Brew before) {
        if (before == null) return "";
        Double now = seconds(b.time), then = seconds(before.time);
        if (now == null || then == null) return "";
        // Times only compare at the same coffee and yield.
        if (Math.abs(Bean.firstNumber(b.dose) - Bean.firstNumber(before.dose)) > 0.5) return "";
        if (Math.abs(Bean.firstNumber(b.water) - Bean.firstNumber(before.water)) > 2) return "";
        int step = coarser(b.grind, before.grind);
        double slower = now - then;
        if (step > 0) {
            return slower <= -SAME_TIME
                    ? "Coarser made it faster: go another step coarser, at the same yield."
                    : "Coarser made it no faster, so the pump is at full flow: go a little finer, until the time just starts to rise.";
        }
        if (step < 0) {
            if (slower < SAME_TIME) return "Finer made it no slower: go another step finer, until the time just starts to rise.";
            if (slower > BIG_JUMP) return "Finer slowed it a lot: go halfway back to the coarser setting.";
        }
        return "";      // the time just rose, or the grind stayed: the grind is found, taste decides
    }

    private static String soupTaste(Brew b) {
        double r = ratio(b);
        String longer = r >= 3.5 ? "use hotter water" : "pull a longer shot" + (r > 0 ? " (about 1:" + Methods.number(Math.min(3.5, r + 0.5)) + ")" : "");
        String shorter = "pull a shorter shot" + (r > 0 ? " (about 1:" + Methods.number(Math.max(1, r - 0.5)) + ")" : "");
        switch (b.taste + "|" + b.strength) {
            case "Sour|Weak": return "Sour and thin: use a gram more coffee, or grind a touch finer as long as the time hardly rises.";
            case "Sour|Strong": return "Sour and heavy: " + longer + ".";
            case "Sour|Just right": case "Sour|": return "Sour: " + longer + ", at the same grind.";
            case "Balanced|Strong": case "|Strong":
                return r >= 3.5 ? "Heavy: use a gram less coffee." : "Heavy: " + longer + ".";
            case "Balanced|Weak": case "|Weak": return "Thin: " + shorter + ". A soup shot is always lighter than a classic one.";
            case "Bitter|Strong": return "Bitter and harsh: grind coarser, at the same ratio.";
            case "Bitter|Weak": return "Bitter and hollow: " + shorter + ".";
            default: return "Bitter: grind a little coarser, or " + shorter + ".";
        }
    }

    /** The last soup shot of this coffee before b, or null. */
    private static Brew shotBefore(Brew b, Bean bean) {
        if (bean == null) return null;
        Brew best = null;
        for (Brew o : bean.brews) {
            if (o.id.equals(b.id) || o.at >= b.at || !Methods.isSoup(o)) continue;
            if (best == null || o.at > best.at) best = o;
        }
        return best;
    }

    /**
     * 1 when grind a is coarser than b, -1 when finer, 0 when the same or not comparable. Both
     * must be one number with the same words around it ("22 clicks"); higher counts as coarser.
     */
    private static int coarser(String a, String b) {
        String number = "\\d+(?:[.,]\\d+)?";
        String x = a.trim().toLowerCase(java.util.Locale.ROOT), y = b.trim().toLowerCase(java.util.Locale.ROOT);
        String xw = x.replaceAll(number, "#").replace(" ", ""), yw = y.replaceAll(number, "#").replace(" ", "");
        if (!xw.equals(yw) || xw.indexOf('#') < 0 || xw.indexOf('#') != xw.lastIndexOf('#')) return 0;
        return Double.compare(Bean.firstNumber(x), Bean.firstNumber(y));
    }

    /** Days from roasting to this brew, or -1 without a roast date (or with one after the brew). */
    private static long restedDays(Brew b, Bean bean) {
        if (bean == null || bean.roasted <= 0) return -1;
        return java.time.temporal.ChronoUnit.DAYS.between(Bean.date(bean.roasted), Bean.date(b.at));
    }

    private static void add(StringBuilder out, String s) {
        if (s == null || s.isEmpty()) return;
        if (out.length() > 0) out.append(' ');
        out.append(s);
    }

    private static boolean isImmersion(String m) {
        return m.equals(Methods.AEROPRESS.name) || m.equals(Methods.FRENCH_PRESS.name);
    }

    private static String drawMore(Brew b) {
        String m = b.method;
        if (m.equals(Methods.ESPRESSO.name)) {
            Double s = seconds(b.time);
            if (s != null && s >= 32) return "Sour even though it ran long: try hotter water or a longer ratio.";
            return "Sour: grind finer, so the shot runs slower.";
        }
        if (isImmersion(m)) return "Sour: steep longer or grind finer.";
        if (m.equals(Methods.MOKA.name)) return "Sour: grind a little finer, or start with hotter water.";
        if (m.equals(Methods.COLD_BREW.name)) return "Sour or thin: steep a few hours longer.";
        return "Sour: grind finer or use hotter water.";
    }

    private static String drawLess(Brew b) {
        String m = b.method;
        if (m.equals(Methods.ESPRESSO.name)) {
            Double s = seconds(b.time);
            if (s != null && s <= 22) return "Bitter even though it ran fast: try cooler water or a shorter ratio.";
            return "Bitter: grind coarser, so the shot runs faster.";
        }
        if (isImmersion(m)) return "Bitter: steep shorter or grind coarser.";
        if (m.equals(Methods.MOKA.name)) return "Bitter: use lower heat and take it off as soon as it sputters.";
        if (m.equals(Methods.COLD_BREW.name)) return "Bitter: steep a few hours less.";
        return "Bitter: grind coarser or use slightly cooler water.";
    }

    /** Without a taste noted: was the shot or the pour faster or slower than usual? */
    private static String timing(Brew b) {
        Double s = seconds(b.time);
        if (s == null) return "";
        if (b.method.equals(Methods.ESPRESSO.name)) {
            if (s <= 15) return "Ran fast: grind finer. If you meant it to run this fast, set Shot style to Soup.";
            if (s < 24) return "Ran fast: grind finer.";
            if (s > 32) return "Ran slow: grind coarser.";
            return "";
        }
        if (b.method.equals(Methods.POUR_OVER.name)) {
            boolean chemex = b.brewer.toLowerCase(java.util.Locale.ROOT).contains("chemex");
            double lo = chemex ? 240 : 150, hi = chemex ? 330 : 210;
            if (s < lo) return "Finished fast: grind finer.";
            if (s > hi) return "Finished slow: grind coarser.";
        }
        return "";
    }

    private static String stronger(Brew b) {
        double r = ratio(b);
        if (b.method.equals(Methods.ESPRESSO.name)) {
            return r > 0 ? "Weak: use a shorter ratio, about 1:" + Methods.number(Math.max(1, r - 0.25)) + "."
                    : "Weak: use a shorter ratio.";
        }
        return r > 0 ? "Weak: use more coffee, about 1:" + Methods.number(Math.max(1, r - 1)) + "."
                : "Weak: use more coffee for the same water.";
    }

    private static String weaker(Brew b) {
        double r = ratio(b);
        if (b.method.equals(Methods.ESPRESSO.name)) {
            return r > 0 ? "Strong: use a longer ratio, about 1:" + Methods.number(r + 0.25) + "."
                    : "Strong: use a longer ratio.";
        }
        return r > 0 ? "Strong: use more water, about 1:" + Methods.number(r + 1) + "."
                : "Strong: use more water for the same coffee.";
    }

    private static double ratio(Brew b) {
        double d = Bean.firstNumber(b.dose), w = Bean.firstNumber(b.water);
        return d > 0 && w > 0 ? w / d : 0;
    }

    /** "2:45" → 165; "28" → 28 (seconds); null when there is no time. */
    public static Double seconds(String s) {
        String t = s == null ? "" : s.trim();
        String[] parts = t.split(":");
        if (parts.length == 2) {
            try {
                return Double.parseDouble(parts[0].trim()) * 60 + Double.parseDouble(parts[1].trim());
            } catch (NumberFormatException ignored) {
                // fall through to the plain number
            }
        }
        double v = Bean.firstNumber(t);
        return v > 0 ? v : null;
    }
}
