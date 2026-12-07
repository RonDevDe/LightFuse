/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.widget.ImageView;

/**
 * Picture that zooms with two fingers and pans with one; a double tap switches between the
 * whole picture and 3 times. While zoomed it keeps the touches, so the gallery does not swipe.
 * The visible part can be read and set as centre and zoom independent of the picture size, so
 * two pictures of different size can show the same spot ("same position").
 */
final class ZoomImageView extends ImageView {
    interface Listener { void changed(ZoomImageView v); }
    interface Tap { void tapped(); }

    private static final float MAX = 12f;
    private final Matrix matrix = new Matrix();
    private float fit = 1f, zoom = 1f; // zoom relative to the fitted size
    private float cx = 0.5f, cy = 0.5f; // visible centre as share of the picture
    private Listener listener;
    private Tap tap;
    private boolean quiet;
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    ZoomImageView(Context c) {
        super(c);
        setScaleType(ScaleType.MATRIX);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                zoomAround(zoom*d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if( zoom <= 1.01f )
                    return false;
                Drawable d = getDrawable();
                if( d == null )
                    return false;
                cx += dx/(d.getIntrinsicWidth()*fit*zoom);
                cy += dy/(d.getIntrinsicHeight()*fit*zoom);
                apply(true);
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                zoomAround(zoom > 1.5f ? 1f : 3f, e.getX(), e.getY());
                return true;
            }
            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                if( tap != null )
                    tap.tapped();
                return true;
            }
        });
    }

    void setListener(Listener l) { listener = l; }
    void setTap(Tap t) { tap = t; }
    boolean isZoomed() { return zoom > 1.01f; }
    float zoom() { return zoom; }
    float centreX() { return cx; }
    float centreY() { return cy; }

    /** Shows the spot at cx, cy (share of the picture) at the given zoom, without telling the listener. */
    void setViewport(float centreX, float centreY, float z) {
        cx = centreX;
        cy = centreY;
        zoom = Math.max(1f, Math.min(MAX, z));
        quiet = true;
        apply(false);
        quiet = false;
    }

    void reset() {
        setViewport(0.5f, 0.5f, 1f);
    }

    @Override public void setImageDrawable(Drawable d) {
        super.setImageDrawable(d);
        apply(false);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        apply(false);
    }

    private void zoomAround(float z, float fx, float fy) {
        Drawable d = getDrawable();
        if( d == null )
            return;
        z = Math.max(1f, Math.min(MAX, z));
        float iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        // the picture point under the fingers stays under the fingers
        float px = cx + (fx-getWidth()/2f)/(iw*fit*zoom), py = cy + (fy-getHeight()/2f)/(ih*fit*zoom);
        zoom = z;
        cx = px - (fx-getWidth()/2f)/(iw*fit*zoom);
        cy = py - (fy-getHeight()/2f)/(ih*fit*zoom);
        apply(true);
    }

    private void apply(boolean user) {
        Drawable d = getDrawable();
        if( d == null || getWidth() == 0 || getHeight() == 0 )
            return;
        float iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if( iw <= 0 || ih <= 0 )
            return;
        fit = Math.min(getWidth()/iw, getHeight()/ih);
        float s = fit*zoom;
        // keep the picture inside: the centre may only go as far as the edge allows
        float hx = getWidth()/(2f*iw*s), hy = getHeight()/(2f*ih*s);
        cx = hx >= 0.5f ? 0.5f : Math.max(hx, Math.min(1f-hx, cx));
        cy = hy >= 0.5f ? 0.5f : Math.max(hy, Math.min(1f-hy, cy));
        matrix.reset();
        matrix.postScale(s, s);
        matrix.postTranslate(getWidth()/2f - cx*iw*s, getHeight()/2f - cy*ih*s);
        setImageMatrix(matrix);
        if( user && !quiet && listener != null )
            listener.changed(this);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        gestures.onTouchEvent(e);
        if( isZoomed() || e.getPointerCount() > 1 )
            getParent().requestDisallowInterceptTouchEvent(true);
        return true;
    }
}
