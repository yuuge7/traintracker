package com.example.traintracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

public class TripTimeTest {

    private Locale originalLocale;

    @Before
    public void rememberLocale() {
        originalLocale = Locale.getDefault();
        Locale.setDefault(Locale.ENGLISH);
    }

    @After
    public void restoreLocale() {
        Locale.setDefault(originalLocale);
    }

    private static Trip trip(String date, Integer month, Integer year) {
        Trip trip = new Trip();
        trip.tripDate = date;
        trip.month = month;
        trip.year = year;
        return trip;
    }

    private static void assertDate(int year, int month, int day, Calendar actual) {
        assertEquals(new GregorianCalendar(year, month, day).getTimeInMillis(), actual.getTimeInMillis());
    }

    @Test
    public void dateSurvivesAChangeOfPhoneLanguage() {
        assertDate(2025, Calendar.JULY, 7, TripTime.dateOf(trip("07 iul. 2025", 6, 2025)));
        assertDate(2024, Calendar.FEBRUARY, 29, TripTime.dateOf(trip("29 févr. 2024", 1, 2024)));
    }

    @Test
    public void dateIsParsedWhenMonthAndYearAreMissing() {
        assertDate(2024, Calendar.MARCH, 15, TripTime.dateOf(trip("15 Mar 2024", null, null)));
    }

    @Test
    public void unreadableDateIsNullAndNeverToday() {
        assertNull(TripTime.dateOf(trip(null, null, null)));
        assertNull(TripTime.dateOf(trip(null, 6, 2025)));
        assertNull(TripTime.dateOf(trip("garbage", null, 2025)));
        assertNull(TripTime.dateOf(trip("31 xyz 2025", Calendar.FEBRUARY, 2025)));
        assertNull(TripTime.dateOf(trip("07 xyz 2025", 12, 2025)));
    }

    @Test
    public void minuteOfDayReadsStoredTimes() {
        assertEquals(0, TripTime.minuteOfDay("00:00"));
        assertEquals(23 * 60 + 59, TripTime.minuteOfDay("23:59"));
        assertEquals(-1, TripTime.minuteOfDay(null));
        assertEquals(-1, TripTime.minuteOfDay("--:--"));
        assertEquals(-1, TripTime.minuteOfDay("24:00"));
        assertEquals("08:05", TripTime.formatMinuteOfDay(TripTime.minuteOfDay("08:05")));
    }

    @Test
    public void durationWrapsOverMidnight() {
        assertEquals(30, TripTime.minutesBetween(600, 630));
        assertEquals(90, TripTime.minutesBetween(23 * 60 + 30, 60));
        assertEquals(0, TripTime.minutesBetween(600, 600));
    }

    @Test
    public void tripWithGapsFormatsWithoutTheWordNull() {
        Trip trip = new Trip();
        trip.formatFields();
        assertEquals("-- → --", trip.route);
        assertEquals("-- -- · --", trip.details);
        assertEquals("0 km", trip.kmFormatted);
        assertEquals(0, trip.timestamp);
    }

    @Test
    public void foreignDateStillSortsByWhenItHappened() {
        Trip trip = trip("07 iul. 2025", 6, 2025);
        trip.startTime = "08:30";
        trip.formatFields();
        assertEquals(new GregorianCalendar(2025, Calendar.JULY, 7, 8, 30).getTimeInMillis(), trip.timestamp);
    }

    @Test
    public void foldIgnoresCaseAndBothRomanianSpellings() {
        assertEquals(Text.fold("Pitesti"), Text.fold(" PITEȘTI "));
        // Comma below and cedilla: two encodings of the same letters.
        assertEquals(Text.fold("Pietroșița"), Text.fold("Pietroşiţa"));
        assertNotEquals(Text.fold("Titu"), Text.fold("Titus"));
        assertEquals("", Text.fold(null));
    }
}
