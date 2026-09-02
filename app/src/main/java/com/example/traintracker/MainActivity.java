package com.example.traintracker;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.text.Editable;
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

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * The log screen: record one journey. Everything else in the app is a view onto what gets
 * recorded here, so this screen carries the running total for orientation, the route strip and
 * service fields as the primary content, one save action, and navigation kept deliberately quiet.
 */
public class MainActivity extends AppCompatActivity {

    private static final String DATE_PATTERN = "dd MMM yyyy";
    /** Matches the bound in {@link Trip}: above this the recorded times cannot be right. */
    private static final int MAX_PLAUSIBLE_SPEED_KMH = 200;
    private static final String TIME_PATTERN = "HH:mm";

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
    private Calendar calStartManual, calEndManual;
    private int manualYear, manualMonth, manualDay;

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
        prefs = getSharedPreferences("TrainAppPrefs", MODE_PRIVATE);

        bindViews();

        Calendar now = Calendar.getInstance();
        manualYear = now.get(Calendar.YEAR);
        manualMonth = now.get(Calendar.MONTH);
        manualDay = now.get(Calendar.DAY_OF_MONTH);
        selectedDateString = new SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).format(now.getTime());
        btnSelectDate.setText(selectedDateString);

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

        setMode(false);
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
        tabTimer.setOnClickListener(v -> setMode(false));
        tabManual.setOnClickListener(v -> setMode(true));
    }

    private void setMode(boolean manual) {
        manualMode = manual;
        tabTimer.setSelected(!manual);
        tabManual.setSelected(manual);
        layoutTimer.setVisibility(manual ? View.GONE : View.VISIBLE);
        layoutManualInputs.setVisibility(manual ? View.VISIBLE : View.GONE);

        if (manual) {
            calStartManual = null;
            calEndManual = null;
            btnStartTime.setText(R.string.placeholder_time_empty);
            btnEndTime.setText(R.string.placeholder_time_empty);
            btnSelectDate.setText(selectedDateString);
        }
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
        long startTime = prefs.getLong("START_TIME", 0);
        if (startTime == 0) {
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
            long elapsed = System.currentTimeMillis() - startTime;
            liveDurationMinutes = Math.max(1, (int) (elapsed / 60000L));
            prefs.edit().remove("START_TIME").apply();
            refreshTimerState();
            Toast.makeText(this, getString(R.string.msg_duration_calc, liveDurationMinutes),
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void startActiveTimer() {
        liveDurationMinutes = 0;
        prefs.edit().putLong("START_TIME", System.currentTimeMillis()).apply();
        refreshTimerState();
        Toast.makeText(this, R.string.msg_timer_started, Toast.LENGTH_SHORT).show();
    }

    /** Drives the live badge, the button, and whether the clock is ticking. */
    private void refreshTimerState() {
        boolean running = prefs.getLong("START_TIME", 0) != 0;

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
        long startTime = prefs.getLong("START_TIME", 0);
        long millis;
        if (startTime != 0) {
            millis = System.currentTimeMillis() - startTime;
        } else {
            millis = liveDurationMinutes * 60000L;
        }
        long totalSeconds = Math.max(0, millis / 1000L);
        tvElapsed.setText(String.format(Locale.getDefault(), "%02d:%02d:%02d",
                totalSeconds / 3600, (totalSeconds % 3600) / 60, totalSeconds % 60));
    }

    // --- Manual entry --------------------------------------------------------------------------

    private void showDatePicker() {
        DatePickerDialog dialog = new DatePickerDialog(this, (view, year, month, day) -> {
            manualYear = year;
            manualMonth = month;
            manualDay = day;

            Calendar picked = Calendar.getInstance();
            picked.set(year, month, day);
            selectedDateString = new SimpleDateFormat(DATE_PATTERN, Locale.getDefault())
                    .format(picked.getTime());
            btnSelectDate.setText(selectedDateString);
        }, manualYear, manualMonth, manualDay);
        dialog.show();
    }

    private void showTimePicker(boolean isStart) {
        Calendar reference = Calendar.getInstance();
        new TimePickerDialog(this, (view, hour, minute) -> {
            Calendar picked = Calendar.getInstance();
            picked.set(Calendar.HOUR_OF_DAY, hour);
            picked.set(Calendar.MINUTE, minute);

            String text = new SimpleDateFormat(TIME_PATTERN, Locale.getDefault())
                    .format(picked.getTime());
            if (isStart) {
                calStartManual = picked;
                btnStartTime.setText(text);
            } else {
                calEndManual = picked;
                btnEndTime.setText(text);
            }
            renderRecordPreview();
        }, reference.get(Calendar.HOUR_OF_DAY), reference.get(Calendar.MINUTE), true).show();
    }

    /** Minutes for the journey as currently filled in, or 0 when it is not yet known. */
    private int currentDurationMinutes() {
        if (!manualMode) return liveDurationMinutes;
        if (calStartManual == null || calEndManual == null) return 0;

        long diff = calEndManual.getTimeInMillis() - calStartManual.getTimeInMillis();
        if (diff < 0) diff += 24 * 60 * 60 * 1000L;   // an overnight service
        return (int) (diff / 60000L);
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
        SimpleDateFormat timeFormat = new SimpleDateFormat(TIME_PATTERN, Locale.getDefault());

        if (manualMode) {
            if (calStartManual == null || calEndManual == null) {
                toast(R.string.msg_error_select_times);
                return;
            }
            durationToSave = currentDurationMinutes();
            if (durationToSave <= 0) {
                toast(R.string.msg_error_invalid_time);
                return;
            }
            startTimeStr = timeFormat.format(calStartManual.getTime());
            endTimeStr = timeFormat.format(calEndManual.getTime());
            tripDate = selectedDateString;
            monthToSave = manualMonth;
            yearToSave = manualYear;
        } else {
            if (prefs.getLong("START_TIME", 0) != 0) {
                toast(R.string.msg_error_stop_timer);
                return;
            }
            if (liveDurationMinutes == 0) {
                toast(R.string.msg_error_use_timer);
                return;
            }
            durationToSave = liveDurationMinutes;

            long now = System.currentTimeMillis();
            endTimeStr = timeFormat.format(new Date(now));
            startTimeStr = timeFormat.format(new Date(now - durationToSave * 60000L));

            Calendar today = Calendar.getInstance();
            tripDate = new SimpleDateFormat(DATE_PATTERN, Locale.getDefault()).format(today.getTime());
            monthToSave = today.get(Calendar.MONTH);
            yearToSave = today.get(Calendar.YEAR);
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
        liveDurationMinutes = 0;
        if (manualMode) {
            // Manual entry is used to batch-add a day at a time, so the date is deliberately kept.
            calStartManual = null;
            calEndManual = null;
            btnStartTime.setText(R.string.placeholder_time_empty);
            btnEndTime.setText(R.string.placeholder_time_empty);
        }

        refreshTotals();
        refreshTimerState();
        updateWidget();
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
        input.setTextColor(getColor(R.color.ink));
        int currentMinYear = prefs.getInt("MIN_YEAR", 0);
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
                        prefs.edit().putInt("MIN_YEAR", 0).apply();
                        return;
                    }
                    try {
                        prefs.edit().putInt("MIN_YEAR", Integer.parseInt(value)).apply();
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
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/octet-stream");
        String fileName = "TrainBackup_"
                + new SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(new Date()) + ".db";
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
            AppDatabase.destroyInstance();
            File dbFile = getDatabasePath("TrainTrips.db");
            if (!dbFile.exists()) {
                toast(R.string.msg_no_export_data);
                trainDao = AppDatabase.getInstance(this).trainDao();
                return;
            }
            try (FileInputStream fis = new FileInputStream(dbFile);
                 ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "w");
                 FileOutputStream fos = new FileOutputStream(pfd.getFileDescriptor())) {
                byte[] buffer = new byte[8192];
                int length;
                while ((length = fis.read(buffer)) > 0) fos.write(buffer, 0, length);
            }
            trainDao = AppDatabase.getInstance(this).trainDao();
            toast(R.string.msg_backup_success);
        } catch (IOException e) {
            trainDao = AppDatabase.getInstance(this).trainDao();
            Toast.makeText(this, getString(R.string.msg_export_error, describe(e)),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void performImport(Uri uri) {
        File tempFile = new File(getCacheDir(), "import_temp.db");
        try {
            try (ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(uri, "r")) {
                if (pfd == null) {
                    toast(R.string.msg_import_error);
                    return;
                }
                try (FileInputStream fis = new FileInputStream(pfd.getFileDescriptor());
                     FileOutputStream fos = new FileOutputStream(tempFile)) {
                    byte[] buffer = new byte[8192];
                    int length;
                    while ((length = fis.read(buffer)) > 0) fos.write(buffer, 0, length);
                }
            }

            SQLiteDatabase source = SQLiteDatabase.openDatabase(
                    tempFile.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            AppDatabase.getInstance(this).clearAllTables();

            try (Cursor cursor = source.rawQuery("SELECT * FROM trips", null)) {
                while (cursor.moveToNext()) {
                    Trip trip = new Trip();
                    trip.start = stringFrom(cursor, "start");
                    trip.stop = stringFrom(cursor, "stop");
                    trip.type = stringFrom(cursor, "type");
                    trip.number = stringFrom(cursor, "number");
                    trip.km = intFrom(cursor, "km");
                    trip.duration = intFrom(cursor, "duration");
                    trip.tripDate = stringFrom(cursor, "trip_date");
                    trip.startTime = stringFrom(cursor, "start_time");
                    trip.endTime = stringFrom(cursor, "end_time");
                    trip.month = intFrom(cursor, "month");
                    trip.year = intFrom(cursor, "year");
                    trainDao.insertTrip(trip);
                }
            }

            try (Cursor cursor = source.rawQuery("SELECT * FROM stations", null)) {
                while (cursor.moveToNext()) {
                    String name = stringFrom(cursor, "name");
                    if (name != null) trainDao.insertStation(new Station(name));
                }
            }

            try (Cursor cursor = source.rawQuery("SELECT * FROM distances", null)) {
                while (cursor.moveToNext()) {
                    trainDao.insertDistance(new Distance(
                            stringFrom(cursor, "station1"),
                            stringFrom(cursor, "station2"),
                            intFrom(cursor, "km")));
                }
            }

            source.close();
            toast(R.string.msg_import_success);
            refreshTotals();
            renderRoute();
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.msg_import_failed, describe(e)),
                    Toast.LENGTH_LONG).show();
        } finally {
            if (tempFile.exists() && !tempFile.delete()) tempFile.deleteOnExit();
        }
    }

    /** Never put a raw stack trace on screen; a short reason is enough to act on. */
    private String describe(Exception e) {
        String message = e.getLocalizedMessage();
        if (message == null || message.trim().isEmpty()) {
            return e.getClass().getSimpleName();
        }
        return message.length() > 120 ? message.substring(0, 120) + "…" : message;
    }

    private String stringFrom(Cursor c, String column) {
        int index = c.getColumnIndex(column);
        return index != -1 ? c.getString(index) : null;
    }

    private Integer intFrom(Cursor c, String column) {
        int index = c.getColumnIndex(column);
        return (index != -1 && !c.isNull(index)) ? c.getInt(index) : null;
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
        Intent intent = new Intent(this, TrainWidget.class);
        intent.setAction(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        int[] ids = android.appwidget.AppWidgetManager.getInstance(getApplication())
                .getAppWidgetIds(new android.content.ComponentName(getApplication(), TrainWidget.class));
        intent.putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
        sendBroadcast(intent);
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
