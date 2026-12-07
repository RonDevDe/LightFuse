/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Control points of the night mode over the viewfinder. Each point shows where it was at the
 * reference (white ring) and where it is now (coloured ring). The movement is drawn three times
 * larger as an edge shadow, so even a slight slip is visible.
 */
final class NightOverlay extends View {
    static final float ENLARGE = 3f;
    private float[] ref = new float[0], now = new float[0];
    private String status = "";
    private int colour = Ui.ACCENT;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), back = new Paint();

    NightOverlay(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(c, 2));
        shadow.setStyle(Paint.Style.STROKE);
        shadow.setStrokeWidth(Ui.dp(c, 2));
        shadow.setColor(0xCCFFFFFF);
        text.setColor(0xFFFFFFFF);
        text.setTextSize(Ui.dp(c, 14));
        text.setTextAlign(Paint.Align.CENTER);
        back.setColor(0x99000000);
        setWillNotDraw(false);
    }

    /** Points as x, y pairs in view pixels. */
    void show(float[] reference, float[] current, String s, int c) {
        ref = reference;
        now = current;
        status = s;
        colour = c;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        float r = Ui.dp(getContext(), 16);
        ring.setColor(colour);
        for(int i=0;i+1<ref.length && i+1<now.length;i+=2) {
            float dx = (now[i]-ref[i])*ENLARGE, dy = (now[i+1]-ref[i+1])*ENLARGE;
            canvas.drawCircle(ref[i], ref[i+1], r, shadow);
            canvas.drawCircle(ref[i]+dx, ref[i+1]+dy, r, ring);
            canvas.drawLine(ref[i], ref[i+1], ref[i]+dx, ref[i+1]+dy, ring);
        }
        if( !status.isEmpty() ) {
            float y = getHeight()*0.22f, w = text.measureText(status)/2+Ui.dp(getContext(), 12);
            canvas.drawRoundRect(getWidth()/2f-w, y-Ui.dp(getContext(), 20), getWidth()/2f+w, y+Ui.dp(getContext(), 10), Ui.dp(getContext(), 14), Ui.dp(getContext(), 14), back);
            canvas.drawText(status, getWidth()/2f, y, text);
        }
    }
}
