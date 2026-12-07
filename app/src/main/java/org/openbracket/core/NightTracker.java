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
    /** Patch of 13 by 13 for the normalized tracking: larger patches follow noise less. */
    private static final int TRACK_HALF = 6;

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

    /**
     * Exposure steps of a night series: stages steps evenly from dark to bright around the metered
     * exposure, each taken perStage times, the darkest first. 5 stages give -2, -1, 0, +1, +2 EV.
     */
    public static double[] stageEvs(int stages, int perStage) {
        stages = Math.max(1, stages);
        perStage = Math.max(1, perStage);
        double[] e = new double[stages*perStage];
        double step = stages >= 5 ? 1.0 : 2.0;
        for(int s=0;s<stages;s++)
            for(int k=0;k<perStage;k++)
                e[s*perStage+k] = (s - (stages-1)/2.0)*step;
        return e;
    }

    /** Old night series: the dark frames first, the rest at the metered exposure. */
    public static double[] evs(int frames, int darkFrames) {
        double[] e = new double[frames];
        for(int i=0;i<darkFrames && i<frames-1;i++)
            e[i] = -2.0*(darkFrames-i);
        return e;
    }

    /**
     * Stretches a dark preview so its brightest parts reach about 200: in the dark the faint
     * contours then count as much as in daylight. At most 8 times.
     */
    public static float stretchGain(int[] luma) {
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        int want = (int)(luma.length*0.99), sum = 0, p99 = 255;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum >= want ) {
                p99 = i;
                break;
            }
        }
        return Math.max(1f, Math.min(8f, 200f/Math.max(1, p99)));
    }

    /** Applies one gain, so reference and current picture are stretched alike. */
    public static int[] stretch(int[] luma, float gain) {
        if( gain <= 1.05f )
            return luma;
        int[] r = new int[luma.length];
        for(int i=0;i<r.length;i++)
            r[i] = Math.min(255, Math.round(luma[i]*gain));
        return r;
    }

    /**
     * Movement of the whole picture from the points: the median shift of the points found. All
     * points of a still scene move together when the phone moves; a point whose shift differs
     * from the median by more than 1.5 pixels follows noise or a moving object and is marked
     * in outlier. Returns {dx, dy, number of points used}.
     */
    public static float[] commonShift(int[] offsets, float[] cost, boolean[] outlier) {
        int n = cost.length;
        List<Integer> ok = new ArrayList<>();
        for(int i=0;i<n;i++)
            if( cost[i] <= 0.6f )
                ok.add(i);
        if( ok.isEmpty() ) {
            Arrays.fill(outlier, true);
            return new float[]{0, 0, 0};
        }
        float[] xs = new float[ok.size()], ys = new float[ok.size()];
        for(int k=0;k<xs.length;k++) {
            xs[k] = offsets[ok.get(k)*2];
            ys[k] = offsets[ok.get(k)*2+1];
        }
        Arrays.sort(xs);
        Arrays.sort(ys);
        float mx = xs[xs.length/2], my = ys[ys.length/2];
        float sx = 0, sy = 0;
        int used = 0;
        for(int i=0;i<n;i++) {
            boolean bad = cost[i] > 0.6f || Math.hypot(offsets[i*2]-mx, offsets[i*2+1]-my) > 1.5;
            outlier[i] = bad;
            if( !bad ) {
                sx += offsets[i*2];
                sy += offsets[i*2+1];
                used++;
            }
        }
        return used == 0 ? new float[]{mx, my, 0} : new float[]{sx/used, sy/used, used};
    }

    public static int[] stretch(int[] luma) {
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        int want = (int)(luma.length*0.99), sum = 0, p99 = 255;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum >= want ) {
                p99 = i;
                break;
            }
        }
        float gain = Math.max(1f, Math.min(8f, 200f/Math.max(1, p99)));
        if( gain <= 1.05f )
            return luma;
        int[] r = new int[luma.length];
        for(int i=0;i<r.length;i++)
            r[i] = Math.min(255, Math.round(luma[i]*gain));
        return r;
    }

    /**
     * Strength of a corner: the smaller eigenvalue of the structure tensor over a 7 by 7 patch
     * (Shi and Tomasi). Corners and crossing lines score high, straight edges and flat areas low.
     */
    static float corner(int[] l, int w, int h, int x, int y) {
        double xx = 0, yy = 0, xy = 0;
        for(int j=-3;j<=3;j++)
            for(int i=-3;i<=3;i++) {
                int at = (y+j)*w + x+i;
                double gx = l[at+1]-l[at-1], gy = l[at+w]-l[at-w];
                xx += gx*gx;
                yy += gy*gy;
                xy += gx*gy;
            }
        double tr = xx+yy, det = xx*yy-xy*xy;
        double low = tr/2 - Math.sqrt(Math.max(0, tr*tr/4 - det));
        return (float)Math.sqrt(Math.max(0, low)/49.0);
    }

    /**
     * Prominent points that stay put: lamps and other light spots first, then corners of lines
     * and edges. Points in keep stay and new ones keep a distance to them. x, y pairs.
     */
    public static int[] pickStable(int[] luma, int w, int h, int[] keep, int max) {
        int[] l = stretch(luma);
        float[] f = new float[w*h];
        for(int i=0;i<f.length;i++)
            f[i] = l[i];
        float[] around = SuperHdr.box(f, w, h, Math.max(4, w/24));
        int margin = HALF+12;
        List<int[]> cand = new ArrayList<>();
        for(int y=margin;y<h-margin;y+=2) {
            for(int x=margin;x<w-margin;x+=2) {
                int v = l[y*w+x];
                float light = v-around[y*w+x];
                float score = 0;
                if( light >= MIN_CONTRAST ) {
                    boolean top = true;
                    for(int j=-2;j<=2 && top;j++)
                        for(int i=-2;i<=2 && top;i++)
                            top = l[(y+j)*w+x+i] <= v;
                    if( top )
                        score = 2f*light; // a light: visible at every exposure
                }
                if( score == 0 ) {
                    float c = corner(l, w, h, x, y);
                    if( c >= 6f )
                        score = c;
                }
                if( score > 0 )
                    cand.add(new int[]{x, y, Math.round(score*10)});
            }
        }
        cand.sort((a, b) -> b[2]-a[2]);
        int spacing = Math.max(10, w/7);
        List<int[]> chosen = new ArrayList<>();
        for(int i=0;i+1<keep.length;i+=2)
            chosen.add(new int[]{keep[i], keep[i+1], 0});
        for(int[] c : cand) {
            if( chosen.size() >= max )
                break;
            boolean free = true;
            for(int[] o : chosen)
                free &= Math.abs(o[0]-c[0]) >= spacing || Math.abs(o[1]-c[1]) >= spacing;
            if( free )
                chosen.add(c);
        }
        int[] r = new int[chosen.size()*2];
        for(int i=0;i<chosen.size();i++) {
            r[i*2] = chosen.get(i)[0];
            r[i*2+1] = chosen.get(i)[1];
        }
        return r;
    }

    /**
     * Like track, but each patch is compared after taking off its mean and dividing by its
     * contrast, so a point is still found when the exposure changes between steps of a series.
     * cost receives the remaining difference per point, 0 perfect, about 1 for no match.
     */
    public static int[] trackNormalized(int[] ref, int[] cur, int w, int h, int[] points, int range, float[] cost) {
        int[] r = new int[points.length];
        int n = (2*TRACK_HALF+1)*(2*TRACK_HALF+1);
        float[] a = new float[n], b = new float[n];
        for(int p=0;p<points.length;p+=2) {
            int px = points[p], py = points[p+1];
            if( !patch(ref, w, h, px, py, a) ) {
                cost[p/2] = 1f;
                continue;
            }
            float best = Float.MAX_VALUE;
            int bx = 0, by = 0;
            for(int dy=-range;dy<=range;dy++)
                for(int dx=-range;dx<=range;dx++) {
                    if( !patch(cur, w, h, px+dx, py+dy, b) )
                        continue;
                    float c = 0;
                    for(int i=0;i<n;i++)
                        c += Math.abs(a[i]-b[i]);
                    c /= n;
                    if( c < best-1e-6f || (Math.abs(c-best) <= 1e-6f && Math.abs(dx)+Math.abs(dy) < Math.abs(bx)+Math.abs(by)) ) {
                        best = c;
                        bx = dx;
                        by = dy;
                    }
                }
            r[p] = bx;
            r[p+1] = by;
            cost[p/2] = best == Float.MAX_VALUE ? 1f : best;
        }
        return r;
    }

    /** Normalized patch around x, y; false outside the image or for a flat patch. */
    private static boolean patch(int[] l, int w, int h, int x, int y, float[] out) {
        if( x-TRACK_HALF < 0 || y-TRACK_HALF < 0 || x+TRACK_HALF >= w || y+TRACK_HALF >= h )
            return false;
        int k = 0;
        double sum = 0, sum2 = 0;
        for(int j=-TRACK_HALF;j<=TRACK_HALF;j++)
            for(int i=-TRACK_HALF;i<=TRACK_HALF;i++) {
                float v = l[(y+j)*w+x+i];
                out[k++] = v;
                sum += v;
                sum2 += v*v;
            }
        double mean = sum/k, sd = Math.sqrt(Math.max(0, sum2/k - mean*mean));
        if( sd < 4.0 )
            return false; // too flat: in the dark such a patch matches noise
        for(int i=0;i<k;i++)
            out[i] = (float)((out[i]-mean)/sd);
        return true;
    }

    /**
     * Points that can be seen in all given pictures of different exposure: not flat and not
     * clipped there. Used in the first phase, after the darkest, middle and brightest exposure.
     */
    public static int[] survivors(List<int[]> lumas, int w, int h, int[] points) {
        List<Integer> keep = new ArrayList<>();
        float[] tmp = new float[(2*TRACK_HALF+1)*(2*TRACK_HALF+1)];
        for(int p=0;p+1<points.length;p+=2) {
            boolean ok = true;
            for(int[] l : lumas) {
                if( !patch(l, w, h, points[p], points[p+1], tmp) ) {
                    ok = false;
                    break;
                }
            }
            if( ok ) {
                keep.add(points[p]);
                keep.add(points[p+1]);
            }
        }
        int[] r = new int[keep.size()];
        for(int i=0;i<r.length;i++)
            r[i] = keep.get(i);
        return r;
    }

    /** Traffic light for a movement in preview pixels: 0 green, 1 yellow, 2 red. */
    public static int level(double moved) {
        return moved < 0.75 ? 0 : moved < 2.0 ? 1 : 2;
    }

    /**
     * Stillness while shooting: movement between two analyses in preview pixels. 0 green below
     * 0.6, 1 yellow below 1.2, 2 red; unknown (no points) counts as green.
     */
    public static int stillLevel(float step) {
        return Float.isNaN(step) ? 0 : step < 0.6f ? 0 : step < 1.2f ? 1 : 2;
    }

    /** Green tolerance while shooting, in preview pixels: wider than before the shutter. */
    public static final float SHOOT_GREEN = 1.5f;

    /** Distance from the start points while shooting: 0 green below 1.5, 1 yellow below 3, 2 red. */
    public static int shootLevel(double moved) {
        return moved < SHOOT_GREEN ? 0 : moved < 3.0 ? 1 : 2;
    }
}
