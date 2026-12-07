/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.List;

/**
 * The camera's tone curve, learned from one bracketed series with known exposures, after
 * Robertson, Borman and Stevenson (1999), as Luminance HDR does. A phone JPEG does not follow
 * the sRGB curve exactly; read with sRGB the steps of a series come out wrong (on the Pixel
 * 10 Pro -2/+2/+3.5 EV instead of -3/+1.5/+3 EV) and the merge is uneven.
 *
 * The result maps an 8-bit value to a relative linear value, scaled so that 128 means the
 * same as in sRGB. It is used only if it rises steadily and the series spans at least 1.5 EV.
 */
public final class ResponseCurve {
    private ResponseCurve() { }

    private static final int STEP = 3, MIN_SAMPLES = 12;

    /**
     * @param small ARGB copies, all w by h
     * @param shiftX coarse shift of each frame in pixels of the copies, frame (x+dx) shows reference x
     * @param exposure time times ISO of each frame
     * @return 256 values, or null when the curve cannot be learned reliably
     */
    public static float[] learn(List<int[]> small, int w, int h, int[] shiftX, int[] shiftY, double[] exposure) {
        int n = small.size();
        if( n < 2 || exposure == null || exposure.length < n )
            return null;
        double lo = Double.MAX_VALUE, hi = 0;
        for(int i=0;i<n;i++) {
            if( !(exposure[i] > 0) )
                return null;
            lo = Math.min(lo, exposure[i]);
            hi = Math.max(hi, exposure[i]);
        }
        if( hi/lo < Math.pow(2, 1.5) )
            return null; // equal exposures teach nothing about the curve
        int margin = 2;
        for(int i=0;i<n;i++)
            margin = Math.max(margin, Math.max(Math.abs(shiftX[i]), Math.abs(shiftY[i]))+2);
        int cols = Math.max(0, (w-2*margin)/STEP), rows = Math.max(0, (h-2*margin)/STEP);
        int points = cols*rows*3;
        if( points < 500 )
            return null;
        // values of each sample point (pixel and channel) in each frame
        byte[][] v = new byte[n][points];
        for(int i=0;i<n;i++) {
            int[] f = small.get(i);
            int k = 0;
            for(int r=0;r<rows;r++)
                for(int c=0;c<cols;c++) {
                    int x = margin + c*STEP + shiftX[i], y = margin + r*STEP + shiftY[i];
                    int px = f[y*w+x];
                    v[i][k++] = (byte)((px>>16)&255);
                    v[i][k++] = (byte)((px>>8)&255);
                    v[i][k++] = (byte)(px&255);
                }
        }
        float[] g = new float[256], weight = new float[256];
        for(int i=0;i<256;i++) {
            g[i] = (float)ZoneMeter.toLinear(i/255.0);
            float t = i < 128 ? i/128f : (255-i)/127f;
            weight[i] = i < 3 || i > 251 ? 0f : Math.max(0.02f, t);
        }
        double[] x = new double[points];
        for(int round=0;round<8;round++) {
            for(int p=0;p<points;p++) {
                double s = 0, ws = 0;
                for(int i=0;i<n;i++) {
                    int m = v[i][p]&255;
                    double wt = weight[m];
                    s += wt*g[m]/exposure[i];
                    ws += wt;
                }
                x[p] = ws > 0 ? s/ws : -1;
            }
            double[] sum = new double[256];
            int[] count = new int[256];
            for(int i=0;i<n;i++)
                for(int p=0;p<points;p++) {
                    if( x[p] < 0 )
                        continue;
                    int m = v[i][p]&255;
                    sum[m] += x[p]*exposure[i];
                    count[m]++;
                }
            float[] next = g.clone();
            for(int m=1;m<256;m++)
                if( count[m] >= MIN_SAMPLES )
                    next[m] = (float)(sum[m]/count[m]);
            next[0] = 0f;
            // smooth, rising, and 128 as in sRGB
            float[] sm = next.clone();
            for(int m=1;m<255;m++)
                sm[m] = (next[m-1] + 2f*next[m] + next[m+1])/4f;
            for(int m=1;m<256;m++)
                sm[m] = Math.max(sm[m], sm[m-1] + 1e-6f);
            float scale = (float)ZoneMeter.toLinear(128/255.0)/Math.max(1e-9f, sm[128]);
            for(int m=0;m<256;m++)
                g[m] = sm[m]*scale;
        }
        // plausibility: within a factor of 4 of sRGB across the useful range
        for(int m=16;m<=240;m++) {
            double s = ZoneMeter.toLinear(m/255.0), r = g[m]/s;
            if( !(r > 0.25 && r < 4.0) )
                return null;
        }
        return g;
    }
}
