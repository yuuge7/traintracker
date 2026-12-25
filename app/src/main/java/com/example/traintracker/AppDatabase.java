package com.example.traintracker;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(entities = {Trip.class, Station.class, Distance.class}, version = 2, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {
    static final String FILE_NAME = "TrainTrips.db";

    private static AppDatabase instance;

    public abstract TrainDao trainDao();

    public static synchronized AppDatabase getInstance(Context context) {
        if (instance == null) {
            instance = Room.databaseBuilder(context.getApplicationContext(),
                            AppDatabase.class, FILE_NAME)
                    .fallbackToDestructiveMigration()
                    .allowMainThreadQueries()
                    .build();
        }
        return instance;
    }

    public static synchronized void destroyInstance() {
        if (instance != null) {
            if (instance.isOpen()) {
                instance.close();
            }
            instance = null;
        }
    }
}