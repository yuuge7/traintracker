package com.example.traintracker;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The rail of the route strip: a filled node where the journey starts, a line down, and a hollow
 * node where it ends. It is the strip diagram printed inside a carriage, and it carries real
 * information - the corridor is linear, and the journey has a direction the swap control reverses.
 *
 * <p>It sits <em>behind</em> the station rows rather than in a column beside them, drawing inside
 * their left padding, so every field in the form keeps a single left edge. Only the graphic lives
 * here; the station names stay in ordinary text views, so they keep font scaling and accessibility.
 * The activity reports where those rows ended up via {@link #setNodes(float, float)}, which keeps
 * the nodes on the text at any text size.</p>
 */
public class RouteRailView extends View {

    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float originY = -1f;
    private float destinationY = -1f;

    private float nodeRadius;
    private float railX;

    public RouteRailView(Context context) {
        super(context);
        init();
    }

    public RouteRailView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RouteRailView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        nodeRadius = dp(5f);
        // Sits inside the station rows' left padding, on the same axis as the distance label.
        railX = dp(18f);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(dp(2f));
        linePaint.setColor(getResources().getColor(R.color.rule_strong, getContext().getTheme()));

        nodePaint.setColor(getResources().getColor(R.color.ink, getContext().getTheme()));
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    /** Vertical centres of the origin and destination rows, in this view's own coordinates. */
    public void setNodes(float originY, float destinationY) {
        if (this.originY == originY && this.destinationY == destinationY) return;
        this.originY = originY;
        this.destinationY = destinationY;
        invalidate();
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        if (originY < 0 || destinationY <= originY) return;

        canvas.drawLine(railX, originY, railX, destinationY, linePaint);

        // Filled where the journey leaves, open where it arrives.
        nodePaint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(railX, originY, nodeRadius, nodePaint);

        nodePaint.setStyle(Paint.Style.STROKE);
        nodePaint.setStrokeWidth(dp(2f));
        canvas.drawCircle(railX, destinationY, nodeRadius, nodePaint);
    }
}
