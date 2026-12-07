package com.kunukuntla.a11yinspector;

import android.os.Handler;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * How a round button over the page takes a touch - the same for every one of them: a tap, a long
 * press (held), or a drag (the button follows the finger). Each touch is noted in
 * {@link TouchLog}: when it came, how late it was taken, and what came of it.
 *
 * <p>A press the phone itself called off (a cancel, not the finger lifting) is still a tap when
 * the finger hadn't moved and wasn't held - some phones call off the first touch on a floating
 * button - except where {@code tapWhenCalledOff} is false (🗑 Delete: then it only says to tap again).
 */
final class RoundTouch implements View.OnTouchListener {

    /** Where the button goes as it is dragged (its window's place on the screen). */
    interface Mover {
        void moveTo(int x, int y);

        int x();

        int y();
    }

    private final String name;
    private final Handler handler;
    private final int slop;
    private final Runnable onTap, onLong, onCalledOff;
    private final Mover mover;
    private final boolean tapWhenCalledOff;
    private float downX, downY;
    private int startX, startY;
    private long downAt;
    private boolean pressed, dragged, longDone;
    private final Runnable longPress;

    /**
     * {@code onLong}: null - holding is a tap. {@code onCalledOff}: what is done instead of a tap
     * when the phone calls a press off and {@code tapWhenCalledOff} is false (may be null).
     */
    RoundTouch(String name, Handler handler, int slop, Mover mover, Runnable onTap, Runnable onLong,
               boolean tapWhenCalledOff, Runnable onCalledOff) {
        this.name = name;
        this.handler = handler;
        this.slop = slop;
        this.mover = mover;
        this.onTap = onTap;
        this.onLong = onLong;
        this.tapWhenCalledOff = tapWhenCalledOff;
        this.onCalledOff = onCalledOff;
        longPress = () -> {
            longDone = true;
            TouchLog.note(name, "held - long press");
            onLong.run();
        };
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                downX = e.getRawX();
                downY = e.getRawY();
                startX = mover.x();
                startY = mover.y();
                downAt = e.getEventTime();
                pressed = true;
                dragged = false;
                longDone = false;
                v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(80).start();
                if (onLong != null) handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout());
                TouchLog.note(name, "down" + late(e) + obscured(e));
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!dragged && Math.hypot(dx, dy) > slop) {
                    dragged = true;
                    handler.removeCallbacks(longPress);
                    TouchLog.note(name, "moved - dragging it");
                }
                if (dragged) mover.moveTo(startX + (int) dx, startY + (int) dy);
                return true;
            }
            case MotionEvent.ACTION_UP: {
                v.animate().scaleX(1f).scaleY(1f).setDuration(80).start();
                handler.removeCallbacks(longPress);
                long held = e.getEventTime() - downAt;
                boolean was = pressed;
                pressed = false;
                if (!was) {
                    TouchLog.note(name, "up, but its down never came - no tap");
                } else if (dragged) {
                    TouchLog.note(name, "up after a drag - moved, no tap");
                } else if (longDone) {
                    TouchLog.note(name, "up after the long press");
                } else {
                    TouchLog.note(name, "up after " + held + " ms - tap" + late(e));
                    onTap.run();
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL: {
                v.animate().scaleX(1f).scaleY(1f).setDuration(80).start();
                handler.removeCallbacks(longPress);
                long held = e.getEventTime() - downAt;
                boolean was = pressed;
                pressed = false;
                boolean aTap = was && !dragged && !longDone && held < ViewConfiguration.getLongPressTimeout();
                if (aTap && tapWhenCalledOff) {
                    TouchLog.note(name, "called off by the phone after " + held + " ms, not moved - taken as a tap");
                    onTap.run();
                } else if (aTap) {
                    TouchLog.note(name, "called off by the phone after " + held + " ms - not taken (tap again)");
                    if (onCalledOff != null) onCalledOff.run();
                } else {
                    TouchLog.note(name, "called off by the phone" + (dragged ? " while dragging" : longDone ? " after the long press" : ""));
                }
                return true;
            }
            default:
                return true;
        }
    }

    /** " (taken 230 ms late)" when the phone passed the touch on late; "" when on time. */
    private static String late(MotionEvent e) {
        long late = SystemClock.uptimeMillis() - e.getEventTime();
        return late >= 150 ? " (taken " + late + " ms late)" : "";
    }

    /** Whether the phone said something lay over the button as it was touched. */
    private static String obscured(MotionEvent e) {
        int f = e.getFlags();
        if ((f & MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0) return " · under another window";
        if ((f & MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0) return " · partly under another window";
        return "";
    }
}
