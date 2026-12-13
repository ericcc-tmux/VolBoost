package com.boost.volume;

import java.util.Locale;

/** Small helpers for showing the boost amount. */
final class Boost {
    private Boost() { }

    /** Max boost on the slider: 320 dB (32000 millibels). */
    static final int MAX_MB = 32000;

    /** Above this the slider turns red: it gets very loud and distorts. */
    static final int DANGER_MB = 2000;

    /** Signal level as a percentage, like store booster apps show it (100% = no boost). */
    static long percent(int mb) {
        return Math.round(100 * Math.pow(10, mb / 2000.0));
    }

    static String label(int mb) {
        return String.format(Locale.US, "+%d dB  (%,d%%)", Math.round(mb / 100f), percent(mb));
    }
}
