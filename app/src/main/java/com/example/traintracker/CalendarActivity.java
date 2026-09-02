package com.example.traintracker;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Shows every trip ever logged on a single year-agnostic calendar running 1 January to
 * 31 December. Each day carries a dot sized and shaded by how many times that calendar day was
 * travelled, across all years, and tapping a day opens the trips behind it.
 */
public class CalendarActivity extends AppCompatActivity {

    private TrainDao trainDao;
    private YearCalendarView calendarView;
    private ScrollView scrollCalendar;
    private LinearLayout layoutMonthChips;
    private LinearLayout layoutLegendSwatches;
    private TextView tvCalDaysValue;
    private TextView tvCalDetail;
    private TextView tvCalBusiest;

    private String[] monthNames;

    /** Trips grouped by calendar day, keyed as {@code month * 100 + day}. */
    private final SparseArray<List<Trip>> tripsByDay = new SparseArray<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_calendar);

        trainDao = AppDatabase.getInstance(this).trainDao();

        calendarView = findViewById(R.id.calendarView);
        scrollCalendar = findViewById(R.id.scrollCalendar);
        layoutMonthChips = findViewById(R.id.layoutMonthChips);
        layoutLegendSwatches = findViewById(R.id.layoutLegendSwatches);
        tvCalDaysValue = findViewById(R.id.tvCalDaysValue);
        tvCalDetail = findViewById(R.id.tvCalDetail);
        tvCalBusiest = findViewById(R.id.tvCalBusiest);

        monthNames = new String[]{
                getString(R.string.lbl_january), getString(R.string.lbl_february),
                getString(R.string.lbl_march), getString(R.string.lbl_april),
                getString(R.string.lbl_may), getString(R.string.lbl_june),
                getString(R.string.lbl_july), getString(R.string.lbl_august),
                getString(R.string.lbl_september), getString(R.string.lbl_october),
                getString(R.string.lbl_november), getString(R.string.lbl_december)
        };

        calendarView.setMonthNames(monthNames);
        calendarView.setOnDayClickListener(this::showDayDialog);

        Calendar today = Calendar.getInstance();
        calendarView.setToday(today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH));

        buildLegend();
        buildMonthChips();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Trips can be added or edited elsewhere in the app, so rebuild on every return.
        loadTrips();
    }

    // --- Data ---------------------------------------------------------------------------------

    private void loadTrips() {
        tripsByDay.clear();

        int[][] counts = new int[12][];
        for (int m = 0; m < 12; m++) {
            counts[m] = new int[YearCalendarView.DAYS_IN_MONTH[m]];
        }

        int totalTrips = 0;
        int totalKm = 0;
        TreeSet<Integer> years = new TreeSet<>();

        for (Trip trip : trainDao.getAllTrips()) {
            trip.formatFields();

            int[] monthDay = resolveMonthDay(trip);
            if (monthDay == null) continue;

            int key = monthDay[0] * 100 + monthDay[1];
            List<Trip> dayTrips = tripsByDay.get(key);
            if (dayTrips == null) {
                dayTrips = new ArrayList<>();
                tripsByDay.put(key, dayTrips);
            }
            dayTrips.add(trip);

            counts[monthDay[0]][monthDay[1] - 1]++;
            totalTrips++;
            if (trip.km != null) totalKm += trip.km;
            if (trip.year != null) years.add(trip.year);
        }

        // Newest first inside each day, so the most recent journey reads at the top of the dialog.
        for (int i = 0; i < tripsByDay.size(); i++) {
            Collections.sort(tripsByDay.valueAt(i), (a, b) -> Long.compare(b.timestamp, a.timestamp));
        }

        calendarView.setCounts(counts);
        updateSummary(counts, totalTrips, totalKm, years.size());
    }

    /**
     * Works out which calendar day a trip belongs to.
     *
     * <p>The stored date is a display string formatted with the device locale, so it is parsed back
     * with that locale first. If the phone's language changed after the trip was saved the parse
     * fails, and the day is recovered from the leading digits of the string (the format always
     * starts with the day) combined with the month column Room stores alongside it.</p>
     *
     * @return {@code {month, day}} with a 0-based month, or {@code null} if neither source yields a
     *         usable date.
     */
    private int[] resolveMonthDay(Trip trip) {
        int month = -1;
        int day = -1;

        Date parsed = parseTripDate(trip.tripDate);
        if (parsed != null) {
            Calendar calendar = Calendar.getInstance();
            calendar.setTime(parsed);
            month = calendar.get(Calendar.MONTH);
            day = calendar.get(Calendar.DAY_OF_MONTH);
        } else {
            day = leadingDayOfMonth(trip.tripDate);
            if (trip.month != null) month = trip.month;
        }

        if (month < 0 || month > 11) return null;
        if (day < 1 || day > YearCalendarView.DAYS_IN_MONTH[month]) return null;
        return new int[]{month, day};
    }

    private static Date parseTripDate(String value) {
        if (value == null) return null;
        for (Locale locale : new Locale[]{Locale.getDefault(), Locale.ENGLISH}) {
            SimpleDateFormat format = new SimpleDateFormat("dd MMM yyyy", locale);
            format.setLenient(false);
            try {
                return format.parse(value);
            } catch (ParseException ignored) {
                // Try the next locale.
            }
        }
        return null;
    }

    /** Reads the day out of a "dd MMM yyyy" string without needing to know the month names. */
    private static int leadingDayOfMonth(String value) {
        if (value == null) return -1;
        int index = 0;
        int length = value.length();
        while (index < length && !Character.isDigit(value.charAt(index))) index++;

        int day = 0;
        int digits = 0;
        while (index < length && digits < 2 && Character.isDigit(value.charAt(index))) {
            day = day * 10 + (value.charAt(index) - '0');
            index++;
            digits++;
        }
        return digits > 0 ? day : -1;
    }

    // --- Header -------------------------------------------------------------------------------

    private void updateSummary(int[][] counts, int totalTrips, int totalKm, int yearCount) {
        int travelledDays = 0;
        int busiestMonth = -1;
        int busiestDay = -1;
        int busiestCount = 0;

        String[] monthSummaries = new String[12];

        for (int m = 0; m < 12; m++) {
            int monthDays = 0;
            int monthTrips = 0;
            for (int d = 0; d < YearCalendarView.DAYS_IN_MONTH[m]; d++) {
                int count = counts[m][d];
                if (count == 0) continue;
                monthDays++;
                monthTrips += count;
                travelledDays++;
                if (count > busiestCount) {
                    busiestCount = count;
                    busiestMonth = m;
                    busiestDay = d + 1;
                }
            }
            monthSummaries[m] = monthTrips == 0 ? "" : getString(R.string.cal_month_summary,
                    days(monthDays), trips(monthTrips));
        }

        calendarView.setMonthSummaries(monthSummaries);

        tvCalDaysValue.setText(String.valueOf(travelledDays));
        tvCalDetail.setText(getString(R.string.cal_stat_detail, trips(totalTrips),
                years(yearCount), totalKm));

        if (busiestCount > 0) {
            tvCalBusiest.setText(getString(R.string.cal_stat_busiest, busiestDay,
                    monthNames[busiestMonth], trips(busiestCount)));
        } else {
            tvCalBusiest.setText(getString(R.string.cal_stat_empty));
        }
    }

    private String trips(int count) {
        return countNoun(count, R.string.cal_noun_trip_one, R.string.cal_noun_trip_many);
    }

    private String days(int count) {
        return countNoun(count, R.string.cal_noun_day_one, R.string.cal_noun_day_many);
    }

    private String years(int count) {
        return countNoun(count, R.string.cal_noun_year_one, R.string.cal_noun_year_many);
    }

    /**
     * Counts a noun the way Romanian does: one takes the singular, two to nineteen take the bare
     * plural, and from twenty upwards the plural is introduced by "de" (22 de curse). The rule
     * repeats every hundred, so it keys off the last two digits.
     */
    private String countNoun(int count, int singularRes, int pluralRes) {
        if (count == 1) return getString(R.string.cal_count_plain, count, getString(singularRes));

        int lastTwo = count % 100;
        boolean needsDe = count != 0 && (lastTwo == 0 || lastTwo >= 20);
        int format = needsDe ? R.string.cal_count_de : R.string.cal_count_plain;
        return getString(format, count, getString(pluralRes));
    }

    private void buildLegend() {
        layoutLegendSwatches.removeAllViews();
        int gap = Math.round(dp(4f));
        int maxSize = Math.round(dp(15f));

        for (int level = 0; level <= 5; level++) {
            // The swatches grow the way the calendar dots do, so the legend explains both channels.
            int size = Math.round(dp(9f + level * 1.2f));

            View swatch = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setShape(GradientDrawable.OVAL);
            shape.setColor(calendarView.getLevelColor(level));
            swatch.setBackground(shape);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
            if (level > 0) params.setMarginStart(gap);
            params.topMargin = (maxSize - size) / 2;
            params.bottomMargin = params.topMargin;
            layoutLegendSwatches.addView(swatch, params);
        }
    }

    private void buildMonthChips() {
        layoutMonthChips.removeAllViews();
        int paddingH = Math.round(dp(16f));
        int paddingV = Math.round(dp(12f));
        int gap = Math.round(dp(6f));

        for (int m = 0; m < 12; m++) {
            final int month = m;
            TextView chip = new TextView(this);
            chip.setText(shortMonthName(monthNames[m]));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            chip.setTypeface(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD));
            chip.setTextColor(getColor(R.color.ink));
            chip.setBackgroundResource(R.drawable.chip_bg);
            chip.setPadding(paddingH, paddingV, paddingH, paddingV);
            chip.setGravity(Gravity.CENTER);
            chip.setOnClickListener(v -> scrollCalendar.smoothScrollTo(0, calendarView.getMonthTop(month)));

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (m > 0) params.setMarginStart(gap);
            layoutMonthChips.addView(chip, params);
        }
    }

    private static String shortMonthName(String name) {
        return name.length() > 3 ? name.substring(0, 3) : name;
    }

    // --- Day details --------------------------------------------------------------------------

    private void showDayDialog(int month, int day, int count) {
        View content = getLayoutInflater().inflate(R.layout.dialog_day_trips, null);

        TextView title = content.findViewById(R.id.tvDayTitle);
        TextView summary = content.findViewById(R.id.tvDaySummary);
        TextView yearsLine = content.findViewById(R.id.tvDayYears);
        LinearLayout tripsContainer = content.findViewById(R.id.layoutDayTrips);

        title.setText(getString(R.string.cal_day_title, day, monthNames[month]));

        List<Trip> dayTrips = tripsByDay.get(month * 100 + day);
        if (dayTrips == null || dayTrips.isEmpty()) {
            summary.setText(getString(R.string.cal_day_none));
            yearsLine.setVisibility(View.GONE);
        } else {
            int km = 0;
            int minutes = 0;
            TreeSet<Integer> years = new TreeSet<>(Collections.reverseOrder());
            for (Trip trip : dayTrips) {
                if (trip.km != null) km += trip.km;
                if (trip.duration != null) minutes += trip.duration;
                if (trip.year != null) years.add(trip.year);
            }

            summary.setText(getString(R.string.cal_day_summary, trips(dayTrips.size()), km,
                    formatTime(minutes)));
            if (years.isEmpty()) {
                yearsLine.setVisibility(View.GONE);
            } else {
                yearsLine.setText(getString(R.string.cal_day_years, TextUtils.join(", ", years)));
            }

            // Reuse the history row binding so a trip looks the same everywhere in the app.
            TripAdapter adapter = new TripAdapter(this, new ArrayList<>(dayTrips));
            for (int i = 0; i < adapter.getCount(); i++) {
                tripsContainer.addView(adapter.getView(i, null, tripsContainer));
            }
        }

        AlertDialog dialog = new AlertDialog.Builder(this).setView(content).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
        content.findViewById(R.id.btnDayClose).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private String formatTime(int totalMinutes) {
        if (totalMinutes == 0) return getString(R.string.stats_zero_min);
        return getString(R.string.stats_time, totalMinutes / 60, totalMinutes % 60);
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }
}
