/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** Turns the brightness of three metering zones into one exposure offset per frame. */
public final class ZoneMeter {
    private ZoneMeter() { }

    public static final double DEFAULT_STOPS = 2.0, MAX_STOPS = 4.0, MIN_SPREAD = 1.0;
    private static final double TARGET_HIGHLIGHTS = 0.40, TARGET_MIDTONES = 0.18, TARGET_SHADOWS = 0.14;
    private static final double FLOOR = 0.002, CLIPPED = 0.90;

    /** sRGB value 0..1 to linear light. */
    public static double toLinear(double v) {
        return v <= 0.04045 ? v/12.92 : Math.pow((v+0.055)/1.055, 2.4);
    }

    private static double stops(double target, double value) {
        return Math.log(target/Math.max(value, FLOOR))/Math.log(2.0);
    }

    /**
     * @param highlights mean linear brightness of the highlight zone in the viewfinder, 0..1
     * @param midtones   the same for the midtone zone
     * @param shadows    the same for the shadow zone
     * @return stops relative to the viewfinder exposure: dark, normal, bright frame
     */
    public static double[] exposures(double highlights, double midtones, double shadows) {
        double h = stops(TARGET_HIGHLIGHTS, highlights);
        double m = stops(TARGET_MIDTONES, midtones);
        double s = stops(TARGET_SHADOWS, shadows);
        if( highlights >= CLIPPED )
            h -= 1.0; // a clipped zone is brighter than it can show
        m = clamp(m, -MAX_STOPS+MIN_SPREAD, MAX_STOPS-MIN_SPREAD);
        h = clamp(Math.min(h, m-MIN_SPREAD), -MAX_STOPS, 0.0);
        s = clamp(Math.max(s, m+MIN_SPREAD), 0.0, MAX_STOPS);
        if( h > m-MIN_SPREAD )
            m = h+MIN_SPREAD;
        if( s < m+MIN_SPREAD )
            s = m+MIN_SPREAD;
        return new double[]{h, m, s};
    }

    /** Longest offset of a long series: three frames stay within MAX_STOPS. */
    public static final double SERIES_STOPS = 6.0, SERIES_STEP = 2.0;

    /**
     * Stretches the three zone exposures to a longer series. The outer frames go further out,
     * so a longer series gains range, the zones stay in place.
     */
    public static double[] series(double[] three, int count) {
        int half = count/2;
        double[] r = new double[count];
        double low = Math.max(-SERIES_STOPS, three[0]-SERIES_STEP*(half-1));
        double high = Math.min(SERIES_STOPS, three[2]+SERIES_STEP*(half-1));
        r[half] = three[1];
        for(int i=1;i<=half;i++) {
            r[half-i] = three[1]+(low-three[1])*i/half;
            r[half+i] = three[1]+(high-three[1])*i/half;
        }
        return r;
    }

    /** Series length for the setting Auto: five frames only when the zones reach the limit of three. */
    public static int autoCount(double[] three) {
        return three[0] <= -MAX_STOPS+0.01 || three[2] >= MAX_STOPS-0.01 ? 5 : 3;
    }

    public static double[] fallback() {
        return new double[]{-DEFAULT_STOPS, 0.0, DEFAULT_STOPS};
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
