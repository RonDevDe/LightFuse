/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Alignment in tiles, as HDR+ and Night Sight do it: the frame is not only shifted as a whole,
 * every tile with structure is searched on its own around the global offset. From the tile
 * offsets a smooth motion is fitted (shift, turn, scale, perspective), outliers such as moving
 * branches are dropped. Handheld night series drift by 50 to 120 pixels and turn a little;
 * one offset for the whole frame left double edges towards the borders.
 *
 * Convention as in FineAlign: the frame point (x + dx(x, y), y + dy(x, y)) shows the reference
 * point (x, y).
 */
public final class WarpAlign {
    private WarpAlign() { }

    public static final int TILE = 128, SEARCH = 32;
    private static final float MIN_ENERGY = 5f;

    /** Measured offsets of the tiles: centre x, y and offset dx, dy, one entry per usable tile. */
    public static final class Field {
        public final List<float[]> tiles = java.util.Collections.synchronizedList(new ArrayList<>());
    }

    /**
     * Motion of the frame relative to the reference: dx and dy as polynomials of second order in
     * the centred, scaled position (u, v), so shift, turn, scale and the slight perspective of a
     * tilted phone are all covered. Terms: 1, u, v, u*u, u*v, v*v.
     */
    public static final class Warp {
        public final double[] px = new double[6], py = new double[6];
        public double cx, cy, scale = 1;
        public int used, tiles, terms = 1; // 1 shift only, 3 affine, 6 second order
        public double residual; // mean remaining error of the used tiles in pixels

        public static Warp shift(double dx, double dy) {
            Warp w = new Warp();
            w.px[0] = dx;
            w.py[0] = dy;
            return w;
        }

        public boolean bent() { return terms > 1; }

        /** The same motion for a picture k times as large (measured at half size, used at full size). */
        public Warp scaled(double k) {
            Warp w = new Warp();
            for(int i=0;i<6;i++) {
                w.px[i] = px[i]*k;
                w.py[i] = py[i]*k;
            }
            w.cx = cx*k;
            w.cy = cy*k;
            w.scale = scale/k;
            w.terms = terms;
            w.used = used;
            w.tiles = tiles;
            w.residual = residual*k;
            return w;
        }

        /** Smallest and largest vertical source offset along row y, for knowing which rows are needed. */
        public int[] rowSpan(int w, int y) {
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for(int i=0;i<=8;i++) {
                double v = dy(i*(w-1)/8.0, y);
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            return new int[]{(int)Math.floor(lo)-1, (int)Math.ceil(hi)+2};
        }
        public double dx(double x, double y) { return eval(px, x, y); }
        public double dy(double x, double y) { return eval(py, x, y); }

        private double eval(double[] p, double x, double y) {
            double u = (x-cx)*scale, v = (y-cy)*scale;
            return p[0] + p[1]*u + p[2]*v + p[3]*u*u + p[4]*u*v + p[5]*v*v;
        }

        /** Largest difference to a pure shift (the one at the centre) anywhere in a w by h picture, in pixels. */
        public double bend(int w, int h) {
            double ox = dx(w/2.0, h/2.0), oy = dy(w/2.0, h/2.0), m = 0;
            for(int i=0;i<=4;i++)
                for(int k=0;k<=4;k++) {
                    double x = i*(w-1)/4.0, y = k*(h-1)/4.0;
                    m = Math.max(m, Math.hypot(dx(x, y)-ox, dy(x, y)-oy));
                }
            return m;
        }
    }

    /**
     * Searches every tile with structure near the global offset gx, gy.
     * @param table frame brightness brought to the exposure of the reference, -1 for unusable
     */
    public static Field measure(byte[] ref, byte[] frame, int w, int h, int[] table, int gx, int gy, int tile) {
        Field f = new Field();
        measureRows(ref, frame, w, h, table, gx, gy, tile, 0, tileRows(h, tile), f);
        return f;
    }

    public static int tileRows(int h, int tile) { return Math.max(1, h/tile); }

    /** Tile rows from..to only, so several threads can share the work; results go into f. */
    public static void measureRows(byte[] ref, byte[] frame, int w, int h, int[] table, int gx, int gy, int tile, int from, int to, Field f) {
        int cols = Math.max(1, w/tile), rows = tileRows(h, tile);
        int tw = w/cols, th = h/rows;
        for(int ty=from;ty<Math.min(to, rows);ty++)
            for(int tx=0;tx<cols;tx++) {
                int x0 = tx*tw, y0 = ty*th;
                if( energy(ref, w, x0, y0, tw, th) < MIN_ENERGY )
                    continue;
                // coarse search in steps of 4 on every 4th pixel, then fine in steps of 1
                long best = Long.MAX_VALUE;
                int bx = gx, by = gy;
                for(int dy=gy-SEARCH;dy<=gy+SEARCH;dy+=4)
                    for(int dx=gx-SEARCH;dx<=gx+SEARCH;dx+=4) {
                        long c = cost(ref, frame, w, h, table, x0, y0, tw, th, dx, dy, 4);
                        if( c >= 0 && c < best ) {
                            best = c;
                            bx = dx;
                            by = dy;
                        }
                    }
                if( best == Long.MAX_VALUE )
                    continue;
                int cx = bx, cy = by;
                best = Long.MAX_VALUE;
                for(int dy=cy-3;dy<=cy+3;dy++)
                    for(int dx=cx-3;dx<=cx+3;dx++) {
                        long c = cost(ref, frame, w, h, table, x0, y0, tw, th, dx, dy, 2);
                        if( c >= 0 && c < best ) {
                            best = c;
                            bx = dx;
                            by = dy;
                        }
                    }
                if( best == Long.MAX_VALUE )
                    continue;
                int sx = FineAlign.sub(cost(ref, frame, w, h, table, x0, y0, tw, th, bx-1, by, 2), best, cost(ref, frame, w, h, table, x0, y0, tw, th, bx+1, by, 2));
                int sy = FineAlign.sub(cost(ref, frame, w, h, table, x0, y0, tw, th, bx, by-1, 2), best, cost(ref, frame, w, h, table, x0, y0, tw, th, bx, by+1, 2));
                // a clear minimum only: the best offset must be clearly better than the far ones
                long far = cost(ref, frame, w, h, table, x0, y0, tw, th, bx+6, by+6, 2);
                if( far >= 0 && far < best*1.15 )
                    continue;
                f.tiles.add(new float[]{x0 + tw/2f, y0 + th/2f, bx + sx/16f, by + sy/16f});
            }
    }

    /**
     * Fit with outliers dropped (moving branches, wrong matches): first over all tiles, then only
     * over tiles within 4, 2 and 1.5 pixels of the fit. Second order needs 20 tiles over the
     * picture, affine 6, otherwise the median shift of the tiles or the global shift stays.
     */
    public static Warp fit(Field f, int w, int h, int gx, int gy) {
        int n = f.tiles.size();
        Warp warp = Warp.shift(gx, gy);
        warp.cx = w/2.0;
        warp.cy = h/2.0;
        warp.scale = 2.0/Math.max(w, h);
        warp.tiles = n;
        if( n == 0 )
            return warp;
        float[] xs = new float[n], ys = new float[n];
        for(int i=0;i<n;i++) {
            xs[i] = f.tiles.get(i)[2];
            ys[i] = f.tiles.get(i)[3];
        }
        warp.px[0] = median(xs);
        warp.py[0] = median(ys);
        boolean[] use = new boolean[n];
        double[] limits = {Double.MAX_VALUE, 4, 2, 1.5};
        for(int terms : new int[]{6, 3}) {
            Warp tryWarp = new Warp();
            tryWarp.cx = warp.cx;
            tryWarp.cy = warp.cy;
            tryWarp.scale = warp.scale;
            tryWarp.px[0] = warp.px[0];
            tryWarp.py[0] = warp.py[0];
            boolean ok = true;
            for(double limit : limits) {
                int k = 0;
                for(int i=0;i<n;i++) {
                    float[] t = f.tiles.get(i);
                    use[i] = limit == Double.MAX_VALUE || Math.hypot(tryWarp.dx(t[0], t[1])-t[2], tryWarp.dy(t[0], t[1])-t[3]) <= limit;
                    if( use[i] )
                        k++;
                }
                if( k < (terms == 6 ? 20 : 6) || !spread(f, use, w, h) || !solve(f, use, tryWarp, terms) ) {
                    ok = false;
                    break;
                }
            }
            // a plausible handheld motion only: at most about 3 % turn or scale and 2 % perspective
            if( ok && (Math.abs(tryWarp.px[1]) > 0.03*Math.max(w, h)/2 || Math.abs(tryWarp.px[2]) > 0.03*Math.max(w, h)/2
                    || Math.abs(tryWarp.py[1]) > 0.03*Math.max(w, h)/2 || Math.abs(tryWarp.py[2]) > 0.03*Math.max(w, h)/2) )
                ok = false;
            if( ok ) {
                tryWarp.terms = terms;
                warp = tryWarp;
                warp.tiles = n;
                break;
            }
        }
        double err = 0;
        int k = 0;
        for(int i=0;i<n;i++) {
            float[] t = f.tiles.get(i);
            double e = Math.hypot(warp.dx(t[0], t[1])-t[2], warp.dy(t[0], t[1])-t[3]);
            if( e <= 1.5 ) {
                err += e;
                k++;
            }
        }
        warp.used = k;
        warp.residual = k == 0 ? 0 : err/k;
        return warp;
    }

    /** Tiles in use must cover the picture, not one corner, for the turn to be trustworthy. */
    private static boolean spread(Field f, boolean[] use, int w, int h) {
        double minX = w, maxX = 0, minY = h, maxY = 0;
        for(int i=0;i<use.length;i++)
            if( use[i] ) {
                float[] t = f.tiles.get(i);
                minX = Math.min(minX, t[0]);
                maxX = Math.max(maxX, t[0]);
                minY = Math.min(minY, t[1]);
                maxY = Math.max(maxY, t[1]);
            }
        return maxX-minX >= w*0.4 && maxY-minY >= h*0.4;
    }

    /** Least squares for the first terms of dx and dy; false when the system has no clear solution. */
    private static boolean solve(Field f, boolean[] use, Warp warp, int terms) {
        double[][] m = new double[terms][terms];
        double[] bx = new double[terms], by = new double[terms];
        double[] v = new double[6];
        for(int i=0;i<use.length;i++)
            if( use[i] ) {
                float[] t = f.tiles.get(i);
                double u = (t[0]-warp.cx)*warp.scale, w = (t[1]-warp.cy)*warp.scale;
                v[0] = 1; v[1] = u; v[2] = w; v[3] = u*u; v[4] = u*w; v[5] = w*w;
                for(int r=0;r<terms;r++) {
                    for(int c=0;c<terms;c++)
                        m[r][c] += v[r]*v[c];
                    bx[r] += v[r]*t[2];
                    by[r] += v[r]*t[3];
                }
            }
        double[] sx = gauss(m, bx), sy = gauss(m, by);
        if( sx == null || sy == null )
            return false;
        java.util.Arrays.fill(warp.px, 0);
        java.util.Arrays.fill(warp.py, 0);
        System.arraycopy(sx, 0, warp.px, 0, terms);
        System.arraycopy(sy, 0, warp.py, 0, terms);
        return true;
    }

    static double[] gauss(double[][] a0, double[] b0) {
        int n = b0.length;
        double[][] a = new double[n][];
        for(int i=0;i<n;i++)
            a[i] = a0[i].clone();
        double[] b = b0.clone();
        for(int c=0;c<n;c++) {
            int p = c;
            for(int r=c+1;r<n;r++)
                if( Math.abs(a[r][c]) > Math.abs(a[p][c]) )
                    p = r;
            if( Math.abs(a[p][c]) < 1e-12 )
                return null;
            double[] t = a[c]; a[c] = a[p]; a[p] = t;
            double tb = b[c]; b[c] = b[p]; b[p] = tb;
            for(int r=c+1;r<n;r++) {
                double k = a[r][c]/a[c][c];
                for(int q=c;q<n;q++)
                    a[r][q] -= k*a[c][q];
                b[r] -= k*b[c];
            }
        }
        double[] x = new double[n];
        for(int r=n-1;r>=0;r--) {
            double s = b[r];
            for(int q=r+1;q<n;q++)
                s -= a[r][q]*x[q];
            x[r] = s/a[r][r];
        }
        return x;
    }

    private static float energy(byte[] l, int w, int x0, int y0, int tw, int th) {
        long e = 0;
        int n = 0;
        for(int y=y0+1;y<y0+th-1;y+=2)
            for(int x=x0+1;x<x0+tw-1;x+=2) {
                int c = l[y*w+x]&255;
                e += Math.abs(c-(l[y*w+x+1]&255)) + Math.abs(c-(l[(y+1)*w+x]&255));
                n++;
            }
        return n == 0 ? 0 : e/(float)n;
    }

    private static long cost(byte[] ref, byte[] frame, int w, int h, int[] table, int x0, int y0, int tw, int th, int dx, int dy, int step) {
        long c = 0, n = 0;
        for(int y=y0;y<y0+th;y+=step) {
            int fy = y+dy;
            if( fy < 0 || fy >= h )
                continue;
            for(int x=x0;x<x0+tw;x+=step) {
                int fx = x+dx;
                if( fx < 0 || fx >= w )
                    continue;
                int v = table[frame[fy*w+fx]&255];
                if( v < 0 )
                    continue;
                c += Math.abs((ref[y*w+x]&255)-v);
                n++;
            }
        }
        // at least half the tile must be comparable
        return n*step*step*2 < (long)tw*th ? -1 : c*1024/n;
    }

    private static double median(float[] v) {
        float[] c = v.clone();
        java.util.Arrays.sort(c);
        return c[c.length/2];
    }

    /**
     * One row of the frame as seen from the reference row y, sampled bilinearly through the warp.
     * Points outside the frame get the nearest border pixel and keep = 0, so they do not count.
     */
    public static void row(int[] frame, int w, int h, Warp warp, int y, int[] out, float[] keep) {
        for(int x=0;x<w;x++) {
            double fx = x + warp.dx(x, y), fy = y + warp.dy(x, y);
            int ix = (int)Math.floor(fx), iy = (int)Math.floor(fy);
            boolean inside = ix >= 0 && iy >= 0 && ix+1 < w && iy+1 < h;
            if( keep != null )
                keep[x] = inside ? 1f : 0f;
            ix = Math.max(0, Math.min(w-2, ix));
            iy = Math.max(0, Math.min(h-2, iy));
            float tx = (float)Math.max(0, Math.min(1, fx-ix)), ty = (float)Math.max(0, Math.min(1, fy-iy));
            int i = iy*w+ix;
            int top = HdrMerge.lerp(frame[i], frame[i+1], tx), bottom = HdrMerge.lerp(frame[i+w], frame[i+w+1], tx);
            out[x] = HdrMerge.lerp(top, bottom, ty);
        }
    }
}
