package com.kunukuntla.a11yinspector;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fills the slot page straight through accessibility: picks the option you typed in the
 * dropdown, picks the date in the calendar (moving month by month with its arrows when the
 * date isn't shown), ticks the checkbox, picks the radio button, and presses Continue. On
 * the sevak page that follows it ticks the sevaks until Continue turns on and presses it.
 */
final class Booker {

    interface Listener {
        void done(String summary, String log);
    }

    static final class Plan {
        /**
         * What to choose in each dropdown, in the page's order: Seva State, Seva Location, Seva
         * Name, Seva Type - a few of the option's words; empty = keep what the page has.
         */
        final String[] pick = {"", "", "", ""};
        String radio = "";
        int day, month, year;

        boolean hasPick() {
            for (String p : pick) if (!p.isEmpty()) return true;
            return false;
        }

        /** "Tirumala · Srivari Seva" - what is asked for, or "" when nothing is. */
        String picksText() {
            StringBuilder sb = new StringBuilder();
            for (String p : pick) if (!p.isEmpty()) sb.append(sb.length() == 0 ? "" : " · ").append(p);
            return sb.toString();
        }
    }

    /** The four dropdowns of page 2, top to bottom (the words the page draws in each box). */
    static final String[] LEVELS = {"Seva State", "Seva Location", "Seva Name", "Seva Type"};

    /**
     * What each dropdown holds unless you choose otherwise (the values the page starts with): a
     * page showing another choice is put back to these; one showing them is left alone.
     */
    static final String[] DEFAULT_PICKS = {"Andhra Pradesh", "Tirumala", "Srivari Seva", "Tirumala (Both Female and Male)"};

    /**
     * Go's saved dropdown choices (book_pick0..3) into the plan - the defaults where nothing was
     * saved; a box saved empty means "keep what the page has".
     */
    static void loadPicks(android.content.SharedPreferences sp, Plan plan) {
        for (int i = 0; i < LEVELS.length; i++) plan.pick[i] = sp.getString("book_pick" + i, DEFAULT_PICKS[i]);
    }

    private static final Pattern MONTH_ID = Pattern.compile("(\\d{1,2})/(\\d{4})");

    private final AccessibilityService service;
    private final Handler handler = Safe.main("📅 Book");
    private final Listener listener;
    private final StringBuilder log = new StringBuilder();
    private final StringBuilder done = new StringBuilder();
    private boolean running;
    private int gen;
    private long start;
    private Plan plan;

    Booker(AccessibilityService service, Listener listener) {
        this.service = service;
        this.listener = listener;
    }

    boolean isRunning() {
        return running;
    }

    /**
     * Go and Tick linked: at the sevak page Book stops and hands over (Tick ticks the sevaks
     * and clears each pop-up) instead of ticking them itself. Read when it gets there, so it
     * can be switched on or off while Book runs.
     */
    private boolean handOver;
    /** This run got past the slot page (to the sevak page or the next screen): Tick may go on. */
    private boolean handedOver;

    void setHandOver(boolean on) {
        handOver = on;
    }

    boolean handedOver() {
        return handedOver;
    }

    /** On the sevak page: hand over to Tick when linked, else tick the sevaks here as before. */
    /** This run started on the sevak page itself (no page change to wait for before Tick). */
    private boolean startedOnSevaks;

    boolean startedOnSevaks() {
        return startedOnSevaks;
    }

    private void atSevakPage(String how) {
        if (handOver) {
            handedOver = true;
            startedOnSevaks = how.startsWith("started");
            log("sevak page: " + how + " - handing over to Tick (Go and Tick linked)");
            stop("At the sevak page - Tick goes on from here");
            return;
        }
        sevaks();
    }

    void start(Plan p) {
        if (running) return;
        secondPass = false;
        running = true;
        gen++;
        plan = p;
        sevakPage = false;
        handedOver = false;
        startedOnSevaks = false;
        start = SystemClock.uptimeMillis();
        log.setLength(0);
        done.setLength(0);
        log("Book: dropdowns \"" + p.picksText() + "\", date " + p.day + "/" + p.month + "/" + p.year
                + (p.radio.isEmpty() ? "" : ", radio \"" + p.radio + "\""));
        later(() -> pickOption(0), 50);
    }

    /**
     * Page 2 again (the retry's second pass): the dropdown and the date are still chosen, so
     * only what follows them - the slot if it was reset, the checkbox, Continue - the same way
     * as after the date on the first pass.
     */
    void finishPage(Plan p) {
        if (running) return;
        running = true;
        gen++;
        plan = p;
        sevakPage = false;
        handedOver = false;
        startedOnSevaks = false;
        start = SystemClock.uptimeMillis();
        log.setLength(0);
        done.setLength(0);
        log("Page 2 again: only the checkbox, then Continue (option, date and slot still chosen)");
        secondPass = true;
        later(this::afterDate, 30);
    }

    void stop(String why) {
        if (!running) return;
        running = false;
        gen++;
        log("END: " + why);
        String summary = why + (done.length() == 0 ? "" : "\n" + done);
        listener.done(summary, "A11y Inspector - Book run\n=========================\n" + summary
                + "\n\nSTEPS\n" + log);
    }

    // ---- 1) the dropdowns: Seva State, Seva Location, Seva Name, Seva Type ---------------

    /** The dropdown opened last and when (one click each: a second would close it again). */
    private int openedLevel = -1;
    private long openedAt;

    private void pickOption(int tries) {
        openedLevel = -1;
        pickLevel(0, 0, false);
    }

    /**
     * From dropdown {@code level} on: each one something is asked for in, top to bottom (a
     * choice above changes the list below it). One already holding what you asked for - all
     * your words in its value - is left as it is; the others are opened and the option clicked.
     */
    private void pickLevel(int level, int tries, boolean changed) {
        while (level < LEVELS.length && plan.pick[level].isEmpty()) level++;
        if (level >= LEVELS.length) {
            if (!changed) {
                log("dropdowns: nothing asked - left as the page has them");
                pickDate(0, 0);
            } else {
                // The calendar redraws for the new choice: a pause, then until its days hold still
                // (its old days are still on screen at first - a date picked then is lost).
                later(() -> waitCalendar(0, -1), 400);
            }
            return;
        }
        int lv = level;
        String want = plan.pick[lv], name = LEVELS[lv];
        AccessibilityNodeInfo field = fieldFor(service, lv);
        if (field == null) {
            if (isSevakPage()) {
                log("dropdowns: none - this is the sevak page");
                atSevakPage("started on it");
                return;
            }
            if (tries >= 12) { // 1 s: the page may still be drawing
                stop("✗ No \"" + name + "\" dropdown on this page");
                return;
            }
            later(() -> pickLevel(lv, tries + 1, changed), 80);
            return;
        }
        String cur = Page.label(field);
        if (satisfied(cur, want)) {
            log(name + ": already \"" + cur + "\" - kept");
            openedLevel = -1;
            done.append("✓ ").append(name).append(": ").append(cur).append('\n');
            pickLevel(lv + 1, 0, changed);
            return;
        }
        java.util.List<AccessibilityNodeInfo> items = itemsBelow(service, field);
        java.util.List<String> texts = labels(items);
        int at = bestOption(texts, want);
        if (at < 0) {
            if (!items.isEmpty() && tries >= 3 || tries >= 16) {
                stop(items.isEmpty() ? "✗ " + name + " didn't open"
                        : "✗ " + name + " \"" + want + "\" not found. Its options: " + String.join(" | ", texts));
                return;
            }
            long now = SystemClock.uptimeMillis();
            if (openedLevel != lv || items.isEmpty() && now - openedAt > 700) {
                if (!field.isVisibleToUser()) {
                    // Scrolled out of view: brought on screen first, then opened.
                    log(name + ": bringing it on screen");
                    field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
                    later(() -> pickLevel(lv, tries + 1, changed), 250);
                    return;
                }
                log(name + ": opening it");
                click(field);
                openedLevel = lv;
                openedAt = now;
            }
            later(() -> pickLevel(lv, tries + 1, changed), 80); // the list shows in a moment: look again soon
            return;
        }
        String text = texts.get(at);
        log(name + ": choosing \"" + text + "\"");
        // Clicked where it is - also further down the list, out of view.
        click(items.get(at));
        waitFor(() -> levelChosen(lv, text), 2000, ok -> {
            if (!ok) {
                stop("✗ Chose \"" + text + "\" in " + name + " but it didn't change");
                return;
            }
            log(name + ": \"" + text + "\" chosen ✓");
            openedLevel = -1;
            done.append("✓ ").append(name).append(": ").append(text).append('\n');
            // The list closes and the next dropdown's options follow from this choice.
            waitFor(() -> optionTexts(service).isEmpty(), 1200, closed -> pickLevel(lv + 1, 0, true));
        });
    }

    /** The calendar's days counted every 150 ms until two looks agree (up to 3 s), then the date. */
    private void waitCalendar(int looks, int before) {
        int now = dayCells().size();
        if (now > 0 && now == before || looks >= 20) {
            log("calendar: " + now + " days, settled after " + (looks * 150 + 400) + " ms");
            pickDate(0, 0);
            return;
        }
        later(() -> waitCalendar(looks + 1, now), 150);
    }

    private boolean levelChosen(int level, String text) {
        AccessibilityNodeInfo f = fieldFor(service, level);
        if (f == null) return false;
        String now = norm(Page.label(f)), want = norm(text);
        return !now.isEmpty() && (now.equals(want) || want.startsWith(now) || now.startsWith(want));
    }

    /** Your words are all in what the dropdown shows now: it needs no click. */
    static boolean satisfied(String current, String want) {
        return matchScore(current, want) >= 1;
    }

    /**
     * The option that fits your words best: the same text first, else all your words in it -
     * the shortest such option (the most exact). -1 when none has them all.
     */
    static int bestOption(java.util.List<String> options, String want) {
        int best = -1, bestScore = 0;
        for (int i = 0; i < options.size(); i++) {
            int score = matchScore(options.get(i), want);
            if (score == 0) continue;
            if (score > bestScore || score == bestScore && norm(options.get(i)).length() < norm(options.get(best)).length()) {
                best = i;
                bestScore = score;
            }
        }
        return best;
    }

    private static java.util.List<String> labels(java.util.List<AccessibilityNodeInfo> nodes) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo n : nodes) out.add(Page.label(n));
        return out;
    }

    /**
     * A slot card's choice is on the page (a radio, or its small round unnamed button): a date has
     * been chosen on it. A page 2 that was reset has none, nor its "I hereby declare" checkbox.
     */
    static boolean slotShown(AccessibilityService service) {
        float density = service.getResources().getDisplayMetrics().density;
        int min = Math.round(10 * density), max = Math.round(34 * density), skew = Math.round(6 * density);
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (isRadio(n) && !Page.role(n).toLowerCase(Locale.ROOT).contains("radiogroup")) return true;
            if (!n.isClickable() || !Page.label(n).isEmpty()) continue;
            String cls = String.valueOf(n.getClassName());
            if (!cls.endsWith("Button") || cls.endsWith("ImageButton")) continue;
            Rect r = Page.bounds(n);
            if (r.width() >= min && r.width() <= max && Math.abs(r.width() - r.height()) <= skew) return true;
        }
        return false;
    }

    /** The page's dropdown boxes (its text fields), in page order - also those scrolled out of view. */
    static java.util.List<AccessibilityNodeInfo> dropdownBoxes(AccessibilityService service) {
        java.util.List<AccessibilityNodeInfo> out = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String cls = String.valueOf(n.getClassName());
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (cls.endsWith("EditText") || role.contains("combobox") || role.contains("textfield")) out.add(n);
        }
        return out;
    }

    /**
     * Dropdown {@code level}'s own box: the one with its name drawn inside it ("Seva State");
     * without names, by place (four boxes = the four dropdowns in order; one box = the only one).
     */
    static AccessibilityNodeInfo fieldFor(AccessibilityService service, int level) {
        java.util.List<AccessibilityNodeInfo> boxes = dropdownBoxes(service);
        if (boxes.isEmpty()) return null;
        java.util.List<AccessibilityNodeInfo> all = Page.nodes(service);
        String want = norm(LEVELS[level]);
        for (AccessibilityNodeInfo b : boxes) {
            Rect r = Page.bounds(b);
            if (r.isEmpty()) continue; // scrolled out of view: no place to match its name by
            for (AccessibilityNodeInfo n : all) {
                if (!Page.role(n).toLowerCase(Locale.ROOT).contains("labeltext")) continue;
                Rect lr = Page.bounds(n);
                if (r.contains(lr.centerX(), lr.centerY()) && norm(Page.label(n)).equals(want)) return b;
            }
        }
        if (boxes.size() == LEVELS.length) return boxes.get(level);
        return boxes.size() == 1 ? boxes.get(0) : null;
    }

    /** The options of the list open under {@code field} (the page shows one list at a time, below its box). */
    static java.util.List<AccessibilityNodeInfo> itemsBelow(AccessibilityService service, AccessibilityNodeInfo field) {
        java.util.List<AccessibilityNodeInfo> out = new java.util.ArrayList<>();
        int below = Page.bounds(field).bottom - 8;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (!role.contains("listitem") && !role.contains("option") && !role.contains("menuitem")) continue;
            if (Page.label(n).isEmpty() || Page.bounds(n).top < below) continue;
            out.add(n);
        }
        return out;
    }

    /** 0 no match, 1 every word found in it, 2 the same text. */
    static int matchScore(String label, String want) {
        String l = norm(label), w = norm(want);
        if (l.isEmpty() || w.isEmpty()) return 0;
        if (l.equals(w)) return 2;
        for (String word : w.split(" ")) if (!l.contains(word)) return 0;
        return 1;
    }

    static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replace("…", "").replaceAll("[^a-z0-9]+", " ").trim();
    }

    // ---- 2) the date ----------------------------------------------------------------

    private void pickDate(int moves, int waits) {
        if (plan.day <= 0) {
            log("date: none given - left as it is");
            afterDate();
            return;
        }
        Map<AccessibilityNodeInfo, int[]> cells = dayCells();
        if (cells.isEmpty()) {
            if (isSevakPage()) {
                log("date: no calendar - this is the sevak page");
                atSevakPage("started on it");
                return;
            }
            if (waits < 10) {
                later(() -> pickDate(moves, waits + 1), 200);
                return;
            }
            stop("✗ No calendar on this page");
            return;
        }
        for (Map.Entry<AccessibilityNodeInfo, int[]> e : cells.entrySet()) {
            int[] d = e.getValue();
            if (d[0] == plan.day && d[1] == plan.month && d[2] == plan.year) {
                AccessibilityNodeInfo cell = e.getKey();
                pageBefore = pageTexts();
                // Clear of the page's header first; then, when the day isn't open (green),
                // another by the preference set in the app; then one way after another until
                // the page shows it took the day.
                dayStart = SystemClock.uptimeMillis();
                inView(cell, 0, r -> judgeDay());
                return;
            }
        }
        // Not on the calendar shown: move a month towards it with the arrows.
        int shown = shownMonth(cells);
        int want = plan.year * 12 + plan.month - 1;
        if (moves >= 24) {
            stop("✗ " + dateText() + " not found after 24 months");
            return;
        }
        boolean forward = want > shown;
        AccessibilityNodeInfo arrow = arrow(forward);
        if (arrow == null) {
            stop("✗ " + dateText() + " isn't shown and there's no " + (forward ? "next" : "previous") + " month arrow");
            return;
        }
        // A real tap on the arrow, like on the days (this calendar ignores a plain click);
        // if the month doesn't change, a click is tried too.
        inView(arrow, 0, r -> {
            log("date: " + monthText(shown) + " shown - tapping the " + (forward ? "next" : "previous")
                    + " month arrow at " + r.centerX() + "," + r.centerY());
            tap(r.centerX(), r.centerY());
            waitFor(() -> shownMonth(dayCells()) != shown, 1500, moved -> {
                if (moved) {
                    pickDate(moves + 1, 0);
                    return;
                }
                log("date: the month didn't change - clicking the arrow instead");
                arrow.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                waitFor(() -> shownMonth(dayCells()) != shown, 1500, moved2 -> {
                    if (!moved2) {
                        stop("✗ The calendar didn't move past " + monthText(shown)
                                + " (no " + (forward ? "later" : "earlier") + " months open?)");
                        return;
                    }
                    pickDate(moves + 1, 0);
                });
            });
        });
    }

    /** Our own buttons hidden around the calendar's screenshot (set by the service). */
    private Consumer<Boolean> hideOverlays = on -> { };

    void setOverlayHider(Consumer<Boolean> hide) {
        hideOverlays = hide;
    }

    /**
     * The day asked for open (green)? Else the open day the app's preference picks - same
     * week, nearest after, nearest before or nearest either way - on the month shown.
     */
    private void judgeDay() {
        int g = gen;
        Map<AccessibilityNodeInfo, int[]> cells = dayCells();
        DayColours.open(service, cells, hideOverlays, open -> {
            if (!running || g != gen) return;
            if (!DayColours.lastNote.isEmpty()) log("date: day colours - " + DayColours.lastNote);
            DayColours.lastNote = "";
            if (open == null) {
                log("date: no day drawn green or yellow - taking " + dateText());
                chooseDay(0);
                return;
            }
            long want = DayPick.epochDay(plan.day, plan.month, plan.year);
            if (Boolean.TRUE.equals(open.get(want))) {
                log("date: " + dateText() + " is open (green / yellow) ✓");
                chooseDay(0);
                return;
            }
            java.util.Set<Long> openDays = new java.util.HashSet<>();
            for (Map.Entry<Long, Boolean> e : open.entrySet()) if (e.getValue()) openDays.add(e.getKey());
            String mode = service.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                    .getString("date_fallback", DayPick.WEEK);
            long pick = DayPick.choose(want, openDays, mode);
            if (pick < 0) {
                log("date: " + dateText() + " isn't open and no day shown is - tapping it anyway");
                chooseDay(0);
                return;
            }
            String asked = dateText();
            int[] d = DayPick.date(pick);
            plan.day = d[0];
            plan.month = d[1];
            plan.year = d[2];
            log("date: " + asked + " isn't open - taking " + dateText() + " (" + DayPick.label(mode) + ")");
            done.append("↪ Date ").append(asked).append(" not open - took ").append(dateText()).append('\n');
            AccessibilityNodeInfo c = dayCell();
            if (c == null) {
                chooseDay(0);
                return;
            }
            inView(c, 0, r -> chooseDay(0));
        });
    }

    /** The day's cell on the calendar now (the page may redraw it), or null. */
    private AccessibilityNodeInfo dayCell() {
        for (Map.Entry<AccessibilityNodeInfo, int[]> e : dayCells().entrySet()) {
            int[] d = e.getValue();
            if (d[0] == plan.day && d[1] == plan.month && d[2] == plan.year) return e.getKey();
        }
        return null;
    }

    /**
     * What the page shows now, to see whether choosing the day changed it: every text, and
     * the state (selected, checked, on/off) of everything that can be pressed.
     */
    private java.util.Set<String> pageState() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String l = Page.label(n);
            if (!l.isEmpty()) out.add("t:" + l);
            if (n.isClickable() || n.isCheckable()) {
                out.add("s:" + l + "|" + n.isSelected() + n.isChecked() + n.isEnabled());
            }
            CharSequence st = android.os.Build.VERSION.SDK_INT >= 30 ? n.getStateDescription() : null;
            if (st != null) out.add("d:" + l + "|" + st);
        }
        return out;
    }

    /**
     * Chooses the day, one way after another, until the page changes (new texts such as the
     * slots or the chosen date, the day shown selected, Continue turning on):
     * 0) a click on the day's cell, 1) a click on the number inside it, 2) a tap on the cell,
     * 3) a longer press on the number. With no change after all four, goes on, unconfirmed.
     */
    /** The ways in the order tried: the one that worked last time on this calendar first. */
    private int[] dayWays() {
        int saved = service.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).getInt("book_day_way", 0);
        int[] out = new int[4];
        out[0] = saved;
        for (int w = 0, i = 1; w < 4; w++) if (w != saved) out[i++] = w;
        return out;
    }

    private long dayStart;

    private void chooseDay(int step) {
        int[] ways = dayWays();
        int way = step < 4 ? ways[step] : 4;
        AccessibilityNodeInfo cell = dayCell();
        if (cell == null) {
            stop("✗ " + dateText() + " went from the calendar");
            return;
        }
        java.util.Set<String> before = pageState();
        AccessibilityNodeInfo number = cell;
        for (int i = 0; i < cell.getChildCount(); i++) {
            AccessibilityNodeInfo c = cell.getChild(i);
            if (c != null && Page.label(c).equals(String.valueOf(plan.day))) number = c;
        }
        Rect r = visible(cell), nr = visible(number);
        switch (way) {
            case 0:
                log("date: clicking the day " + dateText());
                cell.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                break;
            case 1:
                if (number == cell) {
                    chooseDay(step + 1);
                    return;
                }
                log("date: clicking the number inside the day");
                number.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                break;
            case 2:
                if (r == null) {
                    chooseDay(step + 1);
                    return;
                }
                log("date: tapping the day at " + r.centerX() + "," + r.centerY());
                tap(r.centerX(), r.centerY(), 80);
                break;
            case 3:
                Rect t = nr != null ? nr : r;
                if (t == null) {
                    chooseDay(step + 1);
                    return;
                }
                log("date: pressing the number at " + t.centerX() + "," + t.centerY() + " a little longer");
                tap(t.centerX(), t.centerY(), 220);
                break;
            default:
                dayUnconfirmed();
                return;
        }
        waitFor(() -> !pageState().equals(before), 1500, changed -> {
            if (changed) {
                log("date: the page took it ✓ (way " + (way + 1) + ", " + (SystemClock.uptimeMillis() - dayStart) + " ms) - tried first next time");
                service.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE).edit()
                        .putInt("book_day_way", way).apply();
                done.append("✓ Date: ").append(dateText()).append('\n');
                said("after the date");
                afterDate();
            } else {
                log("date: nothing changed on the page");
                chooseDay(step + 1);
            }
        });
    }

    private void dayUnconfirmed() {
        log("date: tried 4 ways, the page showed no change - going on");
        done.append("? Date: ").append(dateText()).append(" (not confirmed - the page showed no change)\n");
        said("after the date");
        afterDate();
    }

    /**
     * The calendar's day cells: {day, month, year}. The month comes from the cell's page id
     * ("M/YYYY"); for other calendars from the cell's own words ("15 October 2026", "Oct 15,
     * 2026", "15/10/2026"), else the bare day numbers with the month from the calendar's
     * header ("October 2026").
     */
    private Map<AccessibilityNodeInfo, int[]> dayCells() {
        return dayCells(service);
    }

    static Map<AccessibilityNodeInfo, int[]> dayCells(AccessibilityService service) {
        return dayCells(Page.nodes(service));
    }

    /** The same, from the page as just read ({@link Page#nodes}): not read a second time. */
    static Map<AccessibilityNodeInfo, int[]> dayCells(java.util.List<AccessibilityNodeInfo> nodes) {
        Map<AccessibilityNodeInfo, int[]> out = new HashMap<>();
        for (AccessibilityNodeInfo n : nodes) {
            String id = n.getViewIdResourceName();
            String text = Page.label(n);
            if (id == null || !text.matches("\\d{1,2}")) continue;
            Matcher m = MONTH_ID.matcher(id);
            if (!m.find()) continue;
            out.put(n, new int[] {Integer.parseInt(text), Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))});
        }
        if (!out.isEmpty()) return out;
        for (AccessibilityNodeInfo n : nodes) {
            // A day cell can be pressed; a plain date in the text (the sevak page's "Seva Date
            // 17/11/2026") is not a calendar. (The words first: asking the page whether a cell can
            // be pressed costs more, so it is asked only of a cell that holds a date.)
            CharSequence d = n.getContentDescription();
            int[] date = fullDate(d == null ? "" : d.toString());
            if (date == null) date = fullDate(Page.label(n));
            if (date != null && pressable(n)) out.put(n, date);
        }
        if (!out.isEmpty()) return out;
        int[] header = null;
        for (AccessibilityNodeInfo n : nodes) {
            header = monthYear(Page.label(n));
            if (header != null) break;
        }
        if (header == null) return out;
        for (AccessibilityNodeInfo n : nodes) {
            String text = Page.label(n);
            if (!text.matches("\\d{1,2}") || !pressable(n)) continue;
            int day = Integer.parseInt(text);
            if (day >= 1 && day <= 31) out.put(n, new int[] {day, header[0], header[1]});
        }
        return out;
    }

    private static boolean pressable(AccessibilityNodeInfo n) {
        if (n.isClickable()) return true;
        AccessibilityNodeInfo p = n.getParent();
        return p != null && p.isClickable();
    }

    private static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug",
            "sep", "oct", "nov", "dec"};

    private static int monthOf(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.length() < 3) return 0;
        for (int i = 0; i < 12; i++) if (w.startsWith(MONTHS[i])) return i + 1;
        return 0;
    }

    /** "15 October 2026", "Thursday, Oct 15, 2026", "15/10/2026" -> {day, month, year}. */
    static int[] fullDate(String s) {
        if (s == null || s.isEmpty()) return null;
        Matcher m = Pattern.compile("(\\d{1,2})\\s+([A-Za-z]{3,})\\.?,?\\s+(\\d{4})").matcher(s);
        if (m.find() && monthOf(m.group(2)) > 0) {
            return new int[] {Integer.parseInt(m.group(1)), monthOf(m.group(2)), Integer.parseInt(m.group(3))};
        }
        m = Pattern.compile("([A-Za-z]{3,})\\.?\\s+(\\d{1,2}),?\\s+(\\d{4})").matcher(s);
        if (m.find() && monthOf(m.group(1)) > 0) {
            return new int[] {Integer.parseInt(m.group(2)), monthOf(m.group(1)), Integer.parseInt(m.group(3))};
        }
        m = Pattern.compile("^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})$").matcher(s.trim());
        if (m.find()) {
            int d = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
            if (d >= 1 && d <= 31 && mo >= 1 && mo <= 12) return new int[] {d, mo, Integer.parseInt(m.group(3))};
        }
        return null;
    }

    /** A calendar header, "October 2026" / "Oct 2026" -> {month, year}. */
    static int[] monthYear(String s) {
        Matcher m = Pattern.compile("^([A-Za-z]{3,})\\.?,?\\s+(\\d{4})$").matcher(s.trim());
        if (!m.find() || monthOf(m.group(1)) == 0) return null;
        return new int[] {monthOf(m.group(1)), Integer.parseInt(m.group(2))};
    }

    /** The month most of the cells belong to (the grid also shows a few days either side). */
    static int shownMonth(Map<AccessibilityNodeInfo, int[]> cells) {
        Map<Integer, Integer> count = new HashMap<>();
        int best = -1, bestCount = 0;
        for (int[] d : cells.values()) {
            int k = d[2] * 12 + d[1] - 1;
            int c = count.merge(k, 1, Integer::sum);
            if (c > bestCount) {
                best = k;
                bestCount = c;
            }
        }
        return best;
    }

    private AccessibilityNodeInfo arrow(boolean forward) {
        return arrow(service, forward);
    }

    /** The calendar's next (or previous) month arrow, or null. */
    static AccessibilityNodeInfo arrow(AccessibilityService service, boolean forward) {
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (!n.isClickable()) continue;
            String l = Page.label(n).toLowerCase(Locale.ROOT);
            boolean right = l.contains("right") || l.contains("next") || l.contains("forward") || l.equals("›")
                    || l.equals(">");
            boolean left = l.contains("left") || l.contains("prev") || l.equals("‹") || l.equals("<");
            if (l.contains("white_back_arrow")) continue; // the page's back button
            if (forward ? right : left) return n;
        }
        return null;
    }

    private String dateText() {
        return plan.day + "/" + plan.month + "/" + plan.year;
    }

    static String monthText(int k) {
        return (k % 12 + 1) + "/" + (k / 12);
    }

    // ---- after the date: slot (radio), checkbox, Continue - whichever is ready ----------

    private boolean radioDone, boxDone;

    private boolean continueOn() {
        AccessibilityNodeInfo c = continueButton();
        return c != null && c.isEnabled();
    }

    /** Page 2 opened again (the retry / test trip): only the checkbox, then Continue. */
    private boolean secondPass;

    private void afterDate() {
        radioDone = false;
        boxDone = false;
        restStart = SystemClock.uptimeMillis();
        // First visit: as build 76 (it worked there) - the slot tapped, then the checkbox.
        // Page 2 again: the slot is still chosen (a tap would undo it) - only the checkbox.
        if (!secondPass) first(0);
        else second(0);
    }

    // ---- page 2 again (after Back and the deletes, test trips too): only the checkbox -----

    private int secondTries;

    /**
     * Page 2 opened again keeps the dropdown, the date and the slot: only "I hereby declare" is
     * ticked and Continue pressed - the slot is never touched. Continue on: pressed at once.
     */
    private void second(int polls) {
        if (continueOn()) {
            log("continue: on - pressing it");
            pressContinue(0);
            return;
        }
        AccessibilityNodeInfo box = findBox();
        if (box == null) {
            if (polls < 50) later(() -> second(polls + 1), 80); // up to 4 s for it to draw
            else stop("✗ Page 2 again: no checkbox found");
            return;
        }
        secondTries = 0;
        log("checkbox: found after " + (SystemClock.uptimeMillis() - restStart) + " ms - ticking it");
        tickAgain(box);
    }

    /**
     * One try, then up to 1.5 s for Continue to come on. Not on: the screen is looked at - the
     * box already looks ticked: only waited for (a second tap would untick it); else tried
     * again another way (click, tap on it, tap its left edge).
     */
    private void tickAgain(AccessibilityNodeInfo box) {
        secondTries++;
        Page.Before before = new Page.Before(service);
        if (secondTries == 1) {
            log("checkbox: clicking it");
            box.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            afterTickAgain(box, before);
            return;
        }
        inView(box, 0, at -> {
            int x = secondTries == 2 ? at.centerX() : at.left + at.height() / 2;
            log("checkbox: tapping it at " + x + "," + at.centerY());
            tap(x, at.centerY());
            afterTickAgain(box, before);
        });
    }

    private void afterTickAgain(AccessibilityNodeInfo box, Page.Before before) {
        waitFor(() -> continueOn() || Page.popup(service, before) != null, 1500, seen -> {
            if (continueOn()) {
                log("checkbox: ticked - Continue on ✓");
                done.append("✓ Checkbox ticked\n");
                pressContinue(0);
                return;
            }
            if (Page.popup(service, before) != null) {
                afterTickPopup(before, () -> afterTickAgain(box, new Page.Before(service)));
                return;
            }
            if (secondTries >= 3) {
                stop("✗ Page 2 again: Continue stayed off after ticking the checkbox 3 ways");
                return;
            }
            int g = gen;
            inView(box, 0, at -> SlotLook.shot(service, hideOverlays, bmp -> {
                if (!running || g != gen) {
                    if (bmp != null) bmp.recycle();
                    return;
                }
                boolean looksTicked = false;
                if (bmp != null) {
                    int coloured = SlotLook.colouredIn(bmp, new Rect(0, at.top, bmp.getWidth(), at.bottom));
                    bmp.recycle();
                    looksTicked = SlotLook.ticked(coloured, at.height());
                    log("screen: checkbox looks " + (looksTicked ? "ticked" : "empty") + " (" + coloured + " coloured px)");
                }
                if (looksTicked) {
                    waitFor(this::continueOn, 3000, on -> {
                        if (on) pressContinue(0);
                        else stop("✗ Page 2 again: checkbox ticked but Continue stayed off");
                    });
                } else {
                    tickAgain(box);
                }
            }));
        });
    }

    // ---- page 2, first visit: whatever is ready is done, every 80 ms (as in build 76) ----

    private void first(int polls) {
        if (!radioDone) {
            AccessibilityNodeInfo r = findRadio();
            if (r != null) {
                radioDone = true;
                log("slot: ready after " + (SystemClock.uptimeMillis() - restStart) + " ms");
                chooseRadio(r, () -> first(0));
                return;
            }
        }
        if (!boxDone) {
            AccessibilityNodeInfo b = findBox();
            if (b != null) {
                boxDone = true;
                if (b.isChecked()) {
                    log("checkbox: already ticked");
                    done.append("✓ Checkbox (already ticked)\n");
                } else {
                    log("checkbox: ready after " + (SystemClock.uptimeMillis() - restStart) + " ms");
                    tickFirst(b, () -> first(0));
                    return;
                }
            }
        }
        // TTD keeps Continue on all the time (it checks the form when pressed): pressed only
        // once the slot and the checkbox are done - or after 3 s with none drawn.
        long waited = SystemClock.uptimeMillis() - restStart;
        AccessibilityNodeInfo cont = continueButton();
        if (cont != null && cont.isEnabled() && (boxDone || waited >= 3000) && (radioDone || boxDone || waited >= 3000)) {
            if (!radioDone) log("slot: none on the page");
            if (!boxDone) log("checkbox: none on the page");
            pressContinue(0);
            return;
        }
        if (polls >= 125) { // 10 s
            stop("✗ Continue stayed off" + (radioDone ? "" : " - no slot / radio found")
                    + (boxDone ? "" : " - no checkbox found"));
            return;
        }
        later(() -> first(polls + 1), 80);
    }

    /**
     * The checkbox ticked with ONE action: a click, or a tap only if the click is refused. TTD's
     * checkbox doesn't report the tick (it reads empty after it), so a second try would untick it.
     */
    private void tickFirst(AccessibilityNodeInfo b, Runnable then) {
        if (b.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            log("checkbox: clicked once (it doesn't report the tick - not tried again)");
        } else {
            Rect r = visible(b);
            if (r != null) tap(r.centerX(), r.centerY());
            log("checkbox: click refused - tapped once" + (r == null ? " (not on screen ✗)" : " at " + r.centerX() + "," + r.centerY()));
        }
        done.append("✓ Checkbox ticked (once)\n");
        later(then, 250);
    }

    private long restStart;

    private AccessibilityNodeInfo continueButton() {
        AccessibilityNodeInfo button = null;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (n.isClickable() && norm(Page.label(n)).equals("continue")) button = n;
        }
        return button;
    }

    private AccessibilityNodeInfo findBox() {
        java.util.List<AccessibilityNodeInfo> boxes = findBoxes();
        return boxes.isEmpty() ? null : boxes.get(0);
    }

    /** The page's checkboxes, in page order (not radios or switches). */
    private java.util.List<AccessibilityNodeInfo> findBoxes() {
        java.util.List<AccessibilityNodeInfo> out = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String cls = String.valueOf(n.getClassName());
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (cls.endsWith("RadioButton") || role.contains("radio") || cls.endsWith("Switch")) continue;
            if (cls.endsWith("CheckBox") || role.contains("checkbox") || n.isCheckable()) out.add(n);
        }
        return out;
    }

    /** Ticks the checkbox where it is: a click, else a tap on what you see; then {@code then}. */
    /**
     * Ticks the checkbox; it counts as ticked when it reads ticked OR Continue comes on - on
     * page 2 opened again TTD keeps reporting it empty after it took the tick, and a second
     * tap would untick it.
     */
    private void tickIt(AccessibilityNodeInfo b, Runnable next) {
        // Ticking it may bring a pop-up (the instructions to agree to): handled before going on.
        Page.Before beforeTick = new Page.Before(service);
        Runnable then = () -> afterTickPopup(beforeTick, next);
        log("checkbox: clicking it (where it is)");
        b.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        waitFor(() -> isChecked(b) || continueOn(), 600, ok -> {
            if (ok) {
                log("checkbox: ticked ✓");
                done.append("✓ Checkbox ticked\n");
                then.run();
                return;
            }
            // Brought on screen first (page 2 may open scrolled to the top), then tapped where drawn.
            inView(b, 0, r -> {
                log("checkbox: click didn't tick it - tapping it at " + r.centerX() + "," + r.centerY());
                tap(r.centerX(), r.centerY());
                waitFor(() -> isChecked(b) || continueOn(), 600, ok2 -> {
                    if (ok2) {
                        log("checkbox: ticked ✓");
                        done.append("✓ Checkbox ticked\n");
                        then.run();
                        return;
                    }
                    // Its square is drawn at its left edge: one tap there last.
                    Rect l = visible(b);
                    if (l != null) {
                        log("checkbox: still not ticked - tapping its left edge at " + (l.left + l.height() / 2) + "," + l.centerY());
                        tap(l.left + l.height() / 2, l.centerY());
                    }
                    waitFor(() -> isChecked(b) || continueOn(), 700, ok3 -> {
                        log("checkbox: " + (ok3 ? "ticked ✓" : "still not ticked ✗"));
                        done.append(ok3 ? "✓ Checkbox ticked\n" : "✗ Checkbox not ticked\n");
                        then.run();
                    });
                });
            });
        });
    }

    /**
     * After the checkbox: a pop-up it brings (seen up to 2.6 s, unless Continue comes on) is
     * accepted only by a button that accepts - I agree, Agree, Accept, OK, Proceed, Continue,
     * Yes - never an unnamed one or a close ✕. Without one it is left for you, its buttons logged.
     */
    private void afterTickPopup(Page.Before before, Runnable then) {
        waitFor(() -> continueOn() || Page.popup(service, before) != null, 2600, seen -> {
            Page.Popup p = Page.popup(service, before);
            if (p == null) {
                then.run();
                return;
            }
            String l = p.button == null ? "" : Page.label(p.button);
            if (p.button != null && isAccept(l)) {
                log("checkbox: a pop-up came (" + p.how + ") - pressing \"" + l + "\"");
                click(p.button);
                done.append("✓ Pop-up after the checkbox: ").append(l).append('\n');
                later(then, 400);
                return;
            }
            log("checkbox: a pop-up came (" + p.how + ") with no accept button - left for you. Its buttons: "
                    + newButtons(before));
            done.append("? Pop-up after the checkbox left open (no accept button)\n");
            then.run();
        });
    }

    private static boolean isAccept(String label) {
        String t = norm(label);
        return t.equals("ok") || t.equals("okay") || t.equals("yes") || t.equals("agree") || t.equals("i agree")
                || t.equals("accept") || t.equals("i accept") || t.equals("proceed") || t.equals("continue")
                || t.startsWith("i agree ") || t.startsWith("accept ") || t.startsWith("agree ");
    }

    /** The buttons that came with the pop-up (for the report): words and place. */
    private String newButtons(Page.Before before) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (AccessibilityNodeInfo node : Page.nodes(service)) {
            if (!node.isClickable() || before.clickables.contains(Page.key(node))) continue;
            Rect r = Page.bounds(node);
            sb.append(n++ == 0 ? "" : ", ").append('"').append(Page.label(node)).append("\" @")
                    .append(r.centerX()).append(',').append(r.centerY());
            if (n >= 8) break;
        }
        return n == 0 ? "none reported" : sb.toString();
    }

    /** The radio / slot to choose (your words, else the first), or null when none is shown yet. */
    private AccessibilityNodeInfo findRadio() {
        AccessibilityNodeInfo best = null;
        int bestScore = -1;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (!isRadio(n) || Page.role(n).toLowerCase(Locale.ROOT).contains("radiogroup") || !n.isEnabled()) continue;
            int score = plan.radio.isEmpty() ? 0 : matchScore(radioText(n), plan.radio);
            if (!plan.radio.isEmpty() && score == 0) continue;
            if (score > bestScore) {
                best = n;
                bestScore = score;
            }
        }
        return best != null ? best : roundButton();
    }

    /** Chooses the radio / slot where it is (click, else tap), then {@code then}. */
    private void chooseRadio(AccessibilityNodeInfo r, Runnable then) {
        String text = radioText(r);
        if (r.isChecked()) {
            log("radio: \"" + text + "\" already chosen");
            done.append("✓ Radio: ").append(text).append('\n');
            then.run();
            return;
        }
        log("radio: choosing \"" + text + "\"");
        boolean real = isRadio(r);
        if (!real || !r.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Rect v = visible(r);
            if (v != null) tap(v.centerX(), v.centerY());
        }
        if (!real) {
            // A round button drawn by the page: it reports no state - on once tapped.
            done.append("✓ Radio (round button)").append(text.isEmpty() ? "" : ": " + text).append('\n');
            later(then, 150);
            return;
        }
        waitFor(() -> isChecked(r), 600, ok -> {
            if (!ok) {
                Rect v = visible(r);
                if (v != null) {
                    log("radio: click didn't choose it - tapping it");
                    tap(v.centerX(), v.centerY());
                }
            }
            waitFor(() -> isChecked(r), ok ? 0 : 600, ok2 -> {
                log("radio: " + (ok2 ? "chosen ✓" : "not shown as chosen - going on"));
                done.append(ok2 ? "✓ Radio: " : "? Radio: ").append(text).append('\n');
                then.run();
            });
        });
    }

    // ---- 3) the checkbox ------------------------------------------------------------

    private void tickBox(int waits) {
        AccessibilityNodeInfo box = null;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String cls = String.valueOf(n.getClassName());
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (cls.endsWith("RadioButton") || role.contains("radio") || cls.endsWith("Switch")) continue;
            if (cls.endsWith("CheckBox") || role.contains("checkbox") || n.isCheckable()) {
                box = n;
                break;
            }
        }
        if (box == null) {
            if (waits < 100) { // the slots load after the date: up to 8 s, looked for often
                later(() -> tickBox(waits + 1), 80);
                return;
            }
            log("checkbox: none on the page - skipped");
            pickRadio(0);
            return;
        }
        if (box.isChecked()) {
            log("checkbox: already ticked");
            done.append("✓ Checkbox (already ticked)\n");
            pickRadio(0);
            return;
        }
        AccessibilityNodeInfo b = box;
        later(() -> {
            log("checkbox: clicking it (where it is)");
            b.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            waitFor(() -> isChecked(b) || continueOn(), 800, ok -> {
                if (!ok) {
                    // A real tap on what you see (its label, when the box itself is hidden).
                    Rect r = visible(b);
                    if (r != null) {
                        log("checkbox: click didn't tick it - tapping it at " + r.centerX() + "," + r.centerY());
                        tap(r.centerX(), r.centerY());
                    }
                    waitFor(() -> isChecked(b) || continueOn(), 800, ok2 -> {
                        if (!ok2) {
                            stop("✗ The checkbox didn't tick");
                            return;
                        }
                        ticked();
                    });
                    return;
                }
                ticked();
            });
        }, 0);
    }

    private void ticked() {
        log("checkbox: ticked ✓");
        done.append("✓ Checkbox ticked\n");
        pickRadio(0);
    }

    // ---- 4) the radio button ----------------------------------------------------------

    private void pickRadio(int waits) {
        AccessibilityNodeInfo best = null;
        int bestScore = -1;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String cls = String.valueOf(n.getClassName());
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (!cls.endsWith("RadioButton") && !role.contains("radio")) continue;
            if (role.contains("radiogroup") || !n.isEnabled()) continue;
            int score = plan.radio.isEmpty() ? 0 : matchScore(radioText(n), plan.radio);
            if (!plan.radio.isEmpty() && score == 0) continue;
            if (score > bestScore) { // the first one wins a tie
                best = n;
                bestScore = score;
            }
        }
        if (best == null) best = roundButton();
        if (best == null) {
            // None asked for: a quick look (pages without radios aren't held up); asked for: up to 2 s.
            if (waits < (plan.radio.isEmpty() ? 2 : 20)) {
                later(() -> pickRadio(waits + 1), plan.radio.isEmpty() ? 80 : 100);
                return;
            }
            log("radio: " + (plan.radio.isEmpty() ? "none on the page" : "no \"" + plan.radio + "\"") + " - skipped");
            pressContinue(0);
            return;
        }
        AccessibilityNodeInfo r = best;
        String text = radioText(r);
        if (r.isChecked()) {
            log("radio: \"" + text + "\" already chosen");
            done.append("✓ Radio: ").append(text).append('\n');
            pressContinue(0);
            return;
        }
        if (!isRadio(r)) {
            // The page draws its choice as a small round button (not reported as a radio).
            inView(r, 0, v -> {
                log("radio: tapping the round choice button at " + v.centerX() + "," + v.centerY()
                        + (text.isEmpty() ? "" : " (\"" + text + "\")"));
                tap(v.centerX(), v.centerY());
                done.append("✓ Radio (round button)").append(text.isEmpty() ? "" : ": " + text).append('\n');
                later(() -> pressContinue(0), 150);
            });
            return;
        }
        later(() -> {
            log("radio: choosing \"" + text + "\"");
            r.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            waitFor(() -> isChecked(r), 800, ok -> {
                if (!ok) {
                    Rect v = visible(r);
                    if (v != null) tap(v.centerX(), v.centerY());
                }
                waitFor(() -> isChecked(r), ok ? 0 : 800, ok2 -> {
                    log("radio: " + (ok2 ? "chosen ✓" : "not shown as chosen - going on"));
                    done.append(ok2 ? "✓ Radio: " : "? Radio: ").append(text).append('\n');
                    pressContinue(0);
                });
            });
        }, 0);
    }

    static boolean isRadio(AccessibilityNodeInfo n) {
        return String.valueOf(n.getClassName()).endsWith("RadioButton")
                || Page.role(n).toLowerCase(Locale.ROOT).contains("radio");
    }

    /**
     * A choice drawn as a small round, unnamed button in a card (the slot card): the one whose
     * card has your words, else the first. Null when there is none.
     */
    private AccessibilityNodeInfo roundButton() {
        AccessibilityNodeInfo first = null;
        int small = dp(34);
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (!n.isClickable() || !Page.label(n).isEmpty()) continue;
            String cls = String.valueOf(n.getClassName());
            if (!cls.endsWith("Button") || cls.endsWith("ImageButton")) continue;
            Rect r = bounds(n);
            if (r.width() < dp(10) || r.width() > small || Math.abs(r.width() - r.height()) > dp(6)) continue;
            if (plan.radio.isEmpty()) return n;
            if (first == null) first = n;
            if (matchScore(radioText(n), plan.radio) > 0) return n;
        }
        return first; // your words not found in any card: the first one
    }

    /** The radio button's own words, or its card's words (up to 3 levels up). */
    static String radioText(AccessibilityNodeInfo n) {
        String t = Page.label(n);
        if (!t.isEmpty()) return t;
        AccessibilityNodeInfo p = n.getParent();
        for (int i = 0; p != null && i < 3; i++, p = p.getParent()) {
            StringBuilder sb = new StringBuilder();
            collectText(p, sb, 0);
            if (sb.length() > 0) return sb.toString().trim();
        }
        return "";
    }

    private static void collectText(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 4 || sb.length() > 200) return;
        String l = Page.label(n);
        if (!l.isEmpty()) sb.append(l).append(' ');
        for (int i = 0; i < n.getChildCount(); i++) collectText(n.getChild(i), sb, depth + 1);
    }

    // ---- 5) Continue ------------------------------------------------------------------

    private void pressContinue(int waits) {
        AccessibilityNodeInfo button = null;
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (n.isClickable() && norm(Page.label(n)).equals("continue")) button = n;
        }
        if (button == null || !button.isEnabled()) {
            if (waits < 40) {
                later(() -> pressContinue(waits + 1), 80);
                return;
            }
            stop(button == null ? "✗ No Continue button" : "✗ Continue stayed off (something still missing?)");
            return;
        }
        AccessibilityNodeInfo b = button;
        boolean onSevaks = sevakPage;
        log("continue: pressing it" + (onSevaks ? " (sevak page)" : ""));
        pageBefore = pageTexts();
        click(b);
        done.append(onSevaks ? "✓ Continue pressed (sevak page)\n" : "✓ Continue pressed\n");
        // Done the moment the page changes (next screen, or its message); 2.5 s at most.
        waitFor(() -> !pageTexts().equals(pageBefore), 2500, changed -> {
            said("after Continue");
            if (!onSevaks && changed) {
                // The next screen may be the sevak page (its own Continue): up to 3 s for it.
                waitFor(this::isSevakPage, 3000, sevaks -> {
                    if (sevaks) {
                        done.append("• Moved to the sevak page\n");
                        atSevakPage("came after Continue");
                    } else {
                        finish(onSevaks);
                    }
                });
                return;
            }
            finish(onSevaks);
        });
    }

    private void finish(boolean onSevaks) {
        // As build 76: still here while a Continue shows - page 3 is handed over only once the
        // sevak page is seen (a calendar hidden behind a message never counts as page 3).
        boolean stillHere = onSevaks ? isSevakPage() || !findBoxes().isEmpty() && continueShown()
                : continueShown();
        done.append(stillHere ? "• Stayed on this page\n" : "• Moved to the next screen\n");
        // Past the slot page (the sevak page not seen in 3 s, or another screen): Tick may go on.
        if (!onSevaks && !stillHere) handedOver = true;
        stop("Done in " + (SystemClock.uptimeMillis() - start) + " ms");
    }

    private boolean continueShown() {
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            if (n.isVisibleToUser() && norm(Page.label(n)).equals("continue")) return true;
        }
        return false;
    }

    // ---- 6) the sevak page: tick the sevaks until Continue turns on ------------------------

    private boolean sevakPage;
    private final java.util.Set<String> triedBoxes = new java.util.HashSet<>();

    /** A page with a checkbox not ticked and Continue off: the sevak list after the slot page. */
    private boolean isSevakPage() {
        AccessibilityNodeInfo cont = continueButton();
        if (cont == null || cont.isEnabled() || !dayCells().isEmpty()) return false;
        boolean empty = false;
        for (AccessibilityNodeInfo b : findBoxes()) if (!b.isChecked()) empty = true;
        // Page 2 with its calendar hidden (a message over it) and "I hereby declare" empty is
        // never the sevak page: Tick there would untick the declaration.
        return empty && PageKind.decide(PageKind.read(service)) == PageKind.Kind.TICKING;
    }

    private void sevaks() {
        sevakPage = true;
        triedBoxes.clear();
        restStart = SystemClock.uptimeMillis();
        log("sevak page: ticking the sevaks until Continue turns on");
        sevakTick(0);
    }

    /**
     * One row at a time, in page order (its box clicked where it is, else its label tapped -
     * never the row's edit pencil), until Continue turns on: only as many as the page needs.
     */
    private void sevakTick(int polls) {
        AccessibilityNodeInfo cont = continueButton();
        if (cont != null && cont.isEnabled()) {
            log("sevak page: Continue on after " + (SystemClock.uptimeMillis() - restStart) + " ms");
            pressContinue(0);
            return;
        }
        int row = 0;
        for (AccessibilityNodeInfo b : findBoxes()) {
            row++;
            Rect r = visible(b);
            String key = r == null ? "row" + row : r.toShortString();
            if (b.isChecked() || !triedBoxes.add(key)) continue;
            log("sevak page: row " + row);
            int n = row;
            tickIt(b, () -> {
                if (!isChecked(b)) done.append("✗ Sevak row ").append(n).append(" not ticked\n");
                sevakTick(0);
            });
            return;
        }
        if (polls >= 60) { // 5 s after the last row
            stop("✗ Continue stayed off on the sevak page");
            return;
        }
        later(() -> sevakTick(polls + 1), 80);
    }

    // ---- what the page says (its error messages) -------------------------------------------

    private java.util.Set<String> pageBefore = new java.util.HashSet<>();

    /** Every text on the page now (not bare numbers, like the calendar's days). */
    private java.util.Set<String> pageTexts() {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String t = Page.label(n);
            if (t.length() < 2 || t.matches("[\\d\\s/:.-]+")) continue;
            out.add(t);
        }
        return out;
    }

    /** Logs the texts that came up since {@code pageBefore}: the page's messages, errors. */
    private void said(String when) {
        java.util.List<String> fresh = new java.util.ArrayList<>();
        for (String t : pageTexts()) if (!pageBefore.contains(t)) fresh.add(t);
        if (fresh.isEmpty()) {
            log("page " + when + ": no new message");
            return;
        }
        String msg = String.join(" | ", fresh.subList(0, Math.min(8, fresh.size())));
        log("page " + when + " says: " + msg);
        done.append("💬 ").append(when).append(": ").append(msg).append('\n');
    }

    /** A toast (short message) the page showed: logged as a message. */
    void toast(String text) {
        if (!running || text == null || text.trim().isEmpty()) return;
        log("page toast: " + text.trim());
        done.append("💬 toast: ").append(text.trim()).append('\n');
    }

    // ---- the dropdown's options, for the form ---------------------------------------------

    /**
     * What each of the four dropdowns shows now (Seva State ... Seva Type; "" where the page has
     * none) - read only, nothing is clicked: the form's "keep what the page has".
     */
    static void options(AccessibilityService service, Handler handler, Consumer<java.util.List<String>> done) {
        java.util.List<String> now = new java.util.ArrayList<>();
        for (int i = 0; i < LEVELS.length; i++) {
            AccessibilityNodeInfo f = fieldFor(service, i);
            now.add(f == null ? "" : Page.label(f));
        }
        done.accept(now);
    }

    /**
     * The options of dropdown {@code level}, for the form to choose from: its list is opened on
     * the page, read, and closed again with a second click on its box (the choice stays).
     */
    static void readOptions(AccessibilityService service, Handler handler, int level,
                            Consumer<java.util.List<String>> done) {
        readOptions(service, handler, level, done, 0);
    }

    private static void readOptions(AccessibilityService service, Handler handler, int level,
                                    Consumer<java.util.List<String>> done, int tries) {
        AccessibilityNodeInfo field = fieldFor(service, level);
        if (field == null) {
            done.accept(new java.util.ArrayList<>());
            return;
        }
        if (!field.isVisibleToUser() && tries < 6) { // scrolled out of view: brought on screen first
            field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
            handler.postDelayed(() -> readOptions(service, handler, level, done, tries + 1), 250);
            return;
        }
        if (itemsBelow(service, field).isEmpty()) field.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        long until = SystemClock.uptimeMillis() + 1500;
        Runnable[] poll = new Runnable[1];
        poll[0] = () -> {
            AccessibilityNodeInfo f = fieldFor(service, level);
            java.util.List<String> got = f == null ? new java.util.ArrayList<>() : labels(itemsBelow(service, f));
            if (got.isEmpty() && SystemClock.uptimeMillis() <= until) {
                handler.postDelayed(poll[0], 100);
                return;
            }
            if (f != null && !got.isEmpty()) f.performAction(AccessibilityNodeInfo.ACTION_CLICK); // closes it
            done.accept(got);
        };
        handler.postDelayed(poll[0], 150);
    }

    static java.util.List<String> optionTexts(AccessibilityService service) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (AccessibilityNodeInfo n : Page.nodes(service)) {
            String role = Page.role(n).toLowerCase(Locale.ROOT);
            if (!role.contains("listitem") && !role.contains("option") && !role.contains("menuitem")) continue;
            String t = Page.label(n);
            if (!t.isEmpty() && !out.contains(t)) out.add(t);
        }
        return out;
    }

    // ---- helpers ----------------------------------------------------------------------

    /**
     * Makes sure the element is on screen and clear of the page's header and the bottom edge
     * (a tap there would land on something else), then hands its place to {@code then}.
     */
    private void inView(AccessibilityNodeInfo n, int tries, Consumer<Rect> then) {
        try {
            n.refresh();
        } catch (RuntimeException ignored) {
        }
        Rect r = visible(n);
        android.util.DisplayMetrics dm = service.getResources().getDisplayMetrics();
        int top = dp(150), bottom = dm.heightPixels - dp(90);
        if (r != null && r.top >= top && r.bottom <= bottom) {
            then.accept(r);
            return;
        }
        if (tries >= 3) {
            if (r != null) then.accept(r);
            else stop("✗ Couldn't bring it on screen");
            return;
        }
        if (tries == 0) {
            n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.getId());
        } else {
            // Drag the page so it comes to the middle of the screen.
            boolean up = r != null && r.top < top;
            Path p = new Path();
            float cx = dm.widthPixels / 2f, a = dm.heightPixels * 0.40f, b = dm.heightPixels * 0.62f;
            p.moveTo(cx, up ? a : b);
            p.lineTo(cx, up ? b : a);
            service.dispatchGesture(new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0, 350)).build(), null, null);
        }
        later(() -> inView(n, tries + 1, then), 450);
    }

    private int dp(int v) {
        return Math.round(v * service.getResources().getDisplayMetrics().density);
    }

    private void click(AccessibilityNodeInfo n) {
        if (!n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            Rect r = visible(n);
            if (r != null) tap(r.centerX(), r.centerY());
        }
    }

    /** Where the element (or, when it is hidden, its nearest sized parent) is on screen. */
    private static Rect visible(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo p = n;
        for (int i = 0; p != null && i < 4; i++, p = p.getParent()) {
            Rect r = bounds(p);
            if (r.width() > 4 && r.height() > 4) return r;
        }
        return null;
    }

    private static Rect bounds(AccessibilityNodeInfo n) {
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return r;
    }

    private static boolean isChecked(AccessibilityNodeInfo n) {
        try {
            n.refresh();
        } catch (RuntimeException ignored) {
        }
        return n.isChecked();
    }

    /** Checks {@code test} every 60 ms until it holds or {@code ms} pass. */
    private void waitFor(Supplier<Boolean> test, long ms, Consumer<Boolean> then) {
        boolean ok;
        try {
            ok = test.get();
        } catch (RuntimeException e) {
            ok = false;
        }
        if (ok || ms <= 0) {
            then.accept(ok);
            return;
        }
        later(() -> waitFor(test, ms - 60, then), 60);
    }

    private void tap(int x, int y) {
        tap(x, y, 60);
    }

    private void tap(int x, int y, long ms) {
        Path p = new Path();
        p.moveTo(Math.max(0, x), Math.max(0, y));
        service.dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, ms)).build(), null, null);
    }

    private void later(Runnable r, long ms) {
        int g = gen;
        handler.postDelayed(() -> {
            if (!running || g != gen) return;
            try {
                r.run();
            } catch (RuntimeException e) {
                stop("Error: " + e);
            }
        }, ms);
    }

    private void log(String line) {
        log.append(SystemClock.uptimeMillis() - start).append(" ms  ").append(line).append('\n');
    }

    /** "15/10/2026", "15-10-26", "15.10" (this year, or next if already past) -> plan. */
    static boolean parseDate(String s, Plan p) {
        Matcher m = Pattern.compile("(\\d{1,2})\\D+(\\d{1,2})(?:\\D+(\\d{2,4}))?").matcher(s.trim());
        if (!m.find()) return false;
        int d = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
        if (d < 1 || d > 31 || mo < 1 || mo > 12) return false;
        java.util.Calendar now = java.util.Calendar.getInstance();
        int y;
        if (m.group(3) != null) {
            y = Integer.parseInt(m.group(3));
            if (y < 100) y += 2000;
        } else {
            y = now.get(java.util.Calendar.YEAR);
            int today = (now.get(java.util.Calendar.MONTH) + 1) * 100 + now.get(java.util.Calendar.DAY_OF_MONTH);
            if (mo * 100 + d < today) y++;
        }
        p.day = d;
        p.month = mo;
        p.year = y;
        return true;
    }
}
