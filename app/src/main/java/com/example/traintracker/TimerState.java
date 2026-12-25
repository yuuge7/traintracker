package com.example.traintracker;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * The journey timer's state, in one place.
 *
 * <p>The timer can be started from the app or from the home screen widget, and stopped from
 * either, so neither of them can own it. Both read and write it through here.</p>
 *
 * <p>A stopped timer leaves its measurement behind as {@link #getPendingMinutes(SharedPreferences)}
 * until a trip is saved from it. That is what keeps a journey timed on the widget from being lost
 * before it reaches the log screen, and what survives the app's process being killed.</p>
 */
final class TimerState {

    private static final String PREFS_NAME = "TrainAppPrefs";
    private static final String KEY_START_TIME = "START_TIME";
    private static final String KEY_PENDING_MINUTES = "PENDING_MINUTES";
    private static final String KEY_PENDING_END = "PENDING_END";

    private TimerState() {}

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    static boolean isRunning(SharedPreferences prefs) {
        return prefs.getLong(KEY_START_TIME, 0L) != 0L;
    }

    static long getStartTime(SharedPreferences prefs) {
        return prefs.getLong(KEY_START_TIME, 0L);
    }

    /** Minutes measured by a stopped timer that have not been saved as a trip yet. */
    static int getPendingMinutes(SharedPreferences prefs) {
        return prefs.getInt(KEY_PENDING_MINUTES, 0);
    }

    /**
     * When the pending measurement was stopped. The trip may only be saved hours later, and it has
     * to be filed under the time it happened rather than the time it was saved.
     */
    static long getPendingEnd(SharedPreferences prefs) {
        return prefs.getLong(KEY_PENDING_END, System.currentTimeMillis());
    }

    /** Begins timing now, discarding any measurement that had not been saved. */
    static void start(SharedPreferences prefs) {
        prefs.edit()
                .putLong(KEY_START_TIME, System.currentTimeMillis())
                .remove(KEY_PENDING_MINUTES)
                .remove(KEY_PENDING_END)
                .apply();
    }

    /**
     * Stops timing and keeps the result.
     *
     * @return the measured minutes, rounded up to at least one, or 0 if nothing was running.
     */
    static int stop(SharedPreferences prefs) {
        long startTime = getStartTime(prefs);
        if (startTime == 0L) return 0;

        long now = System.currentTimeMillis();
        int minutes = Math.max(1, (int) ((now - startTime) / 60_000L));
        prefs.edit()
                .remove(KEY_START_TIME)
                .putInt(KEY_PENDING_MINUTES, minutes)
                .putLong(KEY_PENDING_END, now)
                .apply();
        return minutes;
    }

    /** Called once the measurement has been written into a trip, or deliberately dropped. */
    static void clearPending(SharedPreferences prefs) {
        prefs.edit().remove(KEY_PENDING_MINUTES).remove(KEY_PENDING_END).apply();
    }

    /** Milliseconds on the clock right now: counting up while running, otherwise what was measured. */
    static long elapsedMillis(SharedPreferences prefs) {
        long startTime = getStartTime(prefs);
        if (startTime != 0L) {
            return Math.max(0L, System.currentTimeMillis() - startTime);
        }
        return getPendingMinutes(prefs) * 60_000L;
    }
}
