package com.kunukuntla.a11yinspector;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the 📋 Report card colours its text (the text itself is left as it is - Share, Copy and
 * Save give it unchanged): its first line (what came of it) bold and larger, the headings
 * ("STEPS", "WINDOWS (3)") in gold, the times at the start of a step ("0.180 s") dimmed, ✓ in
 * green, ✗ in red, ⚠ in orange. Plain Java, so it can be tested without a phone.
 */
final class ReportText {

    private ReportText() {
    }

    static final int LEAD = 1, HEADING = 2, TIME = 3, GOOD = 4, BAD = 5, WARN = 6;
    /** Past this many lines the rest is left plain (a deep scan's element tree can be very long). */
    static final int MAX_LINES = 600;

    /** The marks for {@code text}: each {start, end, kind}, in order. */
    static List<int[]> marks(String text) {
        List<int[]> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        boolean lead = false;
        int from = 0, lines = 0;
        while (from < text.length() && lines < MAX_LINES) {
            int nl = text.indexOf('\n', from);
            int end = nl < 0 ? text.length() : nl;
            String line = text.substring(from, end);
            if (!lead && !line.trim().isEmpty()) {
                lead = true;
                out.add(new int[] {from, end, LEAD});
            } else if (heading(line)) {
                out.add(new int[] {from, end, HEADING});
            } else {
                int t = time(line);
                if (t > 0) {
                    int lead0 = 0;
                    while (line.charAt(lead0) == ' ') lead0++;
                    out.add(new int[] {from + lead0, from + t, TIME});
                }
            }
            for (int i = 0; i < line.length(); i++) {
                char ch = line.charAt(i);
                int kind = ch == '✓' || ch == '✔' ? GOOD : ch == '✗' || ch == '✘' ? BAD : ch == '⚠' ? WARN : 0;
                if (kind != 0) out.add(new int[] {from + i, from + i + 1, kind});
            }
            lines++;
            from = end + 1;
        }
        return out;
    }

    /**
     * A heading: not indented, and up to any "(" in capitals - at least three capital letters, no
     * small ones ("STEPS", "⚡ FAST TICK", "WINDOWS (3)", "ACTIONS ACCEPTED (how many ...)").
     */
    static boolean heading(String line) {
        if (line.isEmpty() || Character.isWhitespace(line.charAt(0))) return false;
        int paren = line.indexOf('(');
        String head = (paren < 0 ? line : line.substring(0, paren)).trim();
        if (head.length() < 4) return false;
        int capitals = 0;
        for (int i = 0; i < head.length(); i++) {
            char ch = head.charAt(i);
            if (ch >= 'a' && ch <= 'z') return false;
            if (ch >= 'A' && ch <= 'Z') capitals++;
        }
        return capitals >= 3;
    }

    /** Where a step's time ends (" 0.180 s  row 1 ..." → just after the "s"); 0 when the line has none. */
    static int time(String line) {
        int i = 0, n = line.length();
        while (i < n && line.charAt(i) == ' ') i++;
        int digits = i;
        while (i < n && Character.isDigit(line.charAt(i))) i++;
        if (i == digits || i >= n || line.charAt(i) != '.') return 0;
        i++;
        int decimals = i;
        while (i < n && Character.isDigit(line.charAt(i))) i++;
        if (i == decimals || i + 1 >= n || line.charAt(i) != ' ' || line.charAt(i + 1) != 's') return 0;
        if (i + 2 < n && Character.isLetterOrDigit(line.charAt(i + 2))) return 0; // "0.5 sec..." is not a step's time
        return i + 2;
    }
}
