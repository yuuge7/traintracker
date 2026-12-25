package com.example.traintracker;

import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.GregorianCalendar;
import java.util.List;

public class HistoryActivity extends AppCompatActivity {

    TrainDao trainDao;
    ArrayList<Trip> allTrips;
    /** Everything the search matched, newest first. */
    ArrayList<Trip> matchingTrips;
    /** What the list shows: the matches, or a ranking of them. */
    ArrayList<Trip> currentFilteredTrips;
    TripAdapter adapter;

    ListView listView;
    EditText etSearch;
    TextView tvFilterStats;
    TextView btnSortDuration, btnSortDistance;
    View layoutEmpty;
    TextView tvEmptyTitle, tvEmptyBody;

    boolean isAscendingDuration = true;
    boolean isAscendingDistance = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        listView = findViewById(R.id.listViewHistory);
        etSearch = findViewById(R.id.etSearch);
        tvFilterStats = findViewById(R.id.tvFilterStats);
        btnSortDuration = findViewById(R.id.btnSortDuration);
        btnSortDistance = findViewById(R.id.btnSortDistance);
        layoutEmpty = findViewById(R.id.layoutEmpty);
        tvEmptyTitle = findViewById(R.id.tvEmptyTitle);
        tvEmptyBody = findViewById(R.id.tvEmptyBody);

        trainDao = AppDatabase.getInstance(this).trainDao();

        loadData();

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterTrips(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnSortDuration.setOnClickListener(v -> {
            if (matchingTrips.isEmpty()) return;
            showRanking(Comparator.comparingInt(t -> orZero(t.duration)), isAscendingDuration);
            isAscendingDuration = !isAscendingDuration;
            // The active sort is shown by which chip is filled, not by an arrow glyph.
            btnSortDuration.setSelected(true);
            btnSortDistance.setSelected(false);
        });

        btnSortDistance.setOnClickListener(v -> {
            if (matchingTrips.isEmpty()) return;
            showRanking(Comparator.comparingInt(t -> orZero(t.km)), isAscendingDistance);
            isAscendingDistance = !isAscendingDistance;
            btnSortDistance.setSelected(true);
            btnSortDuration.setSelected(false);
        });

        listView.setOnItemClickListener((parent, view, position, id) -> {
            Trip selectedTrip = currentFilteredTrips.get(position);
            showEditDialog(selectedTrip);
        });

        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            Trip selectedTrip = currentFilteredTrips.get(position);
            showDeleteDialog(selectedTrip);
            return true;
        });
    }

    private void loadData() {
        allTrips = new ArrayList<>(trainDao.getAllTrips());
        for (Trip trip : allTrips) {
            trip.formatFields();
        }
        filterTrips(etSearch.getText().toString());
    }

    private void filterTrips(String query) {
        matchingTrips = new ArrayList<>();

        // Compared without case or diacritics, so they never have to be typed.
        String cleanQuery = Text.fold(query);
        for (Trip t : allTrips) {
            if (Text.fold(t.route).contains(cleanQuery) || Text.fold(t.details).contains(cleanQuery)) {
                matchingTrips.add(t);
            }
        }
        Collections.sort(matchingTrips, (t1, t2) -> Long.compare(t2.timestamp, t1.timestamp));

        btnSortDuration.setSelected(false);
        btnSortDistance.setSelected(false);
        isAscendingDuration = true;
        isAscendingDistance = true;

        showTrips(matchingTrips);
        updateEmptyState(query);
    }

    /** Ranks the matches, leaving out the years the user excluded from rankings in Settings. */
    private void showRanking(Comparator<Trip> order, boolean ascending) {
        int minYear = TimerState.prefs(this).getInt("MIN_YEAR", 0);
        ArrayList<Trip> ranked = new ArrayList<>(matchingTrips);
        if (minYear > 0) ranked.removeIf(t -> orZero(t.year) < minYear);
        Collections.sort(ranked, ascending ? order : order.reversed());

        showTrips(ranked);
        layoutEmpty.setVisibility(ranked.isEmpty() ? View.VISIBLE : View.GONE);
        if (ranked.isEmpty()) {
            tvEmptyTitle.setText(getString(R.string.history_no_ranked_title, minYear));
            tvEmptyBody.setText(R.string.history_no_ranked_body);
        }
    }

    /** Fills the list, and keeps the totals above it describing exactly the rows below. */
    private void showTrips(ArrayList<Trip> trips) {
        currentFilteredTrips = trips;
        adapter = new TripAdapter(this, trips);
        listView.setAdapter(adapter);

        int totalKm = 0;
        int totalMinutes = 0;
        for (Trip t : trips) {
            totalKm += orZero(t.km);
            totalMinutes += orZero(t.duration);
        }
        updateStatsUI(totalKm, totalMinutes);
    }

    private static int orZero(Integer value) {
        return value != null ? value : 0;
    }

    /**
     * Nothing to show is two different situations, and they need different copy: no trips have
     * ever been saved, or the search matched none of the ones that have.
     */
    private void updateEmptyState(String query) {
        boolean hasResults = !currentFilteredTrips.isEmpty();
        layoutEmpty.setVisibility(hasResults ? View.GONE : View.VISIBLE);
        if (hasResults) return;

        if (allTrips.isEmpty()) {
            tvEmptyTitle.setText(R.string.history_empty_title);
            tvEmptyBody.setText(R.string.history_empty_body);
        } else {
            tvEmptyTitle.setText(getString(R.string.history_no_results_title, query.trim()));
            tvEmptyBody.setText(R.string.history_no_results_body);
        }
    }

    private void updateStatsUI(int totalKm, int totalMinutes) {
        String timeString;
        if (totalMinutes == 0) timeString = getString(R.string.stats_zero_min);
        else timeString = getString(R.string.stats_time, totalMinutes / 60, totalMinutes % 60);

        tvFilterStats.setText(getString(R.string.filter_stats_text, totalKm, timeString));
    }

    private void showEditDialog(final Trip trip) {
        View view = getLayoutInflater().inflate(R.layout.dialog_edit_trip, null);

        RadioGroup rgType = view.findViewById(R.id.rgEditType);
        EditText etNumber = view.findViewById(R.id.etEditNumber);
        TextView btnDate = view.findViewById(R.id.btnEditDate);
        TextView btnStart = view.findViewById(R.id.btnEditStartTime);
        TextView btnEnd = view.findViewById(R.id.btnEditEndTime);

        ((RadioButton) view.findViewById(R.id.rbEditR)).setChecked(true);
        if (trip.type != null) {
            if (trip.type.equals("R-E")) ((RadioButton)view.findViewById(R.id.rbEditRE)).setChecked(true);
            else if (trip.type.equals("IR")) ((RadioButton)view.findViewById(R.id.rbEditIR)).setChecked(true);
            else if (trip.type.equals("IC")) ((RadioButton)view.findViewById(R.id.rbEditIC)).setChecked(true);
            else if (trip.type.equals("IRN")) ((RadioButton)view.findViewById(R.id.rbEditIRN)).setChecked(true);
        }

        etNumber.setText(trip.number);
        btnDate.setText(trip.tripDate);
        btnStart.setText(trip.startTime);
        btnEnd.setText(trip.endTime);

        // Only what is changed here gets written back. A field that cannot be read stays as it was
        // stored instead of being replaced with the current date or time.
        final Calendar storedDate = TripTime.dateOf(trip);
        final Calendar[] pickedDate = {null};
        final int storedStart = TripTime.minuteOfDay(trip.startTime);
        final int storedEnd = TripTime.minuteOfDay(trip.endTime);
        final int[] start = {storedStart};
        final int[] end = {storedEnd};

        btnDate.setOnClickListener(v -> {
            Calendar shown = pickedDate[0] != null ? pickedDate[0]
                    : storedDate != null ? storedDate : Calendar.getInstance();
            new DatePickerDialog(this, (vw, y, m, d) -> {
                pickedDate[0] = new GregorianCalendar(y, m, d);
                btnDate.setText(TripTime.formatDate(pickedDate[0]));
            }, shown.get(Calendar.YEAR), shown.get(Calendar.MONTH), shown.get(Calendar.DAY_OF_MONTH)).show();
        });
        btnStart.setOnClickListener(v -> pickTime(btnStart, start));
        btnEnd.setOnClickListener(v -> pickTime(btnEnd, end));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_edit_title)
                .setView(view)
                .setPositiveButton(R.string.dialog_btn_save, null)
                .setNegativeButton(R.string.dialog_btn_cancel, null)
                .show();

        // Set after show(), because a listener given to the builder always closes the dialog, and a
        // validation error would then throw away everything else that was edited.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String number = etNumber.getText().toString().trim();
            if (number.isEmpty()) {
                Toast.makeText(this, R.string.msg_error_edit_train_num, Toast.LENGTH_SHORT).show();
                return;
            }

            boolean timesChanged = start[0] != storedStart || end[0] != storedEnd;
            if (timesChanged && start[0] == end[0]) {
                Toast.makeText(this, R.string.msg_error_invalid_time, Toast.LENGTH_SHORT).show();
                return;
            }

            RadioButton selectedType = view.findViewById(rgType.getCheckedRadioButtonId());
            trip.type = selectedType.getText().toString();
            trip.number = number;
            if (timesChanged) {
                if (start[0] >= 0) trip.startTime = TripTime.formatMinuteOfDay(start[0]);
                if (end[0] >= 0) trip.endTime = TripTime.formatMinuteOfDay(end[0]);
                if (start[0] >= 0 && end[0] >= 0) {
                    trip.duration = TripTime.minutesBetween(start[0], end[0]);
                }
            }
            if (pickedDate[0] != null) {
                trip.tripDate = TripTime.formatDate(pickedDate[0]);
                trip.month = pickedDate[0].get(Calendar.MONTH);
                trip.year = pickedDate[0].get(Calendar.YEAR);
            }

            trainDao.updateTrip(trip);
            Toast.makeText(this, R.string.msg_trip_updated, Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            loadData();
            TrainWidget.refreshAll(this);
        });
    }

    private void pickTime(TextView field, int[] minuteOfDay) {
        int shown = minuteOfDay[0];
        if (shown < 0) {
            Calendar now = Calendar.getInstance();
            shown = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        }
        new TimePickerDialog(this, (view, hour, minute) -> {
            minuteOfDay[0] = hour * 60 + minute;
            field.setText(TripTime.formatMinuteOfDay(minuteOfDay[0]));
        }, shown / 60, shown % 60, true).show();
    }

    private void showDeleteDialog(final Trip trip) {
        new AlertDialog.Builder(this)
                .setTitle(getString(R.string.dialog_delete_title))
                .setMessage(getString(R.string.dialog_delete_msg, trip.route, trip.kmFormatted))
                .setPositiveButton(getString(R.string.dialog_btn_yes), (dialog, which) -> {
                    trainDao.deleteTrip(trip.id);
                    Toast.makeText(HistoryActivity.this, getString(R.string.msg_deleted), Toast.LENGTH_SHORT).show();
                    loadData();
                    TrainWidget.refreshAll(this);
                })
                .setNegativeButton(getString(R.string.dialog_btn_no), null)
                .show();
    }
}
