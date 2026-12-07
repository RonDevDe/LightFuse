/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Pair;
import android.view.View;

import net.sourceforge.opencamera.preview.Preview;

/**
 * Shows where the camera focuses, as Open Camera does: a ring at the tapped spot, or a small
 * ring in the middle while the automatic focus works. White while focusing, green when sharp,
 * red when it failed. Touches pass through to the viewfinder.
 */
final class FocusOverlay extends View {
    private static final int WHITE = 0xFFFFFFFF, GREEN = 0xFF5BD47A, RED = 0xFFFF5A5A;
    private static final long SHOW_MS = 1200;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float radius, small;
    private Preview preview;
    private View target;
    private long lastActive;
    private int lastColour = WHITE;
    private float lastX = -1, lastY = -1;
    private boolean lastArea;
    private int lastState;
    private volatile boolean moving;

    /** Continuous focus in the middle has started or stopped. */
    void continuousMove(boolean start) {
        moving = start;
    }

    FocusOverlay(Context c) {
        super(c);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(c, 2));
        radius = Ui.dp(c, 34);
        small = Ui.dp(c, 22);
        setClickable(false);
        setFocusable(false);
    }

    void attach(Preview p) {
        preview = p;
        target = p.getView();
        postInvalidateOnAnimation();
    }

    @Override protected void onDraw(Canvas c) {
        if( preview == null || target == null || getVisibility() != VISIBLE )
            return;
        long now = System.currentTimeMillis();
        boolean waiting = preview.isFocusWaiting(), ok = preview.isFocusRecentSuccess(), failed = preview.isFocusRecentFailure();
        int state = waiting ? 1 : ok ? 2 : failed ? 3 : 0;
        if( state == 0 && moving && !preview.hasFocusArea() ) {
            state = 4; // the camera focuses in the middle on its own
            waiting = true;
        }
        if( state != 0 && (state == 1 || state == 4 || state != lastState) ) {
            int[] a = new int[2], b = new int[2];
            target.getLocationOnScreen(a);
            getLocationOnScreen(b);
            lastArea = state != 4 && preview.hasFocusArea();
            if( lastArea ) {
                Pair<Integer, Integer> p = preview.getFocusPos();
                lastX = p.first + a[0]-b[0];
                lastY = p.second + a[1]-b[1];
            }
            else {
                lastX = a[0]-b[0] + target.getWidth()/2f;
                lastY = a[1]-b[1] + target.getHeight()/2f;
            }
            lastColour = waiting ? WHITE : ok ? GREEN : RED;
            lastActive = now;
        }
        lastState = state;
        long age = now - lastActive;
        if( lastX >= 0 && age < SHOW_MS ) {
            int alpha = (int)(255*Math.min(1f, (SHOW_MS-age)/400f));
            ring.setColor((lastColour & 0x00FFFFFF) | (alpha << 24));
            float r = lastArea ? radius : small;
            c.drawCircle(lastX, lastY, r, ring);
            c.drawCircle(lastX, lastY, Ui.dp(getContext(), 2), ring);
        }
        postInvalidateDelayed(50);
    }
}
