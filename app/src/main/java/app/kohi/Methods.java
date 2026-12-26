package app.kohi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Shared with the Two Tone launcher: the same file is in both apps (package app.kohi),
// so its coffee section works exactly like this app. Change both copies together.
/**
 * The brewing methods and what each one needs written down. Choosing a method in the edit
 * form shows its fields; the values of its extra fields are kept in Bean.extras by id.
 */
public final class Methods {

    public static final int TEXT = 0, NUMBER = 1, CHOICE = 2;

    public static final class Field {
        public final String id, label, hint, unit;
        public final int kind;
        public final String[] choices;

        Field(String id, String label, String hint, String unit, int kind, String... choices) {
            this.id = id;
            this.label = label;
            this.hint = hint;
            this.unit = unit;
            this.kind = kind;
            this.choices = choices;
        }
    }

    public static Field number(String id, String label, String hint, String unit) {
        return new Field(id, label, hint, unit, NUMBER);
    }

    public static Field text(String id, String label, String hint) {
        return new Field(id, label, hint, "", TEXT);
    }

    public static Field choice(String id, String label, String... choices) {
        return new Field(id, label, "", "", CHOICE, choices);
    }

    public static final class Method {
        public final String name;
        public String brewerLabel = "Brewer", brewerHint = "";
        public String[] brewers = {};
        public boolean hasTemp = false;
        public String tempHint = "";
        public String doseHint = "15", waterLabel = "Water (g)", waterHint = "250";
        public String[] ratios = {};
        public String timeLabel = "Brew time", timeHint = "3:00", timeUnit = "";
        public String tip = "";
        public final List<Field> extras = new ArrayList<>();

        Method(String name) {
            this.name = name;
        }

        Method brewer(String label, String hint, String... chips) {
            brewerLabel = label;
            brewerHint = hint;
            brewers = chips;
            return this;
        }

        Method temp(String hint) {
            hasTemp = true;
            tempHint = hint;
            return this;
        }

        Method amounts(String doseHint, String waterLabel, String waterHint, String... ratios) {
            this.doseHint = doseHint;
            this.waterLabel = waterLabel;
            this.waterHint = waterHint;
            this.ratios = ratios;
            return this;
        }

        Method time(String label, String hint, String unit) {
            timeLabel = label;
            timeHint = hint;
            timeUnit = unit;
            return this;
        }

        Method tip(String t) {
            tip = t;
            return this;
        }

        Method extra(Field f) {
            extras.add(f);
            return this;
        }

        public Field field(String id) {
            for (Field f : extras) if (f.id.equals(id)) return f;
            return null;
        }
    }

    public static final Method ESPRESSO = new Method("Espresso")
            .brewer("Machine", "e.g. Gaggia Classic")
            .temp("93")
            .amounts("18", "In the cup (g)", "36", "1:1.5", "1:2", "1:2.5", "1:3", "1:3.5")
            .time("Shot time (s)", "28", " s")
            .extra(choice("style", "Shot style", "Classic", "Soup"))
            .extra(number("preinfusion", "Preinfusion (s)", "5", " s"))
            .extra(number("pressure", "Pressure (bar)", "9", " bar"))
            .extra(number("tds", "TDS, if measured (%)", "9", "%"))
            .extra(text("basket", "Basket", "e.g. 18 g"))
            .extra(choice("drink", "Drink", "Straight", "Americano", "Cortado", "Flat white", "Cappuccino", "Latte"))
            .tip("A common start: 1:2 in about 25–30 s at 90–94 °C. A shorter ratio tastes "
                    + "heavier, a longer one lighter. Sour: grind finer. Bitter: grind coarser.");

    /** What the form says instead of the espresso tip when the shot style is Soup. */
    public static final String SOUP_TIP = "Coarse, fast and nearly without pressure; good for light roasts. "
            + "Keep coffee and yield fixed, say 1:2. Preinfuse until the first drops (under 10 s), then let it "
            + "run, and time from those drops. Grind coarser until it gets no faster, then finer until the time "
            + "just starts to rise. Then set the ratio to taste, up to 1:3.5. Little crema and some spraying are normal.";

    /** An espresso pulled as a soup shot: coarse and fast, not aiming for 25-30 seconds. */
    public static boolean isSoup(Brew b) {
        return b.method.equals(ESPRESSO.name) && "Soup".equals(b.extras.get("style"));
    }

    /** Grams a second into the cup, or 0 when the yield or the time is missing. */
    public static double flow(Brew b) {
        Double s = Advice.seconds(b.time);
        double w = Bean.firstNumber(b.water);
        return s != null && s > 0 && w > 0 ? w / s : 0;
    }

    /** Extraction yield in percent, from a refractometer's TDS, or 0 when something is missing. */
    public static double extraction(Brew b) {
        double tds = Bean.firstNumber(b.extras.get("tds")), d = Bean.firstNumber(b.dose), w = Bean.firstNumber(b.water);
        return tds > 0 && d > 0 && w > 0 ? tds * w / d : 0;
    }

    /** "3.6 g/s" for a soup shot, else "". */
    public static String flowLabel(Brew b) {
        double f = isSoup(b) ? flow(b) : 0;
        return f > 0 ? number(f) + " g/s" : "";
    }

    public static final Method POUR_OVER = new Method("Pour-over")
            .brewer("Dripper", "e.g. V60 02", "V60", "Kalita", "Chemex", "Origami", "April")
            .temp("94")
            .amounts("15", "Water (g)", "250", "1:15", "1:16", "1:17")
            .time("Total time", "3:00", "")
            .extra(number("bloomWater", "Bloom water (g)", "45", " g"))
            .extra(number("bloomTime", "Bloom time (s)", "40", " s"))
            .extra(number("pours", "Pours", "3", ""))
            .extra(text("filter", "Filter", "e.g. Hario paper"))
            .tip("A common start: 1:16 at 92–96 °C. Bloom with two to three times the coffee's "
                    + "weight in water for 30–45 s, and finish in about 3 minutes (Chemex 4–5).");

    public static final Method AEROPRESS = new Method("AeroPress")
            .brewer("Brewer", "e.g. AeroPress Go")
            .temp("85")
            .amounts("15", "Water (g)", "225", "1:12", "1:15", "1:16")
            .time("Steep time", "1:30", "")
            .extra(choice("orientation", "Way up", "Standard", "Inverted"))
            .extra(number("stirs", "Stirs", "10", ""))
            .extra(number("press", "Press time (s)", "30", " s"))
            .extra(number("bypass", "Water added after (g)", "0", " g"))
            .extra(choice("filter", "Filter", "Paper", "Metal"))
            .tip("A common start: 1:15 at 80–90 °C, steep 1–2 minutes, then press gently for "
                    + "about 30 s. A strong brew topped up with water afterwards also works well.");

    public static final Method FRENCH_PRESS = new Method("French press")
            .brewer("Press", "e.g. Bodum Chambord")
            .temp("95")
            .amounts("30", "Water (g)", "500", "1:12", "1:15", "1:16")
            .time("Steep time", "4:00", "")
            .extra(text("settle", "Wait after breaking the crust", "e.g. 5:00"))
            .extra(choice("skim", "Skim the foam", "Yes", "No"))
            .tip("A common start: 1:15, water just off the boil, steep 4 minutes, break the "
                    + "crust and skim, wait a few minutes more, then pour slowly.");

    public static final Method MOKA = new Method("Moka pot")
            .brewer("Pot", "e.g. Bialetti 3-cup")
            .amounts("16", "Water (g)", "150", "1:7", "1:8", "1:10")
            .time("Brew time", "4:00", "")
            .extra(choice("startWater", "Start with", "Hot water", "Cold water"))
            .extra(choice("heat", "Heat", "Low", "Medium", "High"))
            .tip("Fill the basket level without pressing, fill the base with hot water to just "
                    + "below the valve, use low heat, and take it off as soon as it sputters.");

    public static final Method COLD_BREW = new Method("Cold brew")
            .brewer("Vessel", "e.g. Hario Mizudashi")
            .amounts("100", "Water (g)", "800", "1:5", "1:8", "1:12")
            .time("Steep time (h)", "16", " h")
            .extra(choice("steepIn", "Steep in", "Fridge", "Room"))
            .extra(text("dilute", "Serve diluted", "e.g. 1:1 with water or milk"))
            .extra(text("filter", "Filter", "e.g. paper, cloth"))
            .tip("1:5 to 1:8 makes a concentrate to dilute when serving; around 1:12 is ready "
                    + "to drink. Steep 12–24 hours, coarse grind.");

    public static final Method OTHER = new Method("Other")
            .brewer("Brewer", "e.g. Clever Dripper")
            .temp("93")
            .amounts("15", "Water (g)", "250", "1:15", "1:16");

    public static final Method[] ALL = {ESPRESSO, POUR_OVER, AEROPRESS, FRENCH_PRESS, MOKA, COLD_BREW, OTHER};

    private Methods() {}

    /** The method with this name; for an empty or unknown name, the plain Other layout. */
    public static Method get(String name) {
        for (Method m : ALL) if (m.name.equalsIgnoreCase(name == null ? "" : name.trim())) return m;
        return OTHER;
    }

    /** Maps what the first versions stored as free text ("V60", "Chemex") onto a method. */
    public static String kindOf(String old) {
        String t = old == null ? "" : old.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return "";
        for (Method m : ALL) if (m.name.equalsIgnoreCase(t)) return m.name;
        if (t.contains("espresso")) return ESPRESSO.name;
        if (t.contains("aero")) return AEROPRESS.name;
        if (t.contains("moka")) return MOKA.name;
        if (t.contains("cold")) return COLD_BREW.name;
        if (t.contains("french") || t.contains("press")) return FRENCH_PRESS.name;
        if (t.matches(".*(v60|kalita|chemex|origami|april|pour|filter|hario|melitta|wave|switch|drip).*")) {
            return POUR_OVER.name;
        }
        return OTHER.name;
    }

    /** "28" with unit " s" becomes "28 s"; anything that is not a plain number stays as typed. */
    public static String show(String value, String unit) {
        String v = value == null ? "" : value.trim();
        if (v.isEmpty() || unit.isEmpty()) return v;
        return v.matches("[0-9.,\\s–-]+") ? v + unit : v;
    }

    /** "Shot time (s)" becomes "Shot time", for the read-only screen where units follow values. */
    public static String plain(String label) {
        return label.replaceAll("\\s*\\([^)]*\\)$", "");
    }

    /** 34.0 becomes "34", 42.5 stays "42.5". */
    public static String number(double v) {
        double r = Math.round(v * 10) / 10.0;
        return r == Math.floor(r) ? String.valueOf((long) r) : String.valueOf(r);
    }

    /** The brew as one line, for the shared text list. */
    public static String summary(Brew b) {
        Method m = get(b.method);
        List<String> parts = new ArrayList<>();
        parts.add(Bean.joinDots(b.method, b.brewer));
        if (m.hasTemp) parts.add(b.tempLabel());
        parts.add(b.grind);
        String amounts = amounts(b);
        parts.add(amounts);
        parts.add(show(b.time, m.timeUnit));
        for (Field f : m.extras) {
            String v = b.extras.get(f.id);
            if (v != null && !v.isEmpty()) parts.add(plain(f.label).toLowerCase(Locale.ROOT) + " " + show(v, f.unit));
        }
        return Bean.joinDots(parts.toArray(new String[0]));
    }

    /** "18 → 36 g (1:2)", or what is known of it. */
    public static String amounts(Brew b) {
        double d = Bean.firstNumber(b.dose), w = Bean.firstNumber(b.water);
        if (d > 0 && w > 0) return number(d) + " → " + number(w) + " g (" + b.ratio() + ")";
        if (d > 0) return number(d) + " g";
        return "";
    }

    public static void keepOnly(Map<String, String> extras, Method m) {
        extras.keySet().removeIf(id -> m.field(id) == null);
    }
}
