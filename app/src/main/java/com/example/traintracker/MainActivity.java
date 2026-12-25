package com.example.traintracker;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;

/**
 * The log screen: record one journey. Everything else in the app is a view onto what gets
 * recorded here, so this screen carries the running total for orientation, the route strip and
 * service fields as the primary content, one save action, and navigation kept deliberately quiet.
 */
public class MainActivity extends AppCompatActivity {

    /** Set by the widget: true opens the screen on manual entry, false on the timer. */
    static final String EXTRA_MANUAL_MODE = "com.example.traintracker.EXTRA_MANUAL_MODE";

    private static final String STATE_ORIGIN = "origin";
    private static final String STATE_DESTINATION = "destination";
    private static final String STATE_MANUAL_MODE = "manualMode";
    private static final String STATE_DATE_CHOSEN = "dateChosen";
    private static final String STATE_DATE = "date";
    private static final String STATE_START_MINUTE = "startMinute";
    private static final String STATE_END_MINUTE = "endMinute";

    /** A departure or arrival that has not been picked yet. */
    private static final int NOT_SET = -1;
    /** Matches the bound in {@link Trip}: above this the recorded times cannot be right. */
    private static final int MAX_PLAUSIBLE_SPEED_KMH = 200;

    private TextView fieldOrigin, fieldDestination, tvDistance;
    private TextView tabTimer, tabManual;
    private TextView tvTotalKm, tvTotalTime, tvYearLabel, tvElapsed, tvRecordPreview;
    private TextView btnTimer, btnSave, btnSelectDate, btnStartTime, btnEndTime;
    private TextView btnHistory, btnStats, btnCalendar, btnStationManager, btnSettings;
    private TextView btnExport, btnImport;
    private ImageButton btnSwapStations;
    private EditText etTrainNumber;
    private RadioGroup radioGroupType;
    private LinearLayout layoutTimer, layoutManualInputs, layoutLiveBadge;
    private View layoutRouteStrip;
    private RouteRailView routeRail;

    private TrainDao trainDao;
    private SharedPreferences prefs;

    private String selectedOrigin;
    private String selectedDestination;
    private boolean manualMode = false;
    private int liveDurationMinutes = 0;

    private String selectedDateString = "";
    /** Minutes of the day. Whole minutes, so the seconds at which they were picked cannot matter. */
    private int manualStartMinute = NOT_SET, manualEndMinute = NOT_SET;
    private int manualYear, manualMonth, manualDay;
    /** Until a date is picked the manual form follows today, even if the app stays open overnight. */
    private boolean dateChosen = false;

    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refreshElapsed();
            ticker.postDelayed(this, 1000L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        trainDao = AppDatabase.getInstance(this).trainDao();
        prefs = TimerState.prefs(this);

        bindViews();

        setManualDate(Calendar.getInstance());

        List<String> stations = getStations();
        selectedOrigin = stations.get(0);
        selectedDestination = stations.size() > 1 ? stations.get(1) : stations.get(0);
        renderRoute();

        wireRouteStrip();
        wireMode();
        wireActions();
        wireNavigation();

        etTrainNumber.addTextChangedListener(new SimpleWatcher(this::renderRecordPreview));
        radioGroupType.setOnCheckedChangeListener((group, id) -> renderRecordPreview());

        if (savedInstanceState != null) {
            restoreForm(savedInstanceState);
        } else {
            setMode(getIntent().getBooleanExtra(EXTRA_MANUAL_MODE, false));
        }
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.hasExtra(EXTRA_MANUAL_MODE)) {
            switchMode(intent.getBooleanExtra(EXTRA_MANUAL_MODE, false));
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_ORIGIN, selectedOrigin);
        outState.putString(STATE_DESTINATION, selectedDestination);
        outState.putBoolean(STATE_MANUAL_MODE, manualMode);
        outState.putBoolean(STATE_DATE_CHOSEN, dateChosen);
        outState.putIntArray(STATE_DATE, new int[]{manualYear, manualMonth, manualDay});
        outState.putInt(STATE_START_MINUTE, manualStartMinute);
        outState.putInt(STATE_END_MINUTE, manualEndMinute);
    }

    /** Rotation, or dark mode switching on, recreates the screen; a half-filled form survives it. */
    private void restoreForm(Bundle state) {
        selectedOrigin = state.getString(STATE_ORIGIN, selectedOrigin);
        selectedDestination = state.getString(STATE_DESTINATION, selectedDestination);
        renderRoute();

        setMode(state.getBoolean(STATE_MANUAL_MODE));

        int[] date = state.getIntArray(STATE_DATE);
        dateChosen = state.getBoolean(STATE_DATE_CHOSEN);
        if (dateChosen && date != null) {
            setManualDate(new GregorianCalendar(date[0], date[1], date[2]));
        }
        setManualTimes(state.getInt(STATE_START_MINUTE, NOT_SET),
                state.getInt(STATE_END_MINUTE, NOT_SET));
    }

    private void bindViews() {
        fieldOrigin = findViewById(R.id.fieldOrigin);
        fieldDestination = findViewById(R.id.fieldDestination);
        tvDistance = findViewById(R.id.tvDistance);
        routeRail = findViewById(R.id.routeRail);
        layoutRouteStrip = findViewById(R.id.layoutRouteStrip);
        btnSwapStations = findViewById(R.id.btnSwapStations);

        tabTimer = findViewById(R.id.tabTimer);
        tabManual = findViewById(R.id.tabManual);

        tvYearLabel = findViewById(R.id.tvYearLabel);
        tvTotalKm = findViewById(R.id.tvTotalKm);
        tvTotalTime = findViewById(R.id.tvTotalTime);
        tvElapsed = findViewById(R.id.tvElapsed);
        tvRecordPreview = findViewById(R.id.tvRecordPreview);
        layoutLiveBadge = findViewById(R.id.layoutLiveBadge);

        radioGroupType = findViewById(R.id.radioGroupType);
        etTrainNumber = findViewById(R.id.etTrainNumber);

        layoutTimer = findViewById(R.id.layoutTimer);
        layoutManualInputs = findViewById(R.id.layoutManualInputs);
        btnTimer = findViewById(R.id.btnTimer);
        btnSelectDate = findViewById(R.id.btnSelectDate);
        btnStartTime = findViewById(R.id.btnStartTime);
        btnEndTime = findViewById(R.id.btnEndTime);
        btnSave = findViewById(R.id.btnSave);

        btnHistory = findViewById(R.id.btnHistory);
        btnStats = findViewById(R.id.btnStats);
        btnCalendar = findViewById(R.id.btnCalendar);
        btnStationManager = findViewById(R.id.btnStationManager);
        btnSettings = findViewById(R.id.btnSettings);
        btnExport = findViewById(R.id.btnExport);
        btnImport = findViewById(R.id.btnImport);
    }

    // --- Route strip ---------------------------------------------------------------------------

    private void wireRouteStrip() {
        fieldOrigin.setOnClickListener(v -> pickStation(true));
        fieldDestination.setOnClickListener(v -> pickStation(false));

        btnSwapStations.setOnClickListener(v -> {
            String previousOrigin = selectedOrigin;
            selectedOrigin = selectedDestination;
            selectedDestination = previousOrigin;
            renderRoute();
        });

        // Keep the rail's nodes on the vertical centres of the two station rows, whatever the
        // rows measure to at the user's text size.
        layoutRouteStrip.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        routeRail.setNodes(
                                fieldOrigin.getTop() + fieldOrigin.getHeight() / 2f,
                                fieldDestination.getTop() + fieldDestination.getHeight() / 2f);
                    }
                });
    }

    private void pickStation(boolean isOrigin) {
        List<String> stations = getStations();
        String current = isOrigin ? selectedOrigin : selectedDestination;
        int checked = Math.max(0, stations.indexOf(current));
        CharSequence[] items = stations.toArray(new CharSequence[0]);

        new AlertDialog.Builder(this)
                .setTitle(isOrigin ? R.string.pick_origin : R.string.pick_destination)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    if (isOrigin) {
                        selectedOrigin = stations.get(which);
                    } else {
                        selectedDestination = stations.get(which);
                    }
                    renderRoute();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.dialog_btn_cancel, null)
                .show();
    }

    private void renderRoute() {
        fieldOrigin.setText(selectedOrigin);
        fieldDestination.setText(selectedDestination);

        int km = calculateDistance(selectedOrigin, selectedDestination);
        if (km > 0) {
            tvDistance.setText(getString(R.string.route_distance, km));
            tvDistance.setTextColor(getColor(R.color.ink));
        } else {
            tvDistance.setText(getString(R.string.route_distance_unknown));
            tvDistance.setTextColor(getColor(R.color.ink_faint));
        }
        renderRecordPreview();
    }

    private List<String> getStations() {
        List<String> combined = new ArrayList<>();
        combined.add(getString(R.string.bucuresti));
        combined.add(getString(R.string.targoviste));
        combined.add(getString(R.string.titu));
        combined.add(getString(R.string.gaesti));
        combined.add(getString(R.string.pitesti));
        combined.add(getString(R.string.vulcana_pandele));
        combined.add(getString(R.string.pietrosita));

        for (String s : trainDao.getAllStationNames()) {
            if (!combined.contains(s)) combined.add(s);
        }
        return combined;
    }

    // --- Mode ----------------------------------------------------------------------------------

    private void wireMode() {
        tabTimer.setOnClickListener(v -> switchMode(false));
        tabManual.setOnClickListener(v -> switchMode(true));
    }

    /** Pressing the mode that is already on leaves the times picked in it alone. */
    private void switchMode(boolean manual) {
        if (manual != manualMode) setMode(manual);
    }

    private void setMode(boolean manual) {
        manualMode = manual;
        tabTimer.setSelected(!manual);
        tabManual.setSelected(manual);
        layoutTimer.setVisibility(manual ? View.GONE : View.VISIBLE);
        layoutManualInputs.setVisibility(manual ? View.VISIBLE : View.GONE);

        if (manual) setManualTimes(NOT_SET, NOT_SET);
        renderRecordPreview();
    }

    // --- Timer ---------------------------------------------------------------------------------

    private void wireActions() {
        btnTimer.setOnClickListener(v -> handleTimer());
        btnSave.setOnClickListener(v -> saveTrip());
        btnSelectDate.setOnClickListener(v -> showDatePicker());
        btnStartTime.setOnClickListener(v -> showTimePicker(true));
        btnEndTime.setOnClickListener(v -> showTimePicker(false));
        btnExport.setOnClickListener(v -> startExport());
        btnImport.setOnClickListener(v -> startImport());
    }

    private void handleTimer() {
        if (!TimerState.isRunning(prefs)) {
            if (liveDurationMinutes > 0) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.dialog_timer_running_title)
                        .setMessage(getString(R.string.dialog_timer_running_msg, liveDurationMinutes))
                        .setPositiveButton(R.string.dialog_timer_running_confirm,
                                (d, w) -> startActiveTimer())
                        .setNegativeButton(R.string.dialog_btn_cancel, null)
                        .show();
            } else {
                startActiveTimer();
            }
        } else {
            liveDurationMinutes = TimerState.stop(prefs);
            refreshTimerState();
            updateWidget();
            Toast.makeText(this, getString(R.string.msg_duration_calc, liveDurationMinutes),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void startActiveTimer() {
        TimerState.start(prefs);
        liveDurationMinutes = 0;
        refreshTimerState();
        updateWidget();
        Toast.makeText(this, R.string.msg_timer_started, Toast.LENGTH_SHORT).show();
    }

    /** Drives the live badge, the button, and whether the clock is ticking. */
    private void refreshTimerState() {
        boolean running = TimerState.isRunning(prefs);

        layoutLiveBadge.setVisibility(running ? View.VISIBLE : View.GONE);
        btnTimer.setText(running ? R.string.btn_stop_timer : R.string.btn_start_timer);
        btnTimer.setBackgroundResource(running
                ? R.drawable.bg_action_live
                : R.drawable.bg_action_secondary);
        btnTimer.setTextColor(getColor(running ? R.color.on_fill_action : R.color.ink));

        // The clock only earns its size once there is a time on it.
        boolean hasTime = running || liveDurationMinutes > 0;
        tvElapsed.setVisibility(hasTime ? View.VISIBLE : View.GONE);
        tvElapsed.setTextColor(getColor(running ? R.color.live : R.color.ink));

        ticker.removeCallbacks(tick);
        if (running) {
            ticker.post(tick);
        } else {
            refreshElapsed();
        }
        renderRecordPreview();
    }

    private void refreshElapsed() {
        long totalSeconds = Math.max(0, TimerState.elapsedMillis(prefs) / 1000L);
        tvElapsed.setText(String.format(Locale.getDefault(), "%02d:%02d:%02d",
                totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60));
    }

    // --- Manual entry --------------------------------------------------------------------------

    private void setManualDate(Calendar date) {
        manualYear = date.get(Calendar.YEAR);
        manualMonth = date.get(Calendar.MONTH);
        manualDay = date.get(Calendar.DAY_OF_MONTH);
        selectedDateString = TripTime.formatDate(date);
        btnSelectDate.setText(selectedDateString);
    }

    private void setManualTimes(int startMinute, int endMinute) {
        manualStartMinute = startMinute;
        manualEndMinute = endMinute;
        btnStartTime.setText(timeText(startMinute));
        btnEndTime.setText(timeText(endMinute));
        renderRecordPreview();
    }

    private String timeText(int minuteOfDay) {
        return minuteOfDay == NOT_SET
                ? getString(R.string.placeholder_time_empty)
                : TripTime.formatMinuteOfDay(minuteOfDay);
    }

    private void showDatePicker() {
        new DatePickerDialog(this, (view, year, month, day) -> {
            dateChosen = true;
            setManualDate(new GregorianCalendar(year, month, day));
        }, manualYear, manualMonth, manualDay).show();
    }

    private void showTimePicker(boolean isStart) {
        int shown = isStart ? manualStartMinute : manualEndMinute;
        if (shown == NOT_SET) {
            Calendar now = Calendar.getInstance();
            shown = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        }
        new TimePickerDialog(this, (view, hour, minute) -> {
            int picked = hour * 60 + minute;
            if (isStart) {
                setManualTimes(picked, manualEndMinute);
            } else {
                setManualTimes(manualStartMinute, picked);
            }
        }, shown / 60, shown % 60, true).show();
    }

    /** Minutes for the journey as currently filled in, or 0 when it is not yet known. */
    private int currentDurationMinutes() {
        if (!manualMode) return liveDurationMinutes;
        if (manualStartMinute == NOT_SET || manualEndMinute == NOT_SET) return 0;
        return TripTime.minutesBetween(manualStartMinute, manualEndMinute);
    }

    // --- The record preview --------------------------------------------------------------------

    /**
     * Shows the record exactly as it will be filed, including average speed - the one figure the
     * app has always had the ingredients for and never worked out.
     */
    private void renderRecordPreview() {
        int km = calculateDistance(selectedOrigin, selectedDestination);
        int minutes = currentDurationMinutes();
        String number = etTrainNumber.getText().toString().trim();
        String type = selectedType();

        if (km <= 0 || number.isEmpty()) {
            // A prompt is a sentence, so it is set in the body face, not the figures face.
            tvRecordPreview.setTypeface(Typeface.SANS_SERIF);
            tvRecordPreview.setText(R.string.record_preview_empty);
            tvRecordPreview.setTextColor(getColor(R.color.ink_faint));
            return;
        }

        tvRecordPreview.setTypeface(Typeface.MONOSPACE);
        tvRecordPreview.setTextColor(getColor(R.color.ink_dim));

        int speed = minutes > 0 ? Math.round(km * 60f / minutes) : 0;
        if (speed > 0 && speed <= MAX_PLAUSIBLE_SPEED_KMH) {
            tvRecordPreview.setText(getString(R.string.record_preview, type, number, km, minutes, speed));
        } else if (minutes > 0) {
            // Times that imply an impossible speed are shown without one, not with a wrong one.
            tvRecordPreview.setText(getString(R.string.record_preview_no_speed, type, number, km, minutes));
        } else {
            tvRecordPreview.setText(getString(R.string.record_preview_partial, type, number, km));
        }
    }

    private String selectedType() {
        RadioButton checked = findViewById(radioGroupType.getCheckedRadioButtonId());
        return checked != null ? checked.getText().toString() : getString(R.string.class_r);
    }

    // --- Save ----------------------------------------------------------------------------------

    private void saveTrip() {
        String number = etTrainNumber.getText().toString().trim();
        if (number.isEmpty()) {
            etTrainNumber.setError(getString(R.string.msg_error_train_num));
            etTrainNumber.requestFocus();
            return;
        }
        if (selectedOrigin.equals(selectedDestination)) {
            toast(R.string.msg_error_stations);
            return;
        }

        int km = calculateDistance(selectedOrigin, selectedDestination);
        if (km == 0) {
            toast(R.string.msg_error_unknown_route);
            return;
        }

        int durationToSave;
        String startTimeStr, endTimeStr, tripDate;
        int monthToSave, yearToSave;

        if (manualMode) {
            if (manualStartMinute == NOT_SET || manualEndMinute == NOT_SET) {
                toast(R.string.msg_error_select_times);
                return;
            }
            durationToSave = currentDurationMinutes();
            if (durationToSave <= 0) {
                toast(R.string.msg_error_invalid_time);
                return;
            }
            startTimeStr = TripTime.formatMinuteOfDay(manualStartMinute);
            endTimeStr = TripTime.formatMinuteOfDay(manualEndMinute);
            tripDate = selectedDateString;
            monthToSave = manualMonth;
            yearToSave = manualYear;
        } else {
            if (TimerState.isRunning(prefs)) {
                toast(R.string.msg_error_stop_timer);
                return;
            }
            if (liveDurationMinutes == 0) {
                toast(R.string.msg_error_use_timer);
                return;
            }
            durationToSave = liveDurationMinutes;

            // Filed under when the journey happened, which is not when Save was pressed: a timer
            // stopped from the widget can wait here for hours.
            Calendar end = Calendar.getInstance();
            end.setTimeInMillis(TimerState.getPendingEnd(prefs));
            Calendar start = (Calendar) end.clone();
            start.add(Calendar.MINUTE, -durationToSave);

            startTimeStr = TripTime.formatMinuteOfDay(minuteOfDay(start));
            endTimeStr = TripTime.formatMinuteOfDay(minuteOfDay(end));
            // The day of departure, as in manual entry, for a journey that crosses midnight.
            tripDate = TripTime.formatDate(start);
            monthToSave = start.get(Calendar.MONTH);
            yearToSave = start.get(Calendar.YEAR);
        }

        Trip trip = new Trip();
        trip.start = selectedOrigin;
        trip.stop = selectedDestination;
        trip.type = selectedType();
        trip.number = number;
        trip.km = km;
        trip.duration = durationToSave;
        trip.tripDate = tripDate;
        trip.startTime = startTimeStr;
        trip.endTime = endTimeStr;
        trip.month = monthToSave;
        trip.year = yearToSave;

        trainDao.insertTrip(trip);
        toast(R.string.msg_saved);

        etTrainNumber.setText("");
        if (manualMode) {
            // Manual entry is used to batch-add a day at a time, so the date is deliberately kept.
            // A timed journey still waiting to be saved is a different trip and is kept as well.
            setManualTimes(NOT_SET, NOT_SET);
        } else {
            // The measurement has been written into a trip, so it is no longer pending anywhere.
            TimerState.clearPending(prefs);
            liveDurationMinutes = 0;
        }

        refreshTotals();
        refreshTimerState();
        updateWidget();
    }

    private static int minuteOfDay(Calendar calendar) {
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE);
    }

    // --- Totals and navigation -------------------------------------------------------------------

    private void refreshTotals() {
        int year = Calendar.getInstance().get(Calendar.YEAR);
        Integer kmObj = trainDao.getTotalKmForYear(year);
        Integer durObj = trainDao.getTotalDurationForYear(year);
        int totalKm = kmObj != null ? kmObj : 0;
        int totalMinutes = durObj != null ? durObj : 0;

        tvYearLabel.setText(getString(R.string.lbl_ytd_year, year));
        // The unit is a separate view in condensed type, so only the figure goes here.
        tvTotalKm.setText(String.valueOf(totalKm));
        tvTotalTime.setText(getString(R.string.stats_time, totalMinutes / 60, totalMinutes % 60));
    }

    private void wireNavigation() {
        btnHistory.setOnClickListener(v -> startActivity(new Intent(this, HistoryActivity.class)));
        btnStats.setOnClickListener(v -> startActivity(new Intent(this, StatsActivity.class)));
        btnCalendar.setOnClickListener(v -> startActivity(new Intent(this, CalendarActivity.class)));
        btnStationManager.setOnClickListener(v ->
                startActivity(new Intent(this, StationManagerActivity.class)));
        btnSettings.setOnClickListener(v -> showSettingsDialog());
    }

    private void showSettingsDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        // Typing a new year replaces the old one instead of being added in front of it.
        input.setSelectAllOnFocus(true);
        input.setTextColor(getColor(R.color.ink));
        int currentMinYear = AppSettings.getMinYear(this);
        if (currentMinYear > 0) input.setText(String.valueOf(currentMinYear));

        int pad = getResources().getDimensionPixelSize(R.dimen.space_5);
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setPadding(pad, 0, pad, 0);
        wrapper.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_settings_title)
                .setMessage(R.string.dialog_settings_msg)
                .setView(wrapper)
                .setPositiveButton(R.string.dialog_btn_save, (dialog, which) -> {
                    String value = input.getText().toString().trim();
                    if (value.isEmpty()) {
                        AppSettings.setMinYear(this, 0);
                        return;
                    }
                    try {
                        AppSettings.setMinYear(this, Integer.parseInt(value));
                    } catch (NumberFormatException ignored) {
                        // Leave the previous setting in place rather than clearing it.
                    }
                })
                .setNegativeButton(R.string.dialog_btn_cancel, null)
                .show();
    }

    // --- Backup --------------------------------------------------------------------------------

    private final ActivityResultLauncher<Intent> exportLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) performExport(uri);
                }
            });

    private final ActivityResultLauncher<Intent> importLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    Uri uri = result.getData().getData();
                    if (uri != null) performImport(uri);
                }
            });

    private void startExport() {
        // Checked before the file picker, which creates the file as soon as a name is confirmed.
        if (trainDao.countAllRows() == 0) {
            toast(R.string.msg_no_export_data);
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        String fileName = "TrainBackup_"
                + new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date()) + ".db";
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        exportLauncher.launch(intent);
    }

    private void startImport() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dialog_import_title)
                .setMessage(R.string.dialog_import_msg)
                .setPositiveButton(R.string.dialog_import_confirm, (dialog, which) -> {
                    toast(R.string.msg_select_db);
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    importLauncher.launch(intent);
                })
                .setNegativeButton(R.string.dialog_btn_cancel, null)
                .show();
    }

    private void performExport(Uri uri) {
        try {
            Backup.exportTo(this, uri);
            toast(R.string.msg_backup_success);
        } catch (IOException | RuntimeException e) {
            // Document providers report a refused or vanished file with unchecked exceptions too.
            Toast.makeText(this, getString(R.string.msg_export_error, describe(e)),
                    Toast.LENGTH_LONG).show();
        } finally {
            trainDao = AppDatabase.getInstance(this).trainDao();
        }
    }

    private void performImport(Uri uri) {
        try {
            Backup.importFrom(this, uri);
            toast(R.string.msg_import_success);
        } catch (Backup.InvalidBackupException e) {
            toast(R.string.msg_import_error);
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, getString(R.string.msg_import_failed, describe(e)),
                    Toast.LENGTH_LONG).show();
        }

        // The stations picked before the import may not exist in the data that replaced them.
        List<String> stations = getStations();
        if (!stations.contains(selectedOrigin)) selectedOrigin = stations.get(0);
        if (!stations.contains(selectedDestination)) selectedDestination = stations.get(1);
        refreshTotals();
        renderRoute();
        updateWidget();
    }

    /** Never put a raw stack trace on screen; a short reason is enough to act on. */
    private String describe(Exception e) {
        String message = e.getLocalizedMessage();
        if (message == null || message.trim().isEmpty()) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 120 ? message.substring(0, 120) + "…" : message;
    }

    // --- Distances -----------------------------------------------------------------------------

    private int calculateDistance(String s1, String s2) {
        if (s1 == null || s2 == null || s1.equals(s2)) return 0;

        Integer stored = trainDao.getDistance(s1, s2);
        if (stored != null && stored > 0) return stored;

        if (isRoute(s1, s2, R.string.bucuresti, R.string.targoviste)) return 80;
        if (isRoute(s1, s2, R.string.targoviste, R.string.titu)) return 32;
        if (isRoute(s1, s2, R.string.bucuresti, R.string.titu)) return 48;
        if (isRoute(s1, s2, R.string.targoviste, R.string.vulcana_pandele)) return 13;
        if (isRoute(s1, s2, R.string.targoviste, R.string.pietrosita)) return 35;
        if (isRoute(s1, s2, R.string.vulcana_pandele, R.string.pietrosita)) return 22;
        if (isRoute(s1, s2, R.string.titu, R.string.pitesti)) return 60;
        if (isRoute(s1, s2, R.string.bucuresti, R.string.pitesti)) return 108;
        if (isRoute(s1, s2, R.string.titu, R.string.gaesti)) return 22;
        if (isRoute(s1, s2, R.string.gaesti, R.string.pitesti)) return 38;
        if (isRoute(s1, s2, R.string.bucuresti, R.string.gaesti)) return 70;
        if (isRoute(s1, s2, R.string.bucuresti, R.string.pietrosita)) return 115;
        if (isRoute(s1, s2, R.string.bucuresti, R.string.vulcana_pandele)) return 93;
        return 0;
    }

    private boolean isRoute(String s1, String s2, int first, int second) {
        String a = getString(first);
        String b = getString(second);
        return (s1.equals(a) && s2.equals(b)) || (s1.equals(b) && s2.equals(a));
    }

    // --- Lifecycle -----------------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        // The widget can start or stop the timer while this screen is away, so the pending
        // measurement is re-read here rather than kept only in memory.
        liveDurationMinutes = TimerState.getPendingMinutes(prefs);
        if (!dateChosen) setManualDate(Calendar.getInstance());
        refreshTotals();
        refreshTimerState();
        renderRoute();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ticker.removeCallbacks(tick);
    }

    private void updateWidget() {
        TrainWidget.refreshAll(this);
    }

    private void toast(int messageRes) {
        Toast.makeText(this, messageRes, Toast.LENGTH_SHORT).show();
    }

    /** Text watcher that only cares about the final value. */
    private static class SimpleWatcher implements TextWatcher {
        private final Runnable onChanged;

        SimpleWatcher(Runnable onChanged) {
            this.onChanged = onChanged;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(Editable s) {
            onChanged.run();
        }
    }
}
