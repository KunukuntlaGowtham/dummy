package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class ThemeTest {

    /** Readable: at least WCAG AA (4.5 : 1) for ordinary text. */
    private static void readable(String what, Theme t, int fore, int back) {
        double r = Theme.contrast(fore, back);
        assertTrue(t.name + ": " + what + " " + String.format("%.2f", r), r >= 4.5);
    }

    @Test
    public void everyThemeReadsWell() {
        for (Theme t : Theme.ALL) {
            readable("text on the page", t, t.text, t.bg);
            readable("text on a card", t, t.text, t.cardTop);
            readable("grey text on the page", t, t.text2, t.bg);
            readable("grey text on a card", t, t.text2, t.cardTop);
            readable("letters on the accent", t, t.onAccent, t.accent);
            readable("letters on the accent's light top", t, t.onAccent, t.accentLight);
            readable("letters on the accent's deep bottom", t, t.onAccent, t.accentDeep);
            readable("accent words on the page", t, t.accentText(), t.bg);
            readable("accent words on a card", t, t.accentText(), t.cardTop);
            readable("text in a chip", t, t.text, t.chip);
            assertEquals(t.name + ": the sky's last colour fades into the page", t.bg, t.sky[t.sky.length - 1]);
            assertEquals(t.name + ": a dark theme has stars, a light one none", t.dark, t.stars);
        }
    }

    @Test
    public void keysAndNamesAreOneEach() {
        Set<String> keys = new HashSet<>(), names = new HashSet<>();
        for (Theme t : Theme.ALL) {
            assertTrue(keys.add(t.key));
            assertTrue(names.add(t.name));
            assertSame(t, Theme.byKey(t.key));
        }
        assertSame("unknown: Temple Gold", Theme.GOLD, Theme.byKey("nope"));
        assertSame(Theme.GOLD, Theme.byKey(null));
        assertSame("Temple Gold first: as the app always looked", Theme.GOLD, Theme.ALL[0]);
    }

    @Test
    public void mixAndAlpha() {
        assertEquals(0x80FFB81C, Theme.a(0x80, 0xFFFFB81C));
        assertEquals(0xFF808080, Theme.mix(0xFF000000, 0xFFFFFFFF, 0.5f));
        assertEquals(0xFF000000, Theme.mix(0xFF000000, 0xFFFFFFFF, 0f));
        assertEquals(0xFFFFFFFF, Theme.mix(0xFF000000, 0xFFFFFFFF, 1f));
        assertEquals(21.0, Theme.contrast(0xFF000000, 0xFFFFFFFF), 0.01);
    }
}
