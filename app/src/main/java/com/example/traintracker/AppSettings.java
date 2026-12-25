package com.example.traintracker;

import android.content.Context;

/** What the user chose in Settings. */
final class AppSettings {

    private static final String KEY_MIN_YEAR = "MIN_YEAR";

    private AppSettings() {}

    /** The first year History and Stats show, or 0 when they show every year. */
    static int getMinYear(Context context) {
        return TimerState.prefs(context).getInt(KEY_MIN_YEAR, 0);
    }

    static void setMinYear(Context context, int year) {
        TimerState.prefs(context).edit().putInt(KEY_MIN_YEAR, year).apply();
    }
}
