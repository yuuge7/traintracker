package com.example.traintracker;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ScrollView;

/**
 * A {@link ScrollView} that never grows past a fraction of the screen. A plain ScrollView inside a
 * dialog either takes the whole window or pushes the buttons below it off screen, depending on how
 * much content it holds; capping the measured height keeps the surrounding layout intact and lets
 * long lists scroll instead.
 */
public class MaxHeightScrollView extends ScrollView {

    private static final float DEFAULT_SCREEN_FRACTION = 0.55f;

    private int maxHeightPx = 0;

    public MaxHeightScrollView(Context context) {
        super(context);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public MaxHeightScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    public void setMaxHeightPx(int maxHeightPx) {
        this.maxHeightPx = maxHeightPx;
        requestLayout();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int cap = maxHeightPx > 0
                ? maxHeightPx
                : Math.round(getResources().getDisplayMetrics().heightPixels * DEFAULT_SCREEN_FRACTION);
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
    }
}
