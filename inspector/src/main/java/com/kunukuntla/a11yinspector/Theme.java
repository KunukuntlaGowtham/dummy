package com.kunukuntla.a11yinspector;

/**
 * The app screen's colours, as a theme you choose (⚙ Settings → 🎨 Colour theme): Temple Gold
 * (black and saffron gold, as it always was), Peacock Blue, Tulasi Green, Maroon Silk, Lotus
 * Pink, or Sandal Light (cream and saffron, a light screen). Each has its page, its cards, its
 * accent (what is gold in Temple Gold: the raised card, the chosen tab, the switches, the name's
 * letters), and its own dawn over the seven hills in the header. The round buttons over the TTD
 * page and the intro keep their black and gold. Plain Java (colours as ints), so it can be tested.
 */
final class Theme {

    final String key, name;
    /** A dark screen (light letters on dark), or a light one. */
    final boolean dark;
    /** The page, and the middle of its wash (page → wash middle → page). */
    final int bg, washMid;
    /** A card (its fill lit from above: top → bottom), and a flat one. */
    final int cardTop, cardBottom, card;
    /** The thin lines between rows; boxes you type in (and a segmented choice's track); a chip's fill. */
    final int line, field, chip;
    /** The bottom bar (top → bottom). */
    final int barTop, barBottom;
    /** Main text, secondary text. */
    final int text, text2;
    /**
     * The accent as a fill (the raised card, the chosen tab, a switch turned on): its middle, its
     * light top and deep bottom (gradients), the layer under a raised accent card, and the letters
     * on it. On a light screen the deep {@code accentUnder} is also the accent's colour for words
     * ({@link #accentText}).
     */
    final int accent, accentLight, accentDeep, accentUnder, onAccent;
    /** The big name's letters, top to bottom ("Gowtham" in the header). */
    final int titleTop, titleMid, titleBottom;
    /** The warm light behind lit things (the name's glow, ఓం నమో వేంకటేశాయ's). */
    final int glow;
    /** The header's dawn: the sky, top to bottom (its last fades into the page); the far and near hills. */
    final int[] sky;
    final int hillFar, hillNear;
    /** Stars in the header's sky (none on a light one). */
    final boolean stars;
    /** Status: good, to fix, to check. */
    final int green, red, orange;

    private Theme(String key, String name, boolean dark, int bg, int washMid, int cardTop, int cardBottom, int card,
                  int line, int field, int chip, int barTop, int barBottom, int text, int text2,
                  int accent, int accentLight, int accentDeep, int accentUnder, int onAccent,
                  int titleTop, int titleMid, int titleBottom, int glow, int[] sky, int hillFar, int hillNear) {
        this.key = key;
        this.name = name;
        this.dark = dark;
        this.bg = bg;
        this.washMid = washMid;
        this.cardTop = cardTop;
        this.cardBottom = cardBottom;
        this.card = card;
        this.line = line;
        this.field = field;
        this.chip = chip;
        this.barTop = barTop;
        this.barBottom = barBottom;
        this.text = text;
        this.text2 = text2;
        this.accent = accent;
        this.accentLight = accentLight;
        this.accentDeep = accentDeep;
        this.accentUnder = accentUnder;
        this.onAccent = onAccent;
        this.titleTop = titleTop;
        this.titleMid = titleMid;
        this.titleBottom = titleBottom;
        this.glow = glow;
        this.sky = sky;
        this.hillFar = hillFar;
        this.hillNear = hillNear;
        this.stars = dark;
        this.green = dark ? 0xFF32D74B : 0xFF1B8A3C;
        this.red = dark ? 0xFFFF453A : 0xFFD32F2F;
        this.orange = dark ? 0xFFFF9F0A : 0xFFC25E00;
    }

    static final Theme GOLD = new Theme("gold", "Temple Gold", true,
            0xFF0B0B0E, 0xFF15141A, 0xFF1D1C23, 0xFF141418, 0xFF17171C,
            0xFF26262D, 0xFF1F1F26, 0xFF1C1B21, 0xFF1A191F, 0xFF121216, 0xFFF5F5F7, 0xFF9C9CA6,
            0xFFFFB81C, 0xFFFFD25E, 0xFFF59E00, 0xFF9C5A00, 0xFF17130A,
            0xFFFFF0B0, 0xFFFFC233, 0xFFE08A00, 0xFFFF9A00,
            new int[] {0xFF07070C, 0xFF140E24, 0xFF3A1C3E, 0xFF8A3A2A, 0xFF0B0B0E}, 0xFF7E4366, 0xFF120A12);

    static final Theme PEACOCK = new Theme("peacock", "Peacock Blue", true,
            0xFF060A12, 0xFF0C1422, 0xFF13202F, 0xFF0C1520, 0xFF101A27,
            0xFF1F2D3F, 0xFF15212F, 0xFF122033, 0xFF122030, 0xFF0A121C, 0xFFF1F7FC, 0xFF8EA4BA,
            0xFF2EC4E8, 0xFF8BE3F7, 0xFF1490C0, 0xFF0B5476, 0xFF03141C,
            0xFFD6F6FF, 0xFF5AD2F0, 0xFF1A8DC0, 0xFF14A8D8,
            new int[] {0xFF03060E, 0xFF07152B, 0xFF0F3552, 0xFF1D6A7E, 0xFF060A12}, 0xFF27506A, 0xFF050E18);

    static final Theme TULASI = new Theme("tulasi", "Tulasi Green", true,
            0xFF060C09, 0xFF0C1811, 0xFF13211A, 0xFF0C1610, 0xFF101C15,
            0xFF1E2E25, 0xFF14221A, 0xFF12201A, 0xFF13201A, 0xFF0A120E, 0xFFF0F8F2, 0xFF8EAA98,
            0xFF34D399, 0xFF8EF0C4, 0xFF10A36A, 0xFF0A5C3B, 0xFF03140C,
            0xFFDDFBEA, 0xFF58E0A6, 0xFF13A36B, 0xFF22C080,
            new int[] {0xFF040906, 0xFF081B12, 0xFF123F2A, 0xFF4B7A2E, 0xFF060C09}, 0xFF2E5A3E, 0xFF051009);

    static final Theme MAROON = new Theme("maroon", "Maroon Silk", true,
            0xFF10060A, 0xFF1E0B12, 0xFF2A1019, 0xFF1A0A10, 0xFF220D15,
            0xFF3A1A25, 0xFF2A121B, 0xFF26101A, 0xFF26101A, 0xFF16080D, 0xFFFFF5F2, 0xFFC09AA3,
            0xFFFFC14D, 0xFFFFDC8A, 0xFFE69A17, 0xFF8A4B00, 0xFF2A0A10,
            0xFFFFF3C4, 0xFFFFC94D, 0xFFE08A00, 0xFFFF8A3D,
            new int[] {0xFF0A0306, 0xFF240A18, 0xFF4E1426, 0xFF9A3A2A, 0xFF10060A}, 0xFF7A2F45, 0xFF14050A);

    static final Theme LOTUS = new Theme("lotus", "Lotus Pink", true,
            0xFF0D070F, 0xFF1A0E1D, 0xFF251727, 0xFF170D19, 0xFF1F1221,
            0xFF35233A, 0xFF24172A, 0xFF221527, 0xFF221527, 0xFF130A15, 0xFFFDF3FA, 0xFFB497B0,
            0xFFFF7EB6, 0xFFFFB6D5, 0xFFE0508E, 0xFF7E2550, 0xFF210713,
            0xFFFFE4F0, 0xFFFF8DC0, 0xFFD94585, 0xFFFF5FA2,
            new int[] {0xFF07040B, 0xFF1A0D2A, 0xFF481C4C, 0xFFA2456A, 0xFF0D070F}, 0xFF6E3B70, 0xFF110812);

    static final Theme SANDAL = new Theme("sandal", "Sandal Light", false,
            0xFFF7F0E3, 0xFFF1E6D3, 0xFFFFFCF5, 0xFFFBF3E6, 0xFFFFFAF1,
            0xFFE6D8C0, 0xFFEFE3CF, 0xFFFFF7EA, 0xFFFFFAF1, 0xFFF4EAD9, 0xFF2B1D0E, 0xFF6F5B45,
            0xFFF0A030, 0xFFFFC46B, 0xFFE08A10, 0xFF8A4300, 0xFF2B1500,
            0xFFD97800, 0xFFA84A00, 0xFF7C2D12, 0xFFFFA726,
            new int[] {0xFFFFF7EC, 0xFFFFE9CC, 0xFFFFD3A3, 0xFFF6B27E, 0xFFF7F0E3}, 0xFFF0CDB0, 0xFFC98E6C);

    /** All of them, in the order they are offered. */
    static final Theme[] ALL = {GOLD, PEACOCK, TULASI, MAROON, LOTUS, SANDAL};

    /** The theme saved as {@code key} (Temple Gold for none or one not known). */
    static Theme byKey(String key) {
        for (Theme t : ALL) if (t.key.equals(key)) return t;
        return GOLD;
    }

    /** The theme chosen on this phone (⚙ Settings → 🎨 Colour theme). */
    static Theme of(android.content.Context c) {
        return byKey(c.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getString("theme", "gold"));
    }

    // ---- what follows from the colours above ------------------------------------------------

    /** A card's thin edge, bright along its top: the accent catching the light. */
    int rim() {
        return dark ? a(0x99, mix(accentLight, accent, 0.4f)) : a(0x99, accentDeep);
    }

    /** The accent at {@code alpha} (0..255). */
    int accentAt(int alpha) {
        return a(alpha, accent);
    }

    /** "›" at a row's end. */
    int chevron() {
        return mix(text2, bg, 0.45f);
    }

    /** A switch's track when off. */
    int switchOff() {
        return mix(field, text2, dark ? 0.22f : 0.38f);
    }

    /** Words and thin lines in the accent on the page: the accent itself on a dark screen, its deepest on a light one. */
    int accentText() {
        return dark ? accent : accentUnder;
    }

    /** ఓం నమో వేంకటేశాయ and the like: gold letters on the header. */
    int omText() {
        return dark ? a(0xE6, accentLight) : accentUnder;
    }

    /** A glow behind letters at {@code alpha} (a light screen gets less of it). */
    int glowAt(int alpha) {
        return a(dark ? alpha : alpha / 2, glow);
    }

    /** The small drawn things in the accent (the divider's lotus, a section's lotus, a flow's links): opaque. */
    int ornament() {
        return dark ? mix(accentLight, accent, 0.4f) : accentDeep;
    }

    /** The colour {@code c} at {@code alpha} (0..255). */
    static int a(int alpha, int c) {
        return (Math.max(0, Math.min(255, alpha)) << 24) | (c & 0xFFFFFF);
    }

    /** {@code x} moved {@code k} (0..1) of the way to {@code y} (colours, with their alpha). */
    static int mix(int x, int y, float k) {
        k = Math.max(0f, Math.min(1f, k));
        int xa = x >>> 24, xr = (x >> 16) & 0xFF, xg = (x >> 8) & 0xFF, xb = x & 0xFF;
        int ya = y >>> 24, yr = (y >> 16) & 0xFF, yg = (y >> 8) & 0xFF, yb = y & 0xFF;
        return (Math.round(xa + (ya - xa) * k) << 24) | (Math.round(xr + (yr - xr) * k) << 16)
                | (Math.round(xg + (yg - xg) * k) << 8) | Math.round(xb + (yb - xb) * k);
    }

    /** How far apart two opaque colours read (WCAG contrast ratio, 1 to 21). */
    static double contrast(int x, int y) {
        double lx = luminance(x), ly = luminance(y);
        return (Math.max(lx, ly) + 0.05) / (Math.min(lx, ly) + 0.05);
    }

    private static double luminance(int c) {
        return 0.2126 * channel((c >> 16) & 0xFF) + 0.7152 * channel((c >> 8) & 0xFF) + 0.0722 * channel(c & 0xFF);
    }

    private static double channel(int v) {
        double s = v / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }
}
