/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Refines the coarse offset of a frame at full resolution. A few patches with much structure are
 * taken from the reference, at night usually the lights, and searched for in the frame. The
 * frame is first brought to the exposure of the reference. Where no patch has enough structure,
 * the coarse offset stays and the result says so.
 */
public final class FineAlign {
    private FineAlign() { }

    public static final int PATCH = 160, PATCHES = 4;
    private static final int BLOCK = 16;
    private static final float MIN_ENERGY = 6f;

    /** Patch positions, top left corners at full resolution. */
    public static final class Patches {
        public final int[] x, y;
        public final int size;
        Patches(int[] x, int[] y, int size) { this.x = x; this.y = y; this.size = size; }
        public int count() { return x.length; }
    }

    /**
     * @param luma brightness 0..255 of the reference at full size
     * @param margin keeps patches this far from the border, so the search stays inside
     */
    public static Patches choose(byte[] luma, int w, int h, int margin) {
        int bw = w/BLOCK, bh = h/BLOCK;
        float[] energy = new float[bw*bh];
        for(int by=0;by<bh;by++) {
            for(int bx=0;bx<bw;bx++) {
                float e = 0;
                int clipped = 0;
                for(int y=by*BLOCK+1;y<(by+1)*BLOCK-1;y+=2) {
                    for(int x=bx*BLOCK+1;x<(bx+1)*BLOCK-1;x+=2) {
                        int c = luma[y*w+x]&255;
                        if( c > 250 )
                            clipped++;
                        e += Math.abs(c-(luma[y*w+x+1]&255)) + Math.abs(c-(luma[(y+1)*w+x]&255));
                    }
                }
                energy[by*bw+bx] = clipped > BLOCK*BLOCK/8 ? e*0.25f : e/(BLOCK*BLOCK/4f);
            }
        }
        int size = Math.min(PATCH, Math.max(16, Math.min(w, h)/4));
        int half = size/2;
        List<int[]> chosen = new ArrayList<>();
        for(int k=0;k<PATCHES;k++) {
            float best = MIN_ENERGY;
            int bx = -1, by = -1;
            for(int i=0;i<energy.length;i++) {
                int cx = (i%bw)*BLOCK+BLOCK/2, cy = (i/bw)*BLOCK+BLOCK/2;
                if( cx-half < margin || cy-half < margin || cx+half > w-margin || cy+half > h-margin )
                    continue;
                boolean free = true;
                for(int[] c : chosen)
                    free &= Math.abs(c[0]-cx) > size || Math.abs(c[1]-cy) > size;
                if( free && energy[i] > best ) {
                    best = energy[i];
                    bx = cx;
                    by = cy;
                }
            }
            if( bx < 0 )
                break;
            chosen.add(new int[]{bx, by});
        }
        int[] xs = new int[chosen.size()], ys = new int[chosen.size()];
        for(int i=0;i<xs.length;i++) {
            xs[i] = chosen.get(i)[0]-half;
            ys[i] = chosen.get(i)[1]-half;
        }
        return new Patches(xs, ys, size);
    }

    /** Table that maps the frame's brightness to the exposure of the reference; -1 for unusable tones. */
    public static int[] exposureTable(float gain) {
        int[] t = new int[256];
        for(int v=0;v<256;v++) {
            double lin = ZoneMeter.toLinear(v/255.0)*gain;
            boolean useless = v < 4 || v > 250 || lin > 1.0;
            double e = lin <= 0.0031308 ? 12.92*lin : 1.055*Math.pow(lin, 1/2.4)-0.055;
            t[v] = useless ? -1 : (int)Math.round(Math.min(1.0, e)*255);
        }
        return t;
    }

    /**
     * Best offset near the prediction: the frame pixel (x+dx, y+dy) shows the reference pixel (x, y).
     * @return dx, dy and 1 when it was found, 0 when the prediction stays
     */
    public static int[] refine(byte[] ref, byte[] frame, int w, int h, Patches p, int[] table, int predX, int predY, int range) {
        if( p.count() == 0 )
            return new int[]{predX, predY, 0, 0, 0};
        long bestCost = Long.MAX_VALUE;
        int bx = predX, by = predY;
        for(int pass=0;pass<2;pass++) {
            int step = pass == 0 ? 2 : 1, r = pass == 0 ? range : 2;
            int cx = bx, cy = by;
            for(int dy=cy-r;dy<=cy+r;dy+=step) {
                for(int dx=cx-r;dx<=cx+r;dx+=step) {
                    long cost = cost(ref, frame, w, h, p, table, dx, dy);
                    if( cost < 0 )
                        continue;
                    if( cost < bestCost || (cost == bestCost && Math.abs(dx-predX)+Math.abs(dy-predY) < Math.abs(bx-predX)+Math.abs(by-predY)) ) {
                        bestCost = cost;
                        bx = dx;
                        by = dy;
                    }
                }
            }
        }
        if( bestCost == Long.MAX_VALUE )
            return new int[]{bx, by, 0, 0, 0};
        // fraction of a pixel from a parabola through the costs left, here and right
        int fx = sub(cost(ref, frame, w, h, p, table, bx-1, by), bestCost, cost(ref, frame, w, h, p, table, bx+1, by));
        int fy = sub(cost(ref, frame, w, h, p, table, bx, by-1), bestCost, cost(ref, frame, w, h, p, table, bx, by+1));
        return new int[]{bx, by, 1, fx, fy};
    }

    /** Vertex of the parabola through three costs, in 1/16 pixel, 0 if not a clear minimum. */
    static int sub(long left, long here, long right) {
        if( left < 0 || right < 0 )
            return 0;
        double d = left - 2.0*here + right;
        if( d <= 0 )
            return 0;
        double f = (left - right)/(2.0*d);
        return (int)Math.round(Math.max(-0.5, Math.min(0.5, f))*16);
    }

    /** Mean absolute difference times 1024 for one offset, -1 if no pixel could be compared. */
    private static long cost(byte[] ref, byte[] frame, int w, int h, Patches p, int[] table, int dx, int dy) {
        long cost = 0, n = 0;
        for(int k=0;k<p.count();k++) {
            for(int y=p.y[k];y<p.y[k]+p.size;y+=2) {
                int fy = y+dy;
                if( fy < 0 || fy >= h )
                    continue;
                for(int x=p.x[k];x<p.x[k]+p.size;x+=2) {
                    int fx = x+dx;
                    if( fx < 0 || fx >= w )
                        continue;
                    int f = table[frame[fy*w+fx]&255];
                    if( f < 0 )
                        continue;
                    cost += Math.abs((ref[y*w+x]&255)-f);
                    n++;
                }
            }
        }
        return n == 0 ? -1 : cost*1024/n;
    }
}
