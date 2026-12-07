/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Light decisions from the plain viewfinder picture in the dark.
 *
 * The viewfinder is brightened by the graphics chip with one gain on the whole picture (0.5.4).
 * In 0.5.3 several viewfinder pictures were averaged on the main thread: it lagged, smeared when
 * the phone moved and made the app stutter.
 *
 * The camera's own metering in the dark often follows a street lamp: the scene stays at a
 * median brightness around 15 of 255, and the night frames got too little light (seen
 * 2026-11-08: frames with 1/32 s at ISO 178). The scene factor brings the metered light up to
 * a median of about 45 before the series, at most 2 stops, as Night Sight meters the scene
 * rather than the lights.
 */
public final class NightView {
    public static final int SHOW_BELOW = 35, HIDE_ABOVE = 55; // median brightness of the plain viewfinder
    static final int TARGET_VIEW = 90, TARGET_SCENE = 45;
    static final float MAX_VIEW_GAIN = 4f, MAX_SCENE = 4f;

    private NightView() { }

    public static int median(int[] luma) {
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        long want = luma.length/2, sum = 0;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum > want )
                return i;
        }
        return 255;
    }

    /** Gain for the viewfinder (multiplies the displayed values), 1 to 4. */
    public static float viewGain(int median) {
        return Math.max(1f, Math.min(MAX_VIEW_GAIN, TARGET_VIEW/(float)Math.max(1, median)));
    }

    /** Factor on the metered light of a night series, 1 to 4, from the median of the viewfinder. */
    public static float sceneFactor(int median) {
        if( median >= TARGET_SCENE )
            return 1f;
        double want = ZoneMeter.toLinear(TARGET_SCENE/255.0), now = ZoneMeter.toLinear(Math.max(2, median)/255.0);
        return (float)Math.max(1.0, Math.min(MAX_SCENE, want/now));
    }
}
