/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Control points for the night mode. In the viewfinder the brightest small areas with clear edges
 * are taken, usually lights, otherwise strong edges. Their movement between preview frames shows
 * whether the phone is steady. Without such points the picture is too dark for this check.
 */
public final class NightTracker {
    private NightTracker() { }

    public static final int MAX_POINTS = 5;
    private static final int HALF = 4, MIN_CONTRAST = 18;

    /** Points as x, y pairs in pixels of the given luma image. Empty when it is too dark. */
    public static int[] pick(int[] luma, int w, int h) {
        float[] f = new float[w*h];
        for(int i=0;i<f.length;i++)
            f[i] = luma[i];
        float[] around = SuperHdr.box(f, w, h, Math.max(4, w/24));
        int margin = HALF+12;
        List<int[]> cand = new ArrayList<>();
        for(int y=margin;y<h-margin;y++) {
            for(int x=margin;x<w-margin;x++) {
                int v = luma[y*w+x];
                float contrast = v-around[y*w+x];
                if( contrast < MIN_CONTRAST )
                    continue;
                boolean max = luma[y*w+x-1] < v && luma[(y-1)*w+x] < v; // first pixel of a plateau
                for(int j=-2;j<=2 && max;j++)
                    for(int i=-2;i<=2 && max;i++)
                        max = luma[(y+j)*w+x+i] <= v;
                if( max )
                    cand.add(new int[]{x, y, (int)contrast});
            }
        }
        cand.sort((a, b) -> b[2]-a[2]);
        int spacing = Math.max(8, w/8);
        List<int[]> chosen = new ArrayList<>();
        for(int[] c : cand) {
            boolean free = true;
            for(int[] o : chosen)
                free &= Math.abs(o[0]-c[0]) >= spacing || Math.abs(o[1]-c[1]) >= spacing;
            if( free )
                chosen.add(c);
            if( chosen.size() == MAX_POINTS )
                break;
        }
        int[] r = new int[chosen.size()*2];
        for(int i=0;i<chosen.size();i++) {
            r[i*2] = chosen.get(i)[0];
            r[i*2+1] = chosen.get(i)[1];
        }
        return r;
    }

    /** Offset of every point from the reference to the current frame, x, y pairs. */
    public static int[] track(int[] ref, int[] cur, int w, int h, int[] points, int range) {
        int[] r = new int[points.length];
        for(int p=0;p<points.length;p+=2) {
            int px = points[p], py = points[p+1];
            long best = Long.MAX_VALUE;
            int bx = 0, by = 0;
            for(int dy=-range;dy<=range;dy++) {
                for(int dx=-range;dx<=range;dx++) {
                    long cost = 0;
                    for(int j=-HALF;j<=HALF;j++) {
                        int ry = py+j, cy = ry+dy;
                        if( ry < 0 || ry >= h || cy < 0 || cy >= h )
                            continue;
                        for(int i=-HALF;i<=HALF;i++) {
                            int rx = px+i, cx = rx+dx;
                            if( rx < 0 || rx >= w || cx < 0 || cx >= w )
                                continue;
                            cost += Math.abs(ref[ry*w+rx]-cur[cy*w+cx]);
                        }
                    }
                    if( cost < best || (cost == best && Math.abs(dx)+Math.abs(dy) < Math.abs(bx)+Math.abs(by)) ) {
                        best = cost;
                        bx = dx;
                        by = dy;
                    }
                }
            }
            r[p] = bx;
            r[p+1] = by;
        }
        return r;
    }

    /** Median length of the offsets in pixels, 0 without points. */
    public static double movement(int[] offsets) {
        if( offsets.length == 0 )
            return 0;
        double[] m = new double[offsets.length/2];
        for(int i=0;i<m.length;i++)
            m[i] = Math.hypot(offsets[i*2], offsets[i*2+1]);
        Arrays.sort(m);
        return m[m.length/2];
    }

    /** Exposure values of a night series: the dark frames first, the rest at the metered exposure. */
    public static double[] evs(int frames, int darkFrames) {
        double[] e = new double[frames];
        for(int i=0;i<darkFrames && i<frames-1;i++)
            e[i] = -2.0*(darkFrames-i);
        return e;
    }
}
