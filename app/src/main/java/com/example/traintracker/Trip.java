package com.example.traintracker;

import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

import java.util.Calendar;

@Entity(tableName = "trips")
public class Trip {

    /** Nothing on this network runs faster than this; above it the recorded times are wrong. */
    private static final int MAX_PLAUSIBLE_SPEED_KMH = 200;

    @PrimaryKey(autoGenerate = true)
    @Nullable
    public Integer id;

    @Nullable
    public String start;
    @Nullable
    public String stop;
    @Nullable
    public String type;
    @Nullable
    public String number;
    
    @Nullable
    public Integer km;
    @Nullable
    public Integer duration;
    
    @ColumnInfo(name = "trip_date")
    @Nullable
    public String tripDate;
    
    @ColumnInfo(name = "start_time")
    @Nullable
    public String startTime;
    
    @ColumnInfo(name = "end_time")
    @Nullable
    public String endTime;
    
    @Nullable
    public Integer month;
    @Nullable
    public Integer year;

    // Derived fields for UI
    @Ignore
    public String route;
    @Ignore
    public String details;
    @Ignore
    public String kmFormatted;
    @Ignore
    public String durationText;
    @Ignore
    public String metaText;
    @Ignore
    public String timesText;
    @Ignore
    public String speedText;
    @Ignore
    public long timestamp;

    public Trip() {}

    public void formatFields() {
        // Rows imported from an older backup can have gaps; those show as a dash, not as "null".
        this.route = orDash(start) + " → " + orDash(stop);
        // `details` is what History searches over, so it keeps carrying the service and the date.
        this.details = orDash(type) + " " + orDash(number) + " · " + orDash(tripDate);
        this.metaText = this.details;
        this.timesText = orDash(startTime) + " – " + orDash(endTime);
        this.kmFormatted = (km != null ? km : 0) + " km";

        if (duration != null && duration > 0) {
            this.durationText = duration + " min";
        } else {
            this.durationText = "--";
        }

        // Average speed over the leg: the figure the app has always had the parts for. A result
        // above line speed means the stored duration is wrong, not that the train was fast, so
        // nothing is shown rather than a figure that cannot be true.
        this.speedText = "";
        if (km != null && km > 0 && duration != null && duration > 0) {
            int speed = Math.round(km * 60f / duration);
            if (speed <= MAX_PLAUSIBLE_SPEED_KMH) {
                this.speedText = speed + " km/h";
            }
        }

        Calendar date = TripTime.dateOf(this);
        if (date != null) {
            date.add(Calendar.MINUTE, Math.max(0, TripTime.minuteOfDay(startTime)));
            this.timestamp = date.getTimeInMillis();
        } else {
            this.timestamp = 0;
        }
    }

    private static String orDash(String value) {
        return value != null ? value : "--";
    }
}