package com.example.traintracker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.customview.widget.ExploreByTouchHelper;

import java.util.List;

/**
 * A year-agnostic calendar: 1 January through 31 December, with no year attached.
 * Every day of the year is drawn as a dot whose size and brightness encode how many trips were
 * ever logged on that calendar day, counted across all the years present in the database.
 *
 * <p>Because the view is year-agnostic there is no meaningful weekday alignment (1 March falls on
 * a different weekday every year), so each month is simply laid out seven days per row starting at
 * day 1. February always keeps a 29th slot so trips logged on a leap day are never dropped.</p>
 */
public class YearCalendarView extends View {

    /** Notified when the user taps a day cell. {@code month} is 0-based, {@code day} is 1-based. */
    public interface OnDayClickListener {
        void onDayClick(int month, int day, int count);
    }

    /** Puts a day into words for screen readers. */
    public interface DayDescriber {
        String describe(int month, int day, int count);
    }

    /** Days drawn per month. February keeps 29 so leap-day trips still have a cell. */
    public static final int[] DAYS_IN_MONTH = {31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    private static final int COLUMNS = 7;
    private static final int LEVELS = 5;

    // Sequential ramp: "no travel" sits nearest the ground and each further level steps toward
    // ink, so lightness carries the count. Achromatic on purpose - the app's one saturated
    // colour is reserved for now, and a density chart is not now.
    private final int[] levelColors = new int[LEVELS + 1];
    private int colorEmptyText;
    private int colorInkLow;
    private int colorInkHigh;
    private int colorMonthTitle;
    private int colorMonthSub;
    private int colorToday;
    private int colorSelected;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dayTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint monthTitlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint monthSubPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int[][] counts = new int[12][];
    private int maxCount = 0;

    private final String[] monthNames = new String[12];
    private final String[] monthSummaries = new String[12];

    private int selectedMonth = -1;
    private int selectedDay = -1;
    private int todayMonth = -1;
    private int todayDay = -1;

    // Layout metrics, recomputed whenever the width changes.
    private float contentLeft;
    private float cellWidth;
    private float cellHeight;
    private float monthHeaderHeight;
    private float monthGap;
    private final float[] monthTop = new float[12];
    private int totalHeight;

    private float downX;
    private float downY;
    private int touchSlop;
    private OnDayClickListener listener;
    private DayDescriber describer = (month, day, count) -> day + " " + monthNames[month] + ", " + count;
    private final DayAccessHelper accessHelper = new DayAccessHelper();

    public YearCalendarView(Context context) {
        super(context);
        init();
    }

    public YearCalendarView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public YearCalendarView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        levelColors[0] = getColorCompat(R.color.cal_level_0);
        levelColors[1] = getColorCompat(R.color.cal_level_1);
        levelColors[2] = getColorCompat(R.color.cal_level_2);
        levelColors[3] = getColorCompat(R.color.cal_level_3);
        levelColors[4] = getColorCompat(R.color.cal_level_4);
        levelColors[5] = getColorCompat(R.color.cal_level_5);
        colorEmptyText = getColorCompat(R.color.cal_empty_ink);
        colorInkLow = getColorCompat(R.color.cal_ink_low);
        colorInkHigh = getColorCompat(R.color.cal_ink_high);
        colorMonthTitle = getColorCompat(R.color.ink);
        colorMonthSub = getColorCompat(R.color.ink_dim);
        colorToday = getColorCompat(R.color.live);
        colorSelected = getColorCompat(R.color.ink);

        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(dp(2f));

        dayTextPaint.setTextAlign(Paint.Align.CENTER);

        // Same three type roles as the rest of the app: condensed for headings, mono for figures.
        monthTitlePaint.setColor(colorMonthTitle);
        monthTitlePaint.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        monthTitlePaint.setTextSize(sp(18f));

        monthSubPaint.setColor(colorMonthSub);
        monthSubPaint.setTypeface(Typeface.MONOSPACE);
        monthSubPaint.setTextAlign(Paint.Align.RIGHT);
        monthSubPaint.setTextSize(sp(11f));

        dayTextPaint.setTypeface(Typeface.MONOSPACE);

        monthHeaderHeight = dp(34f);
        monthGap = dp(12f);
        touchSlop = ViewConfiguration.get(getContext()).getScaledTouchSlop();

        for (int m = 0; m < 12; m++) {
            counts[m] = new int[DAYS_IN_MONTH[m]];
            monthNames[m] = String.valueOf(m + 1);
        }
        setClickable(true);
        ViewCompat.setAccessibilityDelegate(this, accessHelper);
    }

    private int getColorCompat(int resId) {
        return getResources().getColor(resId, getContext().getTheme());
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }

    /**
     * Supplies the travel counts for every day of the year.
     *
     * @param counts one array per month, each sized to match {@link #DAYS_IN_MONTH}, holding the
     *               number of trips logged on that calendar day across every year on record.
     */
    public void setCounts(int[][] counts) {
        this.counts = counts;
        this.maxCount = 0;
        for (int m = 0; m < 12; m++) {
            for (int d = 0; d < DAYS_IN_MONTH[m]; d++) {
                if (counts[m][d] > maxCount) maxCount = counts[m][d];
            }
        }
        invalidate();
        accessHelper.invalidateRoot();
    }

    public void setDayDescriber(DayDescriber describer) {
        this.describer = describer;
        accessHelper.invalidateRoot();
    }

    public void setMonthNames(String[] names) {
        System.arraycopy(names, 0, this.monthNames, 0, 12);
        invalidate();
    }

    /** Caption drawn at the right of each month header; a null or empty entry draws nothing. */
    public void setMonthSummaries(String[] summaries) {
        System.arraycopy(summaries, 0, this.monthSummaries, 0, 12);
        invalidate();
    }

    /** Marks today with a ring in the accent. Today is the one thing on this screen that is now. */
    public void setToday(int month, int day) {
        this.todayMonth = month;
        this.todayDay = day;
        invalidate();
    }

    public void setSelectedDay(int month, int day) {
        this.selectedMonth = month;
        this.selectedDay = day;
        invalidate();
    }

    public void setOnDayClickListener(OnDayClickListener listener) {
        this.listener = listener;
    }

    public int getMaxCount() {
        return maxCount;
    }

    /** Colour used for a given intensity level, so a legend can be built from the same ramp. */
    public int getLevelColor(int level) {
        return levelColors[Math.max(0, Math.min(LEVELS, level))];
    }

    /** Y offset of a month's header inside this view, for scroll-to-month jumps. */
    public int getMonthTop(int month) {
        if (month < 0 || month > 11) return 0;
        return Math.round(monthTop[month]);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        computeMetrics(width);
        setMeasuredDimension(width, totalHeight);
    }

    private void computeMetrics(int width) {
        int usable = width - getPaddingLeft() - getPaddingRight();
        // Cap the grid on wide screens so the dots stay dot-sized instead of ballooning.
        float contentWidth = Math.min(usable, dp(440f));
        contentLeft = getPaddingLeft() + (usable - contentWidth) / 2f;
        cellWidth = contentWidth / COLUMNS;
        cellHeight = cellWidth * 0.94f;

        float y = getPaddingTop();
        for (int m = 0; m < 12; m++) {
            monthTop[m] = y;
            y += monthHeaderHeight + rowsIn(m) * cellHeight + monthGap;
        }
        totalHeight = Math.round(y + getPaddingBottom());
    }

    private static int rowsIn(int month) {
        return (DAYS_IN_MONTH[month] + COLUMNS - 1) / COLUMNS;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        Rect clip = canvas.getClipBounds();

        dayTextPaint.setTextSize(Math.min(sp(12f), cellHeight * 0.30f));
        Paint.FontMetrics dayMetrics = dayTextPaint.getFontMetrics();
        float dayBaselineShift = -(dayMetrics.ascent + dayMetrics.descent) / 2f;

        for (int m = 0; m < 12; m++) {
            float top = monthTop[m];
            float bottom = top + monthHeaderHeight + rowsIn(m) * cellHeight;
            // Skip months scrolled fully out of view.
            if (bottom < clip.top || top > clip.bottom) continue;

            float titleBaseline = top + monthHeaderHeight - dp(10f);
            canvas.drawText(monthNames[m], contentLeft + dp(4f), titleBaseline, monthTitlePaint);
            String summary = monthSummaries[m];
            if (summary != null && !summary.isEmpty()) {
                canvas.drawText(summary, contentLeft + cellWidth * COLUMNS - dp(4f), titleBaseline,
                        monthSubPaint);
            }

            float gridTop = top + monthHeaderHeight;
            for (int day = 1; day <= DAYS_IN_MONTH[m]; day++) {
                int index = day - 1;
                float cx = contentLeft + (index % COLUMNS) * cellWidth + cellWidth / 2f;
                float cy = gridTop + (index / COLUMNS) * cellHeight + cellHeight / 2f;

                int level = levelFor(counts[m][index]);
                float radius = radiusFor(level);

                fillPaint.setColor(levelColors[level]);
                canvas.drawCircle(cx, cy, radius, fillPaint);

                if (m == todayMonth && day == todayDay) {
                    strokePaint.setColor(colorToday);
                    canvas.drawCircle(cx, cy, radius + dp(3f), strokePaint);
                }
                if (m == selectedMonth && day == selectedDay) {
                    strokePaint.setColor(colorSelected);
                    canvas.drawCircle(cx, cy, radius + dp(3f), strokePaint);
                }

                dayTextPaint.setColor(inkFor(level));
                canvas.drawText(String.valueOf(day), cx, cy + dayBaselineShift, dayTextPaint);
            }
        }
    }

    /**
     * Buckets a raw trip count into one of five intensity levels. Below six trips the count maps
     * straight onto a level so the scale stays literal; above that it is spread linearly over the
     * observed range, so one outlier day cannot flatten everything else into the first step.
     */
    private int levelFor(int count) {
        if (count <= 0) return 0;
        if (maxCount <= LEVELS) return Math.min(count, LEVELS);
        return 1 + (int) Math.floor((count - 1) * (LEVELS - 1.0) / (maxCount - 1.0));
    }

    /** The dot also grows with the level, so the count never rests on colour alone. */
    private float radiusFor(int level) {
        if (level == 0) return cellHeight * 0.27f;
        float min = cellHeight * 0.30f;
        float max = cellHeight * 0.42f;
        return min + (max - min) * (level - 1) / (float) (LEVELS - 1);
    }

    private int inkFor(int level) {
        if (level == 0) return colorEmptyText;
        // Low half of the ramp takes one ink, high half the other. Which is which flips
        // between light and dark mode, so both come from tokens rather than from here.
        return level <= 2 ? colorInkLow : colorInkHigh;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                return true;
            case MotionEvent.ACTION_UP:
                if (Math.abs(event.getX() - downX) <= touchSlop
                        && Math.abs(event.getY() - downY) <= touchSlop
                        && hitTest(event.getX(), event.getY())) {
                    performClick();
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private boolean hitTest(float x, float y) {
        int id = dayIdAt(x, y);
        return id != ExploreByTouchHelper.INVALID_ID && openDay(id);
    }

    private boolean openDay(int id) {
        if (listener == null) return false;
        int month = id / 100;
        int day = id % 100;
        setSelectedDay(month, day);
        listener.onDayClick(month, day, counts[month][day - 1]);
        return true;
    }

    /** The day drawn at a point as {@code month * 100 + day}, or INVALID_ID between the grids. */
    private int dayIdAt(float x, float y) {
        for (int m = 0; m < 12; m++) {
            float gridTop = monthTop[m] + monthHeaderHeight;
            float gridBottom = gridTop + rowsIn(m) * cellHeight;
            if (y < gridTop || y >= gridBottom) continue;

            int col = (int) Math.floor((x - contentLeft) / cellWidth);
            if (col < 0 || col >= COLUMNS) break;
            int row = (int) Math.floor((y - gridTop) / cellHeight);
            int day = row * COLUMNS + col + 1;
            return day <= DAYS_IN_MONTH[m] ? m * 100 + day : ExploreByTouchHelper.INVALID_ID;
        }
        return ExploreByTouchHelper.INVALID_ID;
    }

    @Override
    public boolean dispatchHoverEvent(MotionEvent event) {
        return accessHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return accessHelper.dispatchKeyEvent(event) || super.dispatchKeyEvent(event);
    }

    @Override
    protected void onFocusChanged(boolean gainFocus, int direction, @Nullable Rect previous) {
        super.onFocusChanged(gainFocus, direction, previous);
        accessHelper.onFocusChanged(gainFocus, direction, previous);
    }

    /**
     * The whole year is one drawn view, so without this a screen reader or a keyboard finds nothing
     * in it. Every day is exposed as a button of its own.
     */
    private final class DayAccessHelper extends ExploreByTouchHelper {

        DayAccessHelper() {
            super(YearCalendarView.this);
        }

        @Override
        protected int getVirtualViewAt(float x, float y) {
            return dayIdAt(x, y);
        }

        @Override
        protected void getVisibleVirtualViews(List<Integer> ids) {
            for (int m = 0; m < 12; m++) {
                for (int day = 1; day <= DAYS_IN_MONTH[m]; day++) ids.add(m * 100 + day);
            }
        }

        @Override
        protected void onPopulateNodeForVirtualView(int id, @NonNull AccessibilityNodeInfoCompat node) {
            int month = id / 100;
            int index = id % 100 - 1;
            int left = Math.round(contentLeft + (index % COLUMNS) * cellWidth);
            int top = Math.round(monthTop[month] + monthHeaderHeight + (index / COLUMNS) * cellHeight);
            node.setBoundsInParent(new Rect(left, top,
                    left + Math.round(cellWidth), top + Math.round(cellHeight)));
            node.setContentDescription(describer.describe(month, index + 1, counts[month][index]));
            node.setClassName("android.widget.Button");
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK);
        }

        @Override
        protected boolean onPerformActionForVirtualView(int id, int action, @Nullable Bundle args) {
            return action == AccessibilityNodeInfoCompat.ACTION_CLICK && openDay(id);
        }
    }
}
