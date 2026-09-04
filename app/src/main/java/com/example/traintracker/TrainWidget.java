package com.example.traintracker;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

import java.util.Calendar;

/**
 * Home screen widget for the journey timer.
 *
 * <p>The timer's state lives entirely in {@link TimerState}, so the widget and the app always
 * agree about it. The widget shows one of three states: a journey running, a measured journey
 * waiting to be filled in and saved, or nothing in progress.</p>
 */
public class TrainWidget extends AppWidgetProvider {

    /** Starts the timer when nothing is running, and stops it when something is. */
    static final String ACTION_TOGGLE_TIMER = "com.example.traintracker.ACTION_TOGGLE_TIMER";

    private static final int REQUEST_TOGGLE = 0;
    private static final int REQUEST_OPEN = 1;

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId);
        }
    }

    /** Redraws every placed widget. Call this whenever the timer state changes anywhere. */
    static void refreshAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        ComponentName provider = new ComponentName(context.getPackageName(), TrainWidget.class.getName());
        int[] ids = manager.getAppWidgetIds(provider);
        if (ids == null || ids.length == 0) return;

        for (int id : ids) {
            updateAppWidget(context, manager, id);
        }
    }

    static void updateAppWidget(Context context, AppWidgetManager appWidgetManager, int appWidgetId) {
        TrainDao trainDao = AppDatabase.getInstance(context).trainDao();
        SharedPreferences prefs = TimerState.prefs(context);

        int currentYear = Calendar.getInstance().get(Calendar.YEAR);
        Integer kmObj = trainDao.getTotalKmForYear(currentYear);
        Integer durObj = trainDao.getTotalDurationForYear(currentYear);
        int totalKm = kmObj != null ? kmObj : 0;
        int totalMinutes = durObj != null ? durObj : 0;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_layout);
        views.setTextViewText(R.id.widgetYear, String.valueOf(currentYear));
        views.setTextViewText(R.id.widgetKm, context.getString(R.string.stats_km, totalKm));
        views.setTextViewText(R.id.widgetDuration,
                context.getString(R.string.stats_time, totalMinutes / 60, totalMinutes % 60));

        boolean running = TimerState.isRunning(prefs);
        int pendingMinutes = TimerState.getPendingMinutes(prefs);

        if (running) {
            // The accent appears on the widget for the same single reason it appears anywhere: now.
            views.setTextViewText(R.id.widgetBtnAction, context.getString(R.string.widget_btn_stop));
            views.setInt(R.id.widgetBtnAction, "setBackgroundResource", R.drawable.bg_action_live);
            views.setTextColor(R.id.widgetBtnAction, context.getColor(R.color.on_fill_action));
            views.setTextViewText(R.id.widgetStatusText, context.getString(R.string.widget_running));
            views.setTextColor(R.id.widgetStatusText, context.getColor(R.color.live));
            // Stop really stops. It used to open the app and leave the timer running.
            views.setOnClickPendingIntent(R.id.widgetBtnAction, togglePendingIntent(context));

        } else if (pendingMinutes > 0) {
            // A journey was timed but never filled in, so the widget offers to finish it rather
            // than starting a new one over the top of it.
            views.setTextViewText(R.id.widgetBtnAction, context.getString(R.string.widget_btn_save));
            views.setInt(R.id.widgetBtnAction, "setBackgroundResource", R.drawable.bg_action_primary);
            views.setTextColor(R.id.widgetBtnAction, context.getColor(R.color.on_fill_action));
            views.setTextViewText(R.id.widgetStatusText,
                    context.getString(R.string.widget_pending, pendingMinutes));
            views.setTextColor(R.id.widgetStatusText, context.getColor(R.color.ink_dim));
            views.setOnClickPendingIntent(R.id.widgetBtnAction, openAppPendingIntent(context));

        } else {
            views.setTextViewText(R.id.widgetBtnAction, context.getString(R.string.widget_btn_start));
            views.setInt(R.id.widgetBtnAction, "setBackgroundResource", R.drawable.bg_action_primary);
            views.setTextColor(R.id.widgetBtnAction, context.getColor(R.color.on_fill_action));
            views.setTextViewText(R.id.widgetStatusText, context.getString(R.string.widget_ready));
            views.setTextColor(R.id.widgetStatusText, context.getColor(R.color.ink_faint));
            views.setOnClickPendingIntent(R.id.widgetBtnAction, togglePendingIntent(context));
        }

        views.setTextViewText(R.id.widgetBtnManual, context.getString(R.string.widget_btn_manual));
        views.setOnClickPendingIntent(R.id.widgetBtnManual, openAppPendingIntent(context));

        appWidgetManager.updateAppWidget(appWidgetId, views);
    }

    private static PendingIntent togglePendingIntent(Context context) {
        Intent intent = new Intent(context, TrainWidget.class);
        intent.setAction(ACTION_TOGGLE_TIMER);
        return PendingIntent.getBroadcast(context, REQUEST_TOGGLE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent openAppPendingIntent(Context context) {
        Intent intent = new Intent(context, MainActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, REQUEST_OPEN, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);

        if (!ACTION_TOGGLE_TIMER.equals(intent.getAction())) return;

        SharedPreferences prefs = TimerState.prefs(context);
        if (TimerState.isRunning(prefs)) {
            TimerState.stop(prefs);
        } else {
            TimerState.start(prefs);
        }
        refreshAll(context);
    }
}
