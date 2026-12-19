package com.kunukuntla.a11yinspector;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The account check: the full check (which alone can sign out or lock) every 4 hours, and in
 * between at most the quiet renewal of the hour-long token.
 */
public class AccountCheckTest {

    static final long MIN = 60_000L, HOUR = 60 * MIN;
    static final long T0 = 1_766_000_000_000L; // some moment; the token from a check lasts an hour

    static long tokenEnds(long checkedAt) {
        return checkedAt / 1000 + 3600;
    }

    @Test
    public void fourHoursBetweenChecks() {
        assertEquals(4 * HOUR, Auth.CHECK_EVERY_MS);
    }

    @Test
    public void justCheckedNothingToDo() {
        assertEquals(Auth.NOTHING, Auth.due(T0 + MIN, T0, tokenEnds(T0)));
        assertEquals(Auth.NOTHING, Auth.due(T0 + 50 * MIN, T0, tokenEnds(T0)));
    }

    @Test
    public void tokenEndingIsOnlyRenewedQuietly() {
        // 2 minutes before the hour-long token ends, and long after it ended - still no full check.
        assertEquals(Auth.RENEW, Auth.due(T0 + 58 * MIN, T0, tokenEnds(T0)));
        assertEquals(Auth.RENEW, Auth.due(T0 + 2 * HOUR, T0, tokenEnds(T0)));
        assertEquals(Auth.RENEW, Auth.due(T0 + 4 * HOUR - MIN, T0, tokenEnds(T0)));
        // Renewed at 1 h: nothing more until that token ends too.
        long renewed = T0 + HOUR;
        assertEquals(Auth.NOTHING, Auth.due(renewed + 30 * MIN, T0, tokenEnds(renewed)));
    }

    @Test
    public void fullCheckAfterFourHoursEvenWithAFreshToken() {
        long renewed = T0 + 3 * HOUR + 50 * MIN; // a quiet renewal 10 minutes before
        assertEquals(Auth.CHECK, Auth.due(T0 + 4 * HOUR, T0, tokenEnds(renewed)));
        assertEquals(Auth.CHECK, Auth.due(T0 + 9 * HOUR, T0, tokenEnds(T0)));
    }

    @Test
    public void neverCheckedOrClockMovedBackChecks() {
        assertEquals(Auth.CHECK, Auth.due(T0, 0, tokenEnds(T0)));            // updated from an older build
        assertEquals(Auth.CHECK, Auth.due(T0 - 10 * MIN, T0, tokenEnds(T0))); // clock set back 10 min
        assertEquals(Auth.NOTHING, Auth.due(T0 - 2 * MIN, T0, tokenEnds(T0))); // a small clock wobble is fine
    }

    @Test
    public void newPersonRefusalsSayWhatToDo() {
        assertTrue(Auth.explain("Signups not allowed for this instance").contains("Allow new users to sign up"));
        assertTrue(Auth.explain("Database error saving new user").contains("approval.sql"));
        assertTrue(Auth.explain("Email not confirmed").contains("link in the email"));
        assertEquals("Invalid login credentials", Auth.explain("Invalid login credentials"));
    }
}
