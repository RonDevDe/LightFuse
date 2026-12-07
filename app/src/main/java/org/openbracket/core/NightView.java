/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Brighter viewfinder in the dark: the last viewfinder pictures are averaged (less grain, as a
 * longer exposure would do) and lifted so the middle brightness reaches about 100, with a soft
 * shoulder so lights do not turn into flat white areas at once. Only for looking; the photo
 * itself is not touched.
 */
public final class NightView {
    public static final int SHOW_BELOW = 35, HIDE_ABOVE = 55; // median brightness of the plain viewfinder
    private float[] acc;
    private int w, h, frames;
    private float gain = 1f;

    public void reset() {
        acc = null;
        frames = 0;
        gain = 1f;
    }

    public float gain() { return gain; }

    /** Adds a viewfinder picture (ARGB) and returns the brightened average, ARGB of the same size. */
    public int[] update(int[] argb, int width, int height) {
        int n = width*height;
        if( acc == null || w != width || h != height ) {
            acc = new float[n*3];
            w = width;
            h = height;
            frames = 0;
        }
        // running mean of the first four pictures, then the newest counts a third: about four pictures
        float a = Math.max(1f/3f, 1f/(frames+1));
        int[] hist = new int[256];
        for(int i=0;i<n;i++) {
            int c = argb[i];
            int j = i*3;
            acc[j] += a*(((c>>16)&255) - acc[j]);
            acc[j+1] += a*(((c>>8)&255) - acc[j+1]);
            acc[j+2] += a*((c&255) - acc[j+2]);
            int l = (int)(0.2126f*acc[j] + 0.7152f*acc[j+1] + 0.0722f*acc[j+2]);
            hist[Math.max(0, Math.min(255, l))]++;
        }
        frames++;
        int median = percentile(hist, n, 0.5);
        float want = Math.max(1f, Math.min(12f, 100f/Math.max(1, median)));
        gain = frames == 1 ? want : gain + 0.25f*(want-gain);
        float[] curve = new float[256];
        for(int v=0;v<256;v++) {
            float x = v*gain/255f;
            curve[v] = Math.min(1f, 1.25f*x/(1f+0.25f*x))*255f; // 1 stays 1, above that it bends
        }
        int[] out = new int[n];
        for(int i=0;i<n;i++) {
            int j = i*3;
            out[i] = 0xFF000000 | ((int)lookup(curve, acc[j])<<16) | ((int)lookup(curve, acc[j+1])<<8) | (int)lookup(curve, acc[j+2]);
        }
        return out;
    }

    private static float lookup(float[] curve, float v) {
        int i = (int)v;
        if( i >= 255 )
            return curve[255];
        if( i < 0 )
            return curve[0];
        float t = v-i;
        return curve[i] + t*(curve[i+1]-curve[i]);
    }

    public static int median(int[] luma) {
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        return percentile(hist, luma.length, 0.5);
    }

    private static int percentile(int[] hist, int n, double p) {
        long want = (long)(n*p), sum = 0;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum > want )
                return i;
        }
        return 255;
    }
}
