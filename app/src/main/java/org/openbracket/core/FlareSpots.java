/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Reflection spots of phone lenses: a light is mirrored through the optical centre and shows up
 * there as a small coloured spot (Dai et al., CVPR 2023, describe this symmetry). The spot is
 * looked for exactly there and filled from its surroundings. The optical centre is taken as the
 * picture centre. Long light rays and veiling glare are not handled.
 */
public final class FlareSpots {
    private FlareSpots() { }

    /** Position and radius as shares of the picture width and height. */
    public static final class Spot {
        public final float x, y, radius;
        public Spot(float x, float y, float radius) { this.x = x; this.y = y; this.radius = radius; }
    }

    private static int luma(int c) {
        return (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
    }

    /**
     * Spots that behave like reflections across the series: when the phone moves, the scene moves
     * one way and the reflection the other way, mirrored through the centre. Objects such as lit
     * windows follow the scene and are kept. Without movement nothing can be told apart, so then
     * nothing is removed.
     */
    public static List<Spot> find(HdrMerge.Plan plan, List<int[]> small) {
        int w = plan.width, h = plan.height;
        List<Spot> out = new ArrayList<>();
        for(Spot s : find(small.get(plan.darkest), small.get(plan.reference), w, h)) {
            int bx = (int)(s.x*w), by = (int)(s.y*h);
            int votes = 0, moved = 0;
            for(int i=0;i<plan.frames;i++) {
                int dx = plan.shiftX[i], dy = plan.shiftY[i];
                if( i == plan.reference || Math.abs(dx)+Math.abs(dy) < 2 || i == plan.darkest )
                    continue;
                moved++;
                float asReflection = peak(small.get(i), w, h, bx-dx, by-dy), asObject = peak(small.get(i), w, h, bx+dx, by+dy);
                if( asReflection > asObject+8 )
                    votes++;
            }
            if( moved > 0 && votes*2 > moved )
                out.add(s);
        }
        return out;
    }

    private static float peak(int[] argb, int w, int h, int cx, int cy) {
        float best = -999;
        for(int y=cy-1;y<=cy+1;y++) {
            for(int x=cx-1;x<=cx+1;x++) {
                if( x < 2 || y < 2 || x >= w-2 || y >= h-2 )
                    continue;
                float ring = (luma(argb[(y-2)*w+x]) + luma(argb[(y+2)*w+x]) + luma(argb[y*w+x-2]) + luma(argb[y*w+x+2]))/4f;
                best = Math.max(best, luma(argb[y*w+x])-ring);
            }
        }
        return best;
    }

    /**
     * Candidates only: bright compact spots opposite lights.
     * @param dark ARGB of the darkest frame, there lights are the only bright parts
     * @param ref ARGB of the reference frame, same size
     */
    public static List<Spot> find(int[] dark, int[] ref, int w, int h) {
        List<Spot> r = new ArrayList<>();
        float[] l = new float[w*h];
        for(int i=0;i<l.length;i++)
            l[i] = luma(ref[i]);
        float[] around = SuperHdr.box(l, w, h, Math.max(3, w/50));
        boolean[] seen = new boolean[w*h];
        int maxArea = w*h/400;
        int search = Math.max(3, w/25);
        for(int i=0;i<dark.length;i++) {
            if( seen[i] || luma(dark[i]) < 200 )
                continue;
            // one light: flood the bright area
            List<Integer> stack = new ArrayList<>();
            stack.add(i);
            seen[i] = true;
            long sx = 0, sy = 0;
            int area = 0;
            while( !stack.isEmpty() ) {
                int p = stack.remove(stack.size()-1);
                area++;
                sx += p%w;
                sy += p/w;
                int px = p%w, py = p/w;
                int[] next = {px > 0 ? p-1 : -1, px < w-1 ? p+1 : -1, py > 0 ? p-w : -1, py < h-1 ? p+w : -1};
                for(int q : next) {
                    if( q >= 0 && !seen[q] && luma(dark[q]) >= 160 ) {
                        seen[q] = true;
                        stack.add(q);
                    }
                }
            }
            if( area > maxArea )
                continue; // sun or sky, not a point light
            int lx = (int)(sx/area), ly = (int)(sy/area);
            int mx = w-1-lx, my = h-1-ly;
            if( Math.abs(mx-lx) < search && Math.abs(my-ly) < search )
                continue; // light in the centre covers its own mirror point
            float best = 22f;
            int bx = -1, by = -1;
            for(int y=Math.max(0, my-search);y<Math.min(h, my+search);y++) {
                for(int x=Math.max(0, mx-search);x<Math.min(w, mx+search);x++) {
                    float excess = l[y*w+x]-around[y*w+x];
                    if( excess > best && luma(dark[y*w+x]) < 160 ) {
                        best = excess;
                        bx = x;
                        by = y;
                    }
                }
            }
            if( bx < 0 )
                continue;
            int radius = 1;
            while( radius < search ) {
                int on = 0, all = 0;
                for(int a=0;a<16;a++) {
                    int x = bx+(int)Math.round(radius*Math.cos(a*Math.PI/8)), y = by+(int)Math.round(radius*Math.sin(a*Math.PI/8));
                    if( x < 0 || y < 0 || x >= w || y >= h )
                        continue;
                    all++;
                    if( l[y*w+x]-around[y*w+x] > best*0.35f )
                        on++;
                }
                if( on*3 < all )
                    break;
                radius++;
            }
            if( radius >= search )
                continue; // too large for a reflection spot
            r.add(new Spot((bx+0.5f)/w, (by+0.5f)/h, (radius+1.5f)/w));
        }
        return r;
    }

    /** Fills a spot in an ARGB picture from a ring around it, with a soft edge. */
    public static void fill(int[] argb, int w, int h, Spot s) {
        fill(argb, w, h, s.x*w, s.y*h, Math.max(2f, s.radius*w));
    }

    /** Same with the centre and radius in pixels of argb. */
    public static void fill(int[] argb, int w, int h, float cx, float cy, float r) {
        int ring = 48;
        float[][] ringColour = new float[ring][3];
        float[][] ringPos = new float[ring][2];
        for(int a=0;a<ring;a++) {
            double t = a*2*Math.PI/ring;
            int x = Math.max(0, Math.min(w-1, (int)Math.round(cx+(r+2)*Math.cos(t))));
            int y = Math.max(0, Math.min(h-1, (int)Math.round(cy+(r+2)*Math.sin(t))));
            int c = argb[y*w+x];
            ringColour[a][0] = (c>>16)&255;
            ringColour[a][1] = (c>>8)&255;
            ringColour[a][2] = c&255;
            ringPos[a][0] = x;
            ringPos[a][1] = y;
        }
        int x0 = Math.max(0, (int)(cx-r)), x1 = Math.min(w-1, (int)(cx+r)+1);
        int y0 = Math.max(0, (int)(cy-r)), y1 = Math.min(h-1, (int)(cy+r)+1);
        for(int y=y0;y<=y1;y++) {
            for(int x=x0;x<=x1;x++) {
                float d = (float)Math.hypot(x-cx, y-cy);
                if( d > r )
                    continue;
                float[] sum = new float[3];
                float weights = 0;
                for(int a=0;a<ring;a++) {
                    float dd = (x-ringPos[a][0])*(x-ringPos[a][0]) + (y-ringPos[a][1])*(y-ringPos[a][1]);
                    float wgt = 1f/(dd+1f);
                    weights += wgt;
                    for(int c=0;c<3;c++)
                        sum[c] += wgt*ringColour[a][c];
                }
                float edge = Math.min(1f, (r-d)/2f);
                int old = argb[y*w+x];
                int[] o = {(old>>16)&255, (old>>8)&255, old&255};
                int[] n = new int[3];
                for(int c=0;c<3;c++)
                    n[c] = Math.round(o[c] + edge*(sum[c]/weights-o[c]));
                argb[y*w+x] = (old & 0xFF000000) | (n[0]<<16) | (n[1]<<8) | n[2];
            }
        }
    }
}
