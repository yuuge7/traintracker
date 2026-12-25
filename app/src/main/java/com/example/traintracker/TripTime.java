package com.example.traintracker;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

/**
 * Reads the dates and clock times a trip was stored with.
 *
 * <p>A trip's date is stored as a display string whose month name follows the language the phone
 * had at the time ("07 iul. 2025"), so it cannot be parsed reliably once the language, or just the
 * system's month abbreviations, change. The month and year are also stored as numbers, and those
 * plus the leading day are enough to rebuild the date in any language.</p>
 */
final class TripTime {

    static final String DATE_PATTERN = "dd MMM yyyy";
    static final int MINUTES_PER_DAY = 24 * 60;

    private TripTime() {}

    /** Midnight at the start of the trip's day, or {@code null} when no usable date is stored. */
    static Calendar dateOf(Trip trip) {
        if (trip.month != null && trip.year != null) {
            Calendar fromColumns = date(trip.year, trip.month, leadingDay(trip.tripDate));
            if (fromColumns != null) return fromColumns;
        }
        return parseDate(trip.tripDate);
    }

    private static Calendar date(int year, int month, int day) {
        if (month < Calendar.JANUARY || month > Calendar.DECEMBER || day < 1) return null;
        Calendar calendar = new GregorianCalendar(year, month, 1);
        if (day > calendar.getActualMaximum(Calendar.DAY_OF_MONTH)) return null;
        calendar.set(Calendar.DAY_OF_MONTH, day);
        return calendar;
    }

    private static Calendar parseDate(String value) {
        if (value == null) return null;
        for (Locale locale : new Locale[]{Locale.getDefault(), Locale.ENGLISH, new Locale("ro")}) {
            SimpleDateFormat format = new SimpleDateFormat(DATE_PATTERN, locale);
            format.setLenient(false);
            try {
                Date parsed = format.parse(value);
                if (parsed == null) continue;
                Calendar calendar = new GregorianCalendar();
                calendar.setTime(parsed);
                return calendar;
            } catch (java.text.ParseException ignored) {
                // Try the next locale.
            }
        }
        return null;
    }

    /** Reads the day out of a "dd MMM yyyy" string without needing to know the month names. */
    private static int leadingDay(String value) {
        if (value == null) return -1;
        int index = 0;
        while (index < value.length() && !Character.isDigit(value.charAt(index))) index++;

        int end = index;
        int day = 0;
        while (end < value.length() && end - index < 2 && Character.isDigit(value.charAt(end))) {
            day = day * 10 + Character.digit(value.charAt(end), 10);
            end++;
        }
        return end > index ? day : -1;
    }

    /** Minutes since midnight for an "HH:mm" string, or -1 when it is missing or malformed. */
    static int minuteOfDay(String value) {
        if (value == null) return -1;
        String[] parts = value.trim().split(":");
        if (parts.length != 2) return -1;
        try {
            int hour = Integer.parseInt(parts[0]);
            int minute = Integer.parseInt(parts[1]);
            if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return -1;
            return hour * 60 + minute;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** "HH:mm" for a minute of the day. */
    static String formatMinuteOfDay(int minuteOfDay) {
        return String.format(Locale.getDefault(), "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    /** Whole minutes from departure to arrival; an arrival before the departure is the next day. */
    static int minutesBetween(int startMinute, int endMinute) {
        return Math.floorMod(endMinute - startMinute, MINUTES_PER_DAY);
    }

    static String formatDate(Calendar date) {
        return new SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).format(date.getTime());
    }
}
