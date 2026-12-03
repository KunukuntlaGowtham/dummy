package com.kunukuntla.a11yinspector;

import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/**
 * 🔔 A temple bell for the intro, made here (no sound file): the strike of a bronze bell - its low
 * hum, its strike note, the minor third and fifth above, and the bright upper partials - each
 * dying away at its own pace, the strike note and the octave slightly doubled so the ring slowly
 * "breathes". Rung softly, and never when the phone is silent, on vibrate, on Do Not Disturb or
 * in a call, or when its media volume is off.
 */
final class Bell {

    private Bell() {
    }

    /** {pitch (times the strike note), loudness, how fast it dies away (per second), twin's offset (Hz)}. */
    private static final double[][] PARTIALS = {
            {0.5, 0.30, 0.8, 0},
            {1.0, 1.00, 1.2, 1.1},
            {1.183, 0.50, 1.7, 0},
            {1.506, 0.36, 2.1, 0},
            {2.0, 0.62, 2.5, 1.7},
            {2.514, 0.30, 3.2, 0},
            {2.662, 0.26, 3.6, 0},
            {3.011, 0.20, 4.4, 0},
            {4.166, 0.12, 6.0, 0},
            {5.433, 0.08, 8.5, 0},
    };

    /** The bell's sound: {@code seconds} of 16-bit samples at {@code rate} a second, strike note {@code note} Hz. */
    static short[] synth(int rate, double seconds, double note) {
        int n = (int) Math.round(rate * seconds);
        double[] buf = new double[n];
        double peak = 1e-9;
        double[] step = new double[PARTIALS.length], fade = new double[PARTIALS.length];
        for (int k = 0; k < PARTIALS.length; k++) {
            step[k] = 2 * Math.PI * note * PARTIALS[k][0] / rate;
            fade[k] = Math.exp(-PARTIALS[k][2] / rate);
        }
        double[] env = new double[PARTIALS.length];
        for (int k = 0; k < PARTIALS.length; k++) env[k] = PARTIALS[k][1];
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (int k = 0; k < PARTIALS.length; k++) {
                s += env[k] * Math.sin(step[k] * i);
                if (PARTIALS[k][3] > 0) {
                    s += 0.5 * env[k] * Math.sin((step[k] + 2 * Math.PI * PARTIALS[k][3] / rate) * i + 0.7);
                }
                env[k] *= fade[k];
            }
            s *= Math.min(1.0, i / (rate * 0.004)); // a 4 ms strike: no click
            buf[i] = s;
            peak = Math.max(peak, Math.abs(s));
        }
        short[] out = new short[n];
        double tail = rate * 0.06; // the last 60 ms fade to silence
        for (int i = 0; i < n; i++) {
            double end = Math.min(1.0, (n - 1 - i) / tail); // exactly silent at the last sample
            out[i] = (short) Math.round(buf[i] / peak * 0.85 * 32767 * end);
        }
        return out;
    }

    /** May a sound be made now: ringer on, no Do Not Disturb, no call, media volume up. */
    static boolean mayRing(Context c) {
        try {
            AudioManager am = c.getSystemService(AudioManager.class);
            if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL) return false;
            if (am.getMode() != AudioManager.MODE_NORMAL) return false;
            if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) return false;
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            return nm == null || nm.getCurrentInterruptionFilter() <= NotificationManager.INTERRUPTION_FILTER_ALL;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A bell made ready in the background, rung when asked (nothing if it isn't ready, or may not ring). */
    static final class Ready {

        private static final int RATE = 44100;
        private volatile short[] pcm;
        private volatile boolean cancelled;

        Ready(Context c) {
            if (!mayRing(c)) {
                cancelled = true;
                return;
            }
            new Thread(() -> pcm = synth(RATE, 3.0, 523.25), "bell").start();
        }

        void ring(float volume) {
            short[] p = pcm;
            if (cancelled || p == null) return;
            cancelled = true; // once
            new Thread(() -> {
                AudioTrack t = null;
                try {
                    t = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .setBufferSizeInBytes(p.length * 2)
                            .build();
                    t.write(p, 0, p.length);
                    t.setVolume(volume);
                    t.play();
                    AudioTrack done = t;
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        try {
                            done.release();
                        } catch (RuntimeException ignored) {
                        }
                    }, 3400);
                } catch (Throwable e) {
                    if (t != null) {
                        try {
                            t.release();
                        } catch (RuntimeException ignored) {
                        }
                    }
                }
            }, "bell-ring").start();
        }

        void cancel() {
            cancelled = true;
        }
    }
}
