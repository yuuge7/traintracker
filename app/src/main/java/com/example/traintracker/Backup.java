package com.example.traintracker;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteException;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Copies the database out to a file the user picked, and reads one back in. */
final class Backup {

    /** The chosen file is not a TrainTracker backup. Nothing was changed. */
    static final class InvalidBackupException extends Exception {
        InvalidBackupException(Throwable cause) {
            super(cause);
        }
    }

    private Backup() {}

    /** Closes the shared database to flush it to disk, so any DAO held by the caller goes stale. */
    static void exportTo(Context context, Uri target) throws IOException {
        AppDatabase.destroyInstance();
        // "wt" and not "w": since Android 10 "w" no longer truncates, so writing over a longer
        // file would leave its tail behind.
        try (InputStream in = new FileInputStream(context.getDatabasePath(AppDatabase.FILE_NAME));
             OutputStream out = context.getContentResolver().openOutputStream(target, "wt")) {
            if (out == null) throw new FileNotFoundException(target.toString());
            copy(in, out);
        }
    }

    /**
     * Replaces everything in the database with the contents of a backup.
     *
     * <p>The backup is read completely before anything is deleted, and the swap is a single
     * transaction, so a bad file or a failure half way leaves the current data as it was.</p>
     */
    static void importFrom(Context context, Uri source) throws IOException, InvalidBackupException {
        File temp = new File(context.getCacheDir(), "import_temp.db");
        // Also clears a leftover journal, which SQLite would otherwise replay into the new file.
        SQLiteDatabase.deleteDatabase(temp);
        try {
            try (InputStream in = context.getContentResolver().openInputStream(source);
                 OutputStream out = new FileOutputStream(temp)) {
                if (in == null) throw new FileNotFoundException(source.toString());
                copy(in, out);
            }

            List<Trip> trips;
            List<Station> stations;
            List<Distance> distances;
            try (SQLiteDatabase db = SQLiteDatabase.openDatabase(
                    temp.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY)) {
                trips = readTrips(db);
                stations = readStations(db);
                distances = readDistances(db);
            } catch (SQLiteException | IllegalArgumentException e) {
                throw new InvalidBackupException(e);
            }

            AppDatabase.getInstance(context).trainDao().replaceAll(trips, stations, distances);
        } finally {
            SQLiteDatabase.deleteDatabase(temp);
        }
    }

    private static List<Trip> readTrips(SQLiteDatabase db) {
        List<Trip> trips = new ArrayList<>();
        try (Cursor cursor = db.rawQuery("SELECT * FROM trips", null)) {
            // Some other app's database may well have a table called trips too.
            cursor.getColumnIndexOrThrow("start");
            cursor.getColumnIndexOrThrow("stop");
            cursor.getColumnIndexOrThrow("trip_date");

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
                if (trip.month == null || trip.year == null) {
                    // Totals are summed over these two, so a trip without them would not count.
                    Calendar date = TripTime.dateOf(trip);
                    if (date != null) {
                        trip.month = date.get(Calendar.MONTH);
                        trip.year = date.get(Calendar.YEAR);
                    }
                }
                trips.add(trip);
            }
        }
        return trips;
    }

    private static List<Station> readStations(SQLiteDatabase db) {
        List<Station> stations = new ArrayList<>();
        if (!hasTable(db, "stations")) return stations;
        try (Cursor cursor = db.rawQuery("SELECT * FROM stations", null)) {
            while (cursor.moveToNext()) {
                String name = stringFrom(cursor, "name");
                if (name != null) stations.add(new Station(name));
            }
        }
        return stations;
    }

    private static List<Distance> readDistances(SQLiteDatabase db) {
        List<Distance> distances = new ArrayList<>();
        if (!hasTable(db, "distances")) return distances;
        try (Cursor cursor = db.rawQuery("SELECT * FROM distances", null)) {
            while (cursor.moveToNext()) {
                distances.add(new Distance(stringFrom(cursor, "station1"),
                        stringFrom(cursor, "station2"), intFrom(cursor, "km")));
            }
        }
        return distances;
    }

    private static boolean hasTable(SQLiteDatabase db, String name) {
        try (Cursor cursor = db.rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", new String[]{name})) {
            return cursor.moveToFirst();
        }
    }

    private static String stringFrom(Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index != -1 ? cursor.getString(index) : null;
    }

    private static Integer intFrom(Cursor cursor, String column) {
        int index = cursor.getColumnIndex(column);
        return index != -1 && !cursor.isNull(index) ? cursor.getInt(index) : null;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[8192];
        int length;
        while ((length = in.read(buffer)) > 0) out.write(buffer, 0, length);
    }
}
