/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * Control points of the night mode over the viewfinder. Each point shows where it was at the
 * reference (white ring), where it is now (coloured circle) and an arrow between them, coloured by its own movement: green calm, yellow
 * slight, red too much, grey lost. The movement is drawn larger, so even a slight slip shows.
 * While shooting a circle in the middle carries a dot that moves with the phone (it must stay
 * inside), and a time bar at the bottom shows the phase and the frames taken.
 */
final class NightOverlay extends View {
    static final float ENLARGE = 2f;
    private static final int[] LEVEL = {0xFF4CD48A, 0xFFE5C33A, 0xFFE5484D, 0xFF8A8F98};
    private float[] ref = new float[0], now = new float[0];
    private int[] levels = new int[0];
    private String status = "", bar;
    private int colour = Ui.ACCENT, dotLevel;
    private boolean active;
    private float dotX, dotY, progress = -1f;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), shadow = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG),
            back = new Paint(), fill = new Paint(Paint.ANTI_ALIAS_FLAG), track = new Paint(Paint.ANTI_ALIAS_FLAG);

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
        track.setColor(0x66FFFFFF);
        setWillNotDraw(false);
    }

    /**
     * @param reference points as x, y pairs in view pixels, current where they are now
     * @param pointLevels 0 green, 1 yellow, 2 red, 3 lost, one per point
     * @param shooting phase 1 or 2 runs: centre circle and time bar are shown
     * @param offsetX movement in units of the green tolerance, for the dot in the circle
     * @param barProgress 0..1, or below 0 for no bar
     */
    void show(float[] reference, float[] current, int[] pointLevels, String s, int c, boolean shooting,
              float offsetX, float offsetY, int level, float barProgress, String barText) {
        ref = reference;
        now = current;
        levels = pointLevels;
        status = s;
        colour = c;
        active = shooting;
        dotX = offsetX;
        dotY = offsetY;
        dotLevel = level;
        progress = barProgress;
        bar = barText;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        Context c = getContext();
        float r = Ui.dp(c, 16);
        for(int i=0;i+1<ref.length && i+1<now.length;i+=2) {
            int lv = i/2 < levels.length ? levels[i/2] : 0;
            ring.setColor(LEVEL[Math.max(0, Math.min(3, lv))]);
            // white ring on the stored spot, the coloured circle where that spot is now (as up to
            // 0.5.2) and an arrow between them, so a turn shows as arrows of different length (0.5.4)
            float dx = (now[i]-ref[i])*ENLARGE, dy = (now[i+1]-ref[i+1])*ENLARGE;
            float ex = ref[i]+dx, ey = ref[i+1]+dy;
            canvas.drawCircle(ref[i], ref[i+1], r, shadow);
            canvas.drawCircle(ex, ey, r, ring);
            canvas.drawCircle(ex, ey, Ui.dp(c, 2.5f), ring);
            float len = (float)Math.hypot(dx, dy);
            if( len > Ui.dp(c, 4) ) {
                float ux = dx/len, uy = dy/len, head = Ui.dp(c, 7);
                canvas.drawLine(ref[i], ref[i+1], ex, ey, ring);
                canvas.drawLine(ex, ey, ex - head*(ux*0.87f - uy*0.5f), ey - head*(uy*0.87f + ux*0.5f), ring);
                canvas.drawLine(ex, ey, ex - head*(ux*0.87f + uy*0.5f), ey - head*(uy*0.87f - ux*0.5f), ring);
            }
        }
        float cx = getWidth()/2f, cy = getHeight()*0.45f;
        if( active ) {
            float big = Ui.dp(c, 44);
            shadow.setStrokeWidth(Ui.dp(c, 3));
            canvas.drawCircle(cx, cy, big, shadow);
            shadow.setStrokeWidth(Ui.dp(c, 2));
            // the dot comes in units of the green tolerance: on the ring means just still green
            float mx = dotX*big, my = dotY*big, len = (float)Math.hypot(mx, my), room = big*1.6f;
            if( len > room ) { // stays visible when it has left the circle
                mx *= room/len;
                my *= room/len;
            }
            fill.setColor(LEVEL[Math.max(0, Math.min(2, dotLevel))]);
            canvas.drawCircle(cx+mx, cy+my, Ui.dp(c, 9), fill);
        }
        if( !status.isEmpty() ) {
            float y = getHeight()*0.22f, w = text.measureText(status)/2+Ui.dp(c, 12);
            canvas.drawRoundRect(getWidth()/2f-w, y-Ui.dp(c, 20), getWidth()/2f+w, y+Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 14), back);
            text.setColor(active ? colour : 0xFFFFFFFF);
            canvas.drawText(status, getWidth()/2f, y, text);
            text.setColor(0xFFFFFFFF);
        }
        if( progress >= 0f ) {
            float left = Ui.dp(c, 32), right = getWidth()-Ui.dp(c, 32), y = getHeight()*0.66f, hgt = Ui.dp(c, 6);
            if( bar != null ) {
                float w = text.measureText(bar)/2+Ui.dp(c, 10);
                canvas.drawRoundRect(cx-w, y-Ui.dp(c, 34), cx+w, y-Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 12), back);
                canvas.drawText(bar, cx, y-Ui.dp(c, 16), text);
            }
            canvas.drawRoundRect(left, y, right, y+hgt, hgt/2, hgt/2, track);
            fill.setColor(colour);
            canvas.drawRoundRect(left, y, left+(right-left)*Math.min(1f, progress), y+hgt, hgt/2, hgt/2, fill);
        }
    }
}
