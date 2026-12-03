package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ReadyCheckTest {

    /** Thursday 3 December 2026. */
    private static final long TODAY = DayPick.epochDay(3, 12, 2026);

    @Test
    public void savedDate() {
        assertEquals(ReadyCheck.DATE_NONE, ReadyCheck.dateState("", TODAY));
        assertEquals(ReadyCheck.DATE_NONE, ReadyCheck.dateState(null, TODAY));
        assertEquals(ReadyCheck.DATE_NONE, ReadyCheck.dateState("  ", TODAY));
        assertEquals(ReadyCheck.DATE_UNREADABLE, ReadyCheck.dateState("soon", TODAY));
        assertEquals(ReadyCheck.DATE_UNREADABLE, ReadyCheck.dateState("31/2/2027", TODAY)); // no such day
        assertEquals(ReadyCheck.DATE_PAST, ReadyCheck.dateState("2/12/2026", TODAY));
        assertEquals(ReadyCheck.DATE_PAST, ReadyCheck.dateState("15/10/2026", TODAY));
        assertEquals(ReadyCheck.DATE_OK, ReadyCheck.dateState("3/12/2026", TODAY)); // today itself
        assertEquals(ReadyCheck.DATE_OK, ReadyCheck.dateState("12/12/2026", TODAY));
        assertEquals(ReadyCheck.DATE_OK, ReadyCheck.dateState("5/1/2027", TODAY));
    }

    @Test
    public void dateInWords() {
        assertEquals("Sat 12 Dec 2026", ReadyCheck.dateText("12/12/2026"));
        assertEquals("soon", ReadyCheck.dateText("soon"));
    }

    @Test
    public void summaryAndChip() {
        assertEquals("Ready to book", ReadyCheck.summary(0, 0));
        assertEquals("2 to fix first", ReadyCheck.summary(2, 1));
        assertEquals("3 to check", ReadyCheck.summary(0, 3));
        assertEquals("✓ Ready", ReadyCheck.chip(0, 0));
        assertEquals("✗ 1 to fix", ReadyCheck.chip(1, 4));
        assertEquals("⚠ 2 to check", ReadyCheck.chip(0, 2));
    }

    @Test
    public void phoneClock() {
        assertEquals("The phone's clock is right", ReadyCheck.clockText(200));
        assertEquals("The phone's clock is right", ReadyCheck.clockText(-499));
        assertEquals("The phone's clock is 1.2 s ahead", ReadyCheck.clockText(1234));
        assertEquals("The phone's clock is 2.5 s behind", ReadyCheck.clockText(-2500));
    }

    @Test
    public void times() {
        assertEquals("30 s", ReadyCheck.timeoutText(30_000));
        assertEquals("15 s", ReadyCheck.timeoutText(15_000));
        assertEquals("2 min", ReadyCheck.timeoutText(120_000));
        assertEquals("10 min", ReadyCheck.timeoutText(600_000));
        assertEquals("1 h", ReadyCheck.timeoutText(3_600_000));
        assertEquals("just now", ReadyCheck.agoText(30_000));
        assertEquals("5 min ago", ReadyCheck.agoText(5 * 60_000));
        assertEquals("3 hours ago", ReadyCheck.agoText(3 * 3_600_000L));
    }

    @Test
    public void timeZones() {
        assertEquals("GMT+05:30", ReadyCheck.zoneText(ReadyCheck.IST_MS));
        assertEquals("GMT+04:00", ReadyCheck.zoneText(4 * 3_600_000));
        assertEquals("GMT-05:00", ReadyCheck.zoneText(-5 * 3_600_000));
        assertEquals("GMT+00:00", ReadyCheck.zoneText(0));
        assertEquals(19_800_000, ReadyCheck.IST_MS);
    }

    @Test
    public void buttonsTheAdminTurnedOff() {
        String[] keys = {"tick", "delete"};
        String[] icons = {"☑", "🗑"};
        String[] names = {"Tick", "Delete"};
        assertEquals("", ReadyCheck.offNames(",", keys, icons, names));
        assertEquals("", ReadyCheck.offNames("", keys, icons, names));
        assertEquals("☑ Tick, ⚡ Fast", ReadyCheck.offNames(",tick,fast,", keys, icons, names));
        assertEquals("🗑 Delete, other", ReadyCheck.offNames(",delete,other,delete,", keys, icons, names));
    }

    @Test
    public void phonesThatCloseApps() {
        assertEquals("Xiaomi / Redmi / POCO", ReadyCheck.autostartBrand("Xiaomi"));
        assertEquals("Realme", ReadyCheck.autostartBrand("realme"));
        assertEquals("Vivo", ReadyCheck.autostartBrand("vivo"));
        assertEquals("OnePlus", ReadyCheck.autostartBrand("OnePlus"));
        assertNull(ReadyCheck.autostartBrand("samsung"));
        assertNull(ReadyCheck.autostartBrand("Google"));
        assertNull(ReadyCheck.autostartBrand(null));
    }
}
