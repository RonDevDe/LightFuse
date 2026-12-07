/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import net.sourceforge.opencamera.R;

import java.util.Locale;

/** The three metering zones over the viewfinder. Touches beside a zone reach the viewfinder. */
final class ZoneOverlay extends View {
    interface Listener {
        void onZoneMoved();
        void onZoneTapped(float viewX, float viewY);
    }

    static final int HIGHLIGHTS = 0, MIDTONES = 1, SHADOWS = 2;
    private static final int[] COLOURS = {0xFF8DBBFF, 0xFFF2F3F4, 0xFFFFB067};
    private final float[] x = new float[3], y = new float[3]; // shares of the frame
    private final double[] ev = new double[3];
    private final String[] names;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF frame = new RectF(), box = new RectF();
    private final float half, touch;
    private final Listener listener;
    private int active = -1;
    private float downX, downY;
    private boolean moved;
    private boolean showValues;
    private float[][] proposal;
    private final Paint dashed = new Paint(Paint.ANTI_ALIAS_FLAG);

    ZoneOverlay(Context c, Listener l) {
        super(c);
        listener = l;
        half = Ui.dp(c, 30);
        touch = Ui.dp(c, 40);
        names = new String[]{c.getString(R.string.ob_zone_highlights), c.getString(R.string.ob_zone_midtones), c.getString(R.string.ob_zone_shadows)};
        float[][] start = {{0.70f, 0.32f}, {0.46f, 0.52f}, {0.22f, 0.74f}};
        for(int i=0;i<3;i++) {
            x[i] = ObPrefs.zone(c, i, 0, start[i][0]);
            y[i] = ObPrefs.zone(c, i, 1, start[i][1]);
        }
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Ui.dp(c, 2));
        label.setTextSize(Ui.dp(c, 12));
        label.setColor(Color.WHITE);
        fill.setColor(0x99000000);
        dashed.setStyle(Paint.Style.STROKE);
        dashed.setStrokeWidth(Ui.dp(c, 3));
        dashed.setPathEffect(new android.graphics.DashPathEffect(new float[]{Ui.dp(c, 8), Ui.dp(c, 6)}, 0));
        setContentDescription(c.getString(R.string.ob_zones));
    }

    void setFrame(float left, float top, float right, float bottom) {
        frame.set(left, top, right, bottom);
        invalidate();
    }

    void setEv(double[] values) {
        System.arraycopy(values, 0, ev, 0, 3);
        showValues = true;
        invalidate();
    }

    /** Shows suggested positions beside the current zones. */
    void setProposal(float[][] zones) {
        proposal = zones;
        invalidate();
    }

    /** Moves the zones to the proposal; they stay movable by hand. */
    void acceptProposal() {
        if( proposal == null )
            return;
        for(int i=0;i<3;i++) {
            x[i] = clamp(proposal[i][0]);
            y[i] = clamp(proposal[i][1]);
            ObPrefs.setZone(getContext(), i, x[i], y[i]);
        }
        proposal = null;
        invalidate();
    }

    float screenX(int i) { return px(i); }
    float screenY(int i) { return py(i); }
    float zoneX(int i) { return x[i]; }
    float zoneY(int i) { return y[i]; }

    private float px(int i) { return frame.left+x[i]*frame.width(); }
    private float py(int i) { return frame.top+y[i]*frame.height(); }

    @Override protected void onDraw(Canvas canvas) {
        if( proposal != null ) {
            for(int i=0;i<3;i++) {
                float cx = frame.left+proposal[i][0]*frame.width(), cy = frame.top+proposal[i][1]*frame.height();
                box.set(cx-half, cy-half, cx+half, cy+half);
                dashed.setColor(COLOURS[i]);
                canvas.drawRoundRect(box, half/4, half/4, dashed);
            }
        }
        for(int i=0;i<3;i++) {
            float cx = px(i), cy = py(i);
            box.set(cx-half, cy-half, cx+half, cy+half);
            line.setColor(COLOURS[i]);
            canvas.drawRoundRect(box, half/4, half/4, line);
            String t = names[i];
            if( showValues )
                t = String.format(Locale.GERMANY, "%s %+.1f", t, ev[i]);
            float w = label.measureText(t), m = Ui.dp(getContext(), 4);
            canvas.drawRoundRect(cx-half, cy-half-label.getTextSize()-2*m, cx-half+w+2*m, cy-half-m/2, m, m, fill);
            canvas.drawText(t, cx-half+m, cy-half-m*1.5f, label);
        }
    }

    private int hit(float ex, float ey) {
        for(int i=0;i<3;i++) {
            if( Math.abs(ex-px(i)) < touch && Math.abs(ey-py(i)) < touch )
                return i;
        }
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch( e.getActionMasked() ) {
            case MotionEvent.ACTION_DOWN:
                active = hit(e.getX(), e.getY());
                if( active < 0 )
                    return false;
                downX = e.getX();
                downY = e.getY();
                moved = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if( active < 0 )
                    return false;
                if( !moved && Math.hypot(e.getX()-downX, e.getY()-downY) < Ui.dp(getContext(), 8) )
                    return true;
                moved = true;
                x[active] = clamp((e.getX()-frame.left)/frame.width());
                y[active] = clamp((e.getY()-frame.top)/frame.height());
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                if( active >= 0 ) {
                    ObPrefs.setZone(getContext(), active, x[active], y[active]);
                    listener.onZoneMoved();
                    if( !moved )
                        performClick();
                    listener.onZoneTapped(px(active), py(active));
                }
                active = -1;
                return true;
            case MotionEvent.ACTION_CANCEL:
                active = -1;
                return true;
            default:
                return active >= 0;
        }
    }

    private static float clamp(float v) {
        return Math.max(0.06f, Math.min(0.94f, v));
    }
}
