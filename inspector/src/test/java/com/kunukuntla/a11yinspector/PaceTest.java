package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PaceTest {

    @Test
    public void aQuickPhoneWaitsAsAlways() {
        assertEquals(500, Pace.tickWait(0, 0));
        assertEquals(500, Pace.tickWait(80, 0));
        assertEquals(500, Pace.tickWait(120, 90)); // a box ticked in 90 ms
        assertEquals(500, Pace.tickWait(250, 166));
    }

    @Test
    public void aSlowerPhoneWaitsLongerBeforeTheLabelClick() {
        assertEquals(1200, Pace.tickWait(600, 0)); // the page took 0.6 s to read
        assertEquals(1500, Pace.tickWait(100, 500)); // a box took 0.5 s to read ☑
        assertEquals(2100, Pace.tickWait(600, 700)); // the longer of the two
    }

    @Test
    public void neverMoreThan3Seconds() {
        assertEquals(3000, Pace.tickWait(5000, 0));
        assertEquals(3000, Pace.tickWait(0, 2500));
    }

    @Test
    public void allAtOnceWaitsWhileBoxesKeepTicking() {
        assertEquals(2000, Pace.burstQuiet(500));
        assertEquals(3000, Pace.burstQuiet(3000));
    }

    @Test
    public void looksAfterARunNeverTakeMoreThanAQuarterOfTheTime() {
        assertEquals(500, Pace.lookEvery(20));
        assertEquals(500, Pace.lookEvery(166));
        assertEquals(1800, Pace.lookEvery(600));
    }
}
