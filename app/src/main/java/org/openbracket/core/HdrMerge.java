/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Merges a series into one linear picture. The frames come one after the other, so the working
 * memory does not grow with the length of the series. The weighted merge follows the usual
 * radiance map idea (Debevec and Malik, also used in Luminance HDR), written anew for rows of
 * 8-bit pixels. Longer exposures count more, because they carry less noise in the dark.
 */
public final class HdrMerge {
    private HdrMerge() { }

    /**
     * Leaves reflection spots out of every frame. A spot found at R in the reference lies, in the
     * result, at R minus twice the frame's offset, because it moves against the scene. The other
     * frames show the real scene there, so it is filled from data, not invented.
     */
    public static void excludeSpots(Plan p, List<FlareSpots.Spot> spots) {
        int w = p.width, h = p.height;
        for(FlareSpots.Spot s : spots) {
            float r = s.radius*w+1.5f;
            for(int i=0;i<p.frames;i++) {
                float cx = s.x*w - 2f*p.shiftX[i], cy = s.y*h - 2f*p.shiftY[i];
                if( p.keep[i] == null ) {
                    p.keep[i] = new float[w*h];
                    Arrays.fill(p.keep[i], 1f);
                }
                for(int y=Math.max(0, (int)(cy-r-2));y<Math.min(h, (int)(cy+r+3));y++) {
                    for(int x=Math.max(0, (int)(cx-r-2));x<Math.min(w, (int)(cx+r+3));x++) {
                        float d = (float)Math.hypot(x-cx, y-cy);
                        float keep = Math.max(0f, Math.min(1f, (d-r)/2f));
                        p.keep[i][y*w+x] *= keep;
                    }
                }
            }
        }
    }

    /** Weight of a linear value: full in the middle, none when clipped, little in the noise floor. */
    static float linearHat(float v) {
        float low = Math.max(0f, Math.min(1f, (v-0.0005f)/0.012f)), high = Math.max(0f, Math.min(1f, (0.97f-v)/0.12f));
        return low*low*(3f-2f*low)*high*high*(3f-2f*high);
    }

    /** Floats per pixel in the store: red, green, blue, weight. */
    public static final int CHANNELS = 4;
    private static final int LOW = 24, HIGH = 230, MIN_SAMPLES = 50;
    private static final float FLOOR = 1e-4f, GHOST_TOLERANCE = 36f;
    private static final float[] LINEAR = new float[256], HAT = new float[256], LOW_PART = new float[256], HIGH_PART = new float[256];

    static {
        for(int i=0;i<256;i++) {
            LINEAR[i] = (float)ZoneMeter.toLinear(i/255.0);
            float low = Math.max(0f, Math.min(1f, (i-6)/34f)), high = Math.max(0f, Math.min(1f, (250-i)/40f));
            LOW_PART[i] = Math.max(0.03f, low*low*(3f-2f*low));
            HIGH_PART[i] = high*high*(3f-2f*high);
            HAT[i] = low*low*(3f-2f*low)*HIGH_PART[i];
        }
    }

    /** Low end of linearHat with a small floor, high end alone; for RAW values as share of white. */
    static float linearLow(float v) {
        float low = Math.max(0f, Math.min(1f, (v-0.0005f)/0.012f));
        return Math.max(0.03f, low*low*(3f-2f*low));
    }

    static float linearHigh(float v) {
        float high = Math.max(0f, Math.min(1f, (0.97f-v)/0.12f));
        return high*high*(3f-2f*high);
    }

    /** What is known about a series from small copies of its frames. */
    public static final class Plan {
        public int frames, width, height, reference, darkest, brightest;
        public float[][] gain;
        float[] exposure;
        int[] shiftX, shiftY;
        float[][] keep; // per frame, null for no limit
        public int[] fineX, fineY; // full resolution, set by setFine
        boolean[] fine;
        float[] lights; // where the reference is clipped around lights, small size; null when off
        public int unaligned; // frames whose fine alignment found no structure
        public int spots; // reflection spots left out
        /**
         * Frames of the brightest and of the darkest exposure. Nothing brighter exists to show the
         * shadows, so the brightest frames keep full weight down to black and are averaged, which
         * lowers the noise there. Equally the darkest frames keep their weight in clipped lights.
         * Before, a long series of equal dark frames left the shadows to a single frame.
         */
        boolean[] brightest_, darkest_;

        public boolean inBrightest(int frame) { return brightest_[frame]; }
        /** 8-bit value to linear: sRGB, or the camera curve learned from the series. */
        float[] linear = LINEAR;
        public boolean learnedCurve() { return linear != LINEAR; }
        /** 8-bit value to linear as used for this series. */
        public float[] linear() { return linear; }
        public boolean inDarkest(int frame) { return darkest_[frame]; }

        /** Largest exposure factor, the value of a pixel in the brightest frame is linear*maxExposure. */
        public float maxExposure() {
            float m = 0f;
            for(float e : exposure)
                m = Math.max(m, e);
            return m;
        }

        /** Offset at full resolution: the frame pixel (x+dx, y+dy) belongs to the result pixel (x, y). */
        /** Remaining fraction of a pixel per frame from the fine alignment, -0.5..0.5. */
        float[] fracX, fracY;

        public float fracX(int frame) { return fracX == null || !fine[frame] ? 0f : fracX[frame]; }
        public float fracY(int frame) { return fracY == null || !fine[frame] ? 0f : fracY[frame]; }

        /** With fractions of a pixel: the frame point (x+dx+fx, y+dy+fy) shows the reference point (x, y). */
        public void setFine(int frame, int dx, int dy, float fx, float fy, boolean found) {
            if( fracX == null ) {
                fracX = new float[frames];
                fracY = new float[frames];
            }
            fracX[frame] = Math.max(-0.5f, Math.min(0.5f, fx));
            fracY[frame] = Math.max(-0.5f, Math.min(0.5f, fy));
            setFine(frame, dx, dy, found);
        }

        public void setFine(int frame, int dx, int dy, boolean found) {
            fineX[frame] = dx;
            fineY[frame] = dy;
            fine[frame] = true;
            if( !found )
                unaligned++;
        }

        public int coarseX(int frame, int width) { return Math.round(shiftX[frame]*(float)width/this.width); }
        public int coarseY(int frame, int height) { return Math.round(shiftY[frame]*(float)height/this.height); }
        int dx(int frame, int width) { return fine[frame] ? fineX[frame] : coarseX(frame, width); }
        int dy(int frame, int height) { return fine[frame] ? fineY[frame] : coarseY(frame, height); }

        /** Average of the three channel factors, for comparing brightness. */
        public float gain(int frame) {
            float[] g = gain[frame];
            return (g[0]+g[1]+g[2])/3f;
        }
    }

    /** Mixes two ARGB pixels, share t of the second. */
    public static int lerp(int a, int b, float t) {
        int r = Math.round(((a>>16)&255) + t*(((b>>16)&255)-((a>>16)&255)));
        int g = Math.round(((a>>8)&255) + t*(((b>>8)&255)-((a>>8)&255)));
        int bl = Math.round((a&255) + t*((b&255)-(a&255)));
        return 0xFF000000|(r<<16)|(g<<8)|bl;
    }

    private static int[] luma(int[] argb) {
        int[] l = new int[argb.length];
        for(int i=0;i<l.length;i++) {
            int c = argb[i];
            l[i] = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
        }
        return l;
    }

    private static float median(float[] v, int n) {
        Arrays.sort(v, 0, n);
        return v[n/2];
    }

    /** Factors per channel that bring frame b onto frame a, measured where both show the tones well. */
    private static float[] ratio(int[] a, int[] b, int w, int h, int dx, int dy, double brightnessRatio) {
        return ratio(a, b, w, h, dx, dy, brightnessRatio, 0);
    }

    /**
     * @param known ratio from the camera's exposure time and ISO, 0 if unknown. With few usable
     *              tones, as in very dark scenes, it takes over; the colour balance still comes
     *              from the measurement when there is one.
     */
    private static float[] ratio(int[] a, int[] b, int w, int h, int dx, int dy, double brightnessRatio, double known) {
        float[][] v = new float[3][w*h];
        int n = 0, margin = Math.max(Math.abs(dx), Math.abs(dy))+1;
        for(int y=margin;y<h-margin;y++) {
            for(int x=margin;x<w-margin;x++) {
                int pa = a[y*w+x], pb = b[(y+dy)*w+x+dx];
                int ok = 1;
                for(int s=0;s<=16;s+=8) {
                    int va = (pa>>s)&255, vb = (pb>>s)&255;
                    if( va < LOW || va > HIGH || vb < LOW || vb > HIGH )
                        ok = 0;
                }
                if( ok == 0 )
                    continue;
                v[0][n] = LINEAR[(pa>>16)&255]/LINEAR[(pb>>16)&255];
                v[1][n] = LINEAR[(pa>>8)&255]/LINEAR[(pb>>8)&255];
                v[2][n] = LINEAR[pa&255]/LINEAR[pb&255];
                n++;
            }
        }
        if( n < MIN_SAMPLES ) {
            float r = (float)(known > 0 ? known : brightnessRatio);
            return new float[]{r, r, r};
        }
        float[] m = {median(v[0], n), median(v[1], n), median(v[2], n)};
        if( known > 0 ) {
            double trust = Math.max(0.0, Math.min(1.0, (n-200)/3000.0));
            double mean = Math.exp((Math.log(m[0])+Math.log(m[1])+Math.log(m[2]))/3);
            double level = Math.exp(trust*Math.log(mean) + (1-trust)*Math.log(known));
            for(int c=0;c<3;c++)
                m[c] = (float)(m[c]/mean*level);
        }
        return m;
    }

    private static float encoded(float linear) {
        float v = Math.max(0f, Math.min(1f, linear));
        return 255f*(v <= 0.0031308f ? 12.92f*v : 1.055f*(float)Math.pow(v, 1/2.4)-0.055f);
    }

    /**
     * Mask for a frame: 0 where it shows something else than the reference. The frame is first
     * brought to the exposure of the reference, so this also finds objects that the reference
     * shows only as black or white, where a plain comparison sees nothing.
     */
    private static float[] ghostMask(int[] ref, int[] frame, int w, int h, int dx, int dy, float gain) {
        float[] a = new float[w*h], b = new float[w*h];
        for(int i=0;i<a.length;i++) {
            a[i] = ref[i];
            b[i] = frame[i];
        }
        a = SuperHdr.box(a, w, h, 1);
        b = SuperHdr.box(b, w, h, 1);
        float[] hot = new float[w*h];
        for(int y=0;y<h;y++) {
            int fy = Math.max(0, Math.min(h-1, y+dy));
            for(int x=0;x<w;x++) {
                int fx = Math.max(0, Math.min(w-1, x+dx));
                float vf = b[fy*w+fx], vr = a[y*w+x];
                if( (gain > 1.4f && vf < 10f) || (gain < 0.7f && vf > 245f) )
                    continue; // the frame knows nothing about this tone
                float predicted = encoded(LINEAR[Math.min(255, (int)(vf+0.5f))]*gain);
                if( Math.abs(predicted-vr) > GHOST_TOLERANCE )
                    hot[y*w+x] = 1f;
            }
        }
        int block = Math.max(2, w/80);
        float[] dense = SuperHdr.box(hot, w, h, block);
        for(int i=0;i<dense.length;i++)
            dense[i] = dense[i] > 0.5f ? 1f : 0f; // single points are noise
        float[] grown = SuperHdr.box(dense, w, h, block*2);
        for(int i=0;i<grown.length;i++)
            grown[i] = 1f-Math.min(1f, grown[i]*4f);
        return grown;
    }

    public static Plan plan(List<int[]> small, int w, int h, boolean reduceGhosts) {
        return plan(small, w, h, reduceGhosts, false);
    }

    /**
     * Area around clipped lights in the reference, soft edged. The dark frames take over there, so
     * glow and star rays stay as small as in the darkest frame.
     */
    private static float[] lightMask(int[] ref, int w, int h) {
        float[] on = new float[w*h];
        int count = 0;
        for(int i=0;i<on.length;i++) {
            int c = ref[i];
            int top = Math.max((c>>16)&255, Math.max((c>>8)&255, c&255));
            if( top >= 250 ) {
                on[i] = 1f;
                count++;
            }
        }
        if( count == 0 || count > on.length/3 )
            return null; // nothing to calm, or a bright sky rather than lights
        float[] grown = SuperHdr.box(on, w, h, Math.max(2, w/70));
        for(int i=0;i<grown.length;i++)
            grown[i] = Math.min(1f, grown[i]*6f);
        return SuperHdr.box(grown, w, h, Math.max(1, w/160));
    }

    /** Coarse shifts from the control points, relative to the reference frame of the analysis. */
    static void applyTracked(List<FrameAnalysis.Frame> frames, float[] tracked) {
        int ref = -1;
        for(FrameAnalysis.Frame f : frames)
            if( f.reference )
                ref = f.index;
        if( ref < 0 || Float.isNaN(tracked[ref*2]) )
            return;
        for(FrameAnalysis.Frame f : frames) {
            float x = tracked[f.index*2], y = tracked[f.index*2+1];
            if( Float.isNaN(x) || Float.isNaN(y) )
                continue;
            f.shiftX = Math.round(x - tracked[ref*2]);
            f.shiftY = Math.round(y - tracked[ref*2+1]);
        }
    }

    /** @param small ARGB copies of the chosen frames, all w by h */
    public static Plan plan(List<int[]> small, int w, int h, boolean reduceGhosts, boolean calmLights) {
        return plan(small, w, h, reduceGhosts, calmLights, null);
    }

    /**
     * @param known exposure of each frame as time times ISO, from the camera, or null. Used where
     *              too few tones can be compared, which happens in very dark scenes.
     */
    public static Plan plan(List<int[]> small, int w, int h, boolean reduceGhosts, boolean calmLights, double[] known) {
        return plan(small, w, h, reduceGhosts, calmLights, known, null);
    }

    /**
     * @param tracked shifts measured by the night control points, x and y per frame in pixels of
     *                the small copies, NaN where unknown, or null. Where known they replace the
     *                coarse alignment, which finds little in very dark frames; the fine alignment
     *                then works from there at full size.
     */
    public static Plan plan(List<int[]> small, int w, int h, boolean reduceGhosts, boolean calmLights, double[] known, float[] tracked) {
        int n = small.size();
        List<int[]> lumas = new ArrayList<>();
        for(int[] p : small)
            lumas.add(luma(p));
        List<FrameAnalysis.Frame> frames = FrameAnalysis.analyze(lumas, w, h);
        if( tracked != null && tracked.length >= 2*n )
            applyTracked(frames, tracked);
        Integer[] order = new Integer[n];
        for(int i=0;i<n;i++)
            order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(frames.get(a).brightness, frames.get(b).brightness));
        Plan p = new Plan();
        p.frames = n;
        p.width = w;
        p.height = h;
        p.reference = order[n/2];
        p.darkest = order[0];
        p.brightest = order[n-1];
        p.shiftX = new int[n];
        p.shiftY = new int[n];
        p.gain = new float[n][];
        p.exposure = new float[n];
        p.keep = new float[n][];
        p.fineX = new int[n];
        p.fineY = new int[n];
        p.fine = new boolean[n];
        for(int i=0;i<n;i++) {
            p.shiftX[i] = frames.get(i).shiftX;
            p.shiftY[i] = frames.get(i).shiftY;
        }
        p.gain[p.reference] = new float[]{1f, 1f, 1f};
        // with known exposures the camera's own tone curve is learned; then the steps are exact
        float[] curve = known != null ? ResponseCurve.learn(small, w, h, p.shiftX, p.shiftY, known) : null;
        if( curve != null ) {
            p.linear = curve;
            for(int i=0;i<n;i++) {
                float k = (float)(known[p.reference]/known[i]);
                p.gain[i] = new float[]{k, k, k};
            }
        }
        else for(int step : new int[]{1, -1}) {
            for(int k=n/2+step;k>=0 && k<n;k+=step) {
                int near = order[k-step], far = order[k];
                double bright = Math.max(frames.get(near).brightness, 1.0)/Math.max(frames.get(far).brightness, 1.0);
                double camera = known != null && known[near] > 0 && known[far] > 0 ? known[near]/known[far] : 0;
                float[] r = ratio(small.get(near), small.get(far), w, h, p.shiftX[far]-p.shiftX[near], p.shiftY[far]-p.shiftY[near], Math.pow(bright, 2.2), camera);
                float[] g = p.gain[near];
                p.gain[far] = new float[]{g[0]*r[0], g[1]*r[1], g[2]*r[2]};
            }
        }
        if( calmLights && n > 1 && p.darkest != p.reference )
            p.lights = lightMask(small.get(p.reference), w, h);
        for(int i=0;i<n;i++) {
            float[] g = p.gain[i];
            p.exposure[i] = 3f/Math.max(1e-4f, g[0]+g[1]+g[2]);
        }
        float most = 0f, least = Float.MAX_VALUE;
        for(float e : p.exposure) {
            most = Math.max(most, e);
            least = Math.min(least, e);
        }
        p.brightest_ = new boolean[n];
        p.darkest_ = new boolean[n];
        for(int i=0;i<n;i++) {
            p.brightest_[i] = p.exposure[i] >= most/1.4f;
            p.darkest_[i] = p.exposure[i] <= least*1.4f;
        }
        for(int i=0;i<n;i++) {
            float[] g = p.gain[i];
            if( reduceGhosts && i != p.reference )
                p.keep[i] = ghostMask(lumas.get(p.reference), lumas.get(i), w, h, p.shiftX[i], p.shiftY[i], (g[0]+g[1]+g[2])/3f);
        }
        return p;
    }

    /** Collects the frames in a store of width*height*CHANNELS floats, which must start at zero. */
    public static final class Accumulator {
        private final Plan plan;
        public final int width, height;
        private final FloatBuffer store;

        public Accumulator(Plan plan, int width, int height, FloatBuffer store) {
            this.plan = plan;
            this.width = width;
            this.height = height;
            this.store = store;
        }

        /** Row of the frame that belongs to row y of the result. */
        /** Second source row for alignment finer than a pixel, and its share; share 0 means none. */
        public int sourceRow2(int frame, int y) {
            float fy = plan.fracY(frame);
            return Math.max(0, Math.min(height-1, sourceRow(frame, y) + (fy < 0 ? -1 : 1)));
        }

        public float rowShare(int frame) {
            float a = Math.abs(plan.fracY(frame));
            return a < 0.05f ? 0f : a;
        }

        public int sourceRow(int frame, int y) {
            return Math.max(0, Math.min(height-1, y + plan.dy(frame, height)));
        }

        /** One worker per thread, each thread on its own rows. */
        public final class Worker {
            private final FloatBuffer own = store.duplicate();
            private final float[] sum = new float[width*CHANNELS], keep = new float[width], light = new float[width];

            private void keepRow(float[] mask, int y) {
                keepRow(mask, y, keep);
            }

            private void keepRow(float[] mask, int y, float[] keep) {
                int gw = plan.width, gh = plan.height;
                float gy = height > 1 ? y*(gh-1f)/(height-1f) : 0f;
                int y0 = (int)gy, y1 = Math.min(gh-1, y0+1);
                float fy = gy-y0;
                for(int x=0;x<width;x++) {
                    float gx = width > 1 ? x*(gw-1f)/(width-1f) : 0f;
                    int x0 = (int)gx, x1 = Math.min(gw-1, x0+1);
                    float fx = gx-x0;
                    float top = mask[y0*gw+x0] + (mask[y0*gw+x1]-mask[y0*gw+x0])*fx;
                    float low = mask[y1*gw+x0] + (mask[y1*gw+x1]-mask[y1*gw+x0])*fx;
                    keep[x] = top + (low-top)*fy;
                }
            }

            /** Adds source row sourceRow(frame, y) of a frame to row y. */
            public void add(int frame, int[] row, int y) {
                add(frame, row, y, null);
            }

            /**
             * @param robust weight per pixel of this row from the check against the reference
             *               (Robust), or null; also 0 where an aligned frame has no pixels
             */
            public void add(int frame, int[] row, int y, float[] robust) {
                float[] mask = plan.keep[frame], g = plan.gain[frame];
                if( mask != null )
                    keepRow(mask, y);
                if( plan.lights != null )
                    keepRow(plan.lights, y, light);
                float exposure = plan.exposure[frame];
                boolean brightest = plan.brightest_[frame], darkest = plan.darkest_[frame];
                int dx = plan.dx(frame, width);
                float fx = plan.fracX(frame), fa = Math.abs(fx);
                int fs = fx < 0 ? -1 : 1;
                if( fa < 0.05f )
                    fx = 0f;
                int at = y*width*CHANNELS;
                own.position(at);
                own.get(sum);
                for(int x=0;x<width;x++) {
                    int p = row[Math.max(0, Math.min(width-1, x+dx))];
                    if( fx != 0f ) // part of the neighbouring pixel, for alignment finer than a pixel
                        p = lerp(p, row[Math.max(0, Math.min(width-1, x+dx+fs))], fa);
                    int r = (p>>16)&255, gr = (p>>8)&255, b = p&255;
                    int top = Math.max(r, Math.max(gr, b));
                    float w = (brightest ? 1f : LOW_PART[top])*(darkest ? 1f : HIGH_PART[top])*exposure;
                    if( mask != null )
                        w *= keep[x];
                    if( plan.lights != null )
                        w = darkest ? w + light[x]*exposure*8f*HAT[Math.min(top, 200)] : w*(1f-light[x]);
                    if( w < FLOOR*exposure && (brightest || darkest) )
                        w = FLOOR*exposure; // something must remain where a moved object masked everything
                    if( robust != null )
                        w *= robust[x];
                    int i = x*CHANNELS;
                    float[] lin = plan.linear;
                    sum[i] += w*lin[r]*g[0];
                    sum[i+1] += w*lin[gr]*g[1];
                    sum[i+2] += w*lin[b]*g[2];
                    sum[i+3] += w;
                }
                own.position(at);
                own.put(sum);
            }

            /**
             * Adds a row of linear colours, three per pixel, for example from a RAW frame. level holds
             * the highest raw value per pixel as a share of the white level, so clipping is known.
             */
            public void addLinear(int frame, float[] rgb, float[] level, int y) {
                addLinear(frame, rgb, level, y, null);
            }

            public void addLinear(int frame, float[] rgb, float[] level, int y, float[] robust) {
                float[] mask = plan.keep[frame], g = plan.gain[frame];
                if( mask != null )
                    keepRow(mask, y);
                if( plan.lights != null )
                    keepRow(plan.lights, y, light);
                float exposure = plan.exposure[frame];
                boolean brightest = plan.brightest_[frame], darkest = plan.darkest_[frame];
                int dx = plan.dx(frame, width);
                float fx = plan.fracX(frame), fa = Math.abs(fx);
                int fs = fx < 0 ? -1 : 1;
                if( fa < 0.05f )
                    fx = 0f;
                int at = y*width*CHANNELS;
                own.position(at);
                own.get(sum);
                for(int x=0;x<width;x++) {
                    int sx = Math.max(0, Math.min(width-1, x+dx));
                    int sx2 = Math.max(0, Math.min(width-1, x+dx+fs));
                    float v = fx == 0f ? level[sx] : level[sx] + fa*(level[sx2]-level[sx]);
                    float w = (brightest ? 1f : linearLow(v))*(darkest ? 1f : linearHigh(v))*exposure;
                    if( mask != null )
                        w *= keep[x];
                    if( plan.lights != null )
                        w = darkest ? w + light[x]*exposure*8f*linearHat(Math.min(v, 0.5f)) : w*(1f-light[x]);
                    if( w < FLOOR*exposure && (brightest || darkest) )
                        w = FLOOR*exposure;
                    if( robust != null )
                        w *= robust[x];
                    int i = x*CHANNELS;
                    float cr = rgb[sx*3], cg = rgb[sx*3+1], cb = rgb[sx*3+2];
                    if( fx != 0f ) {
                        cr += fa*(rgb[sx2*3]-cr);
                        cg += fa*(rgb[sx2*3+1]-cg);
                        cb += fa*(rgb[sx2*3+2]-cb);
                    }
                    sum[i] += w*cr*g[0];
                    sum[i+1] += w*cg*g[1];
                    sum[i+2] += w*cb*g[2];
                    sum[i+3] += w;
                }
                own.position(at);
                own.put(sum);
            }

            /** Turns the sums of a row into linear colours. Call once after all frames. */
            public void finishRow(int y) {
                int at = y*width*CHANNELS;
                own.position(at);
                own.get(sum);
                for(int x=0;x<width;x++) {
                    int i = x*CHANNELS;
                    float w = sum[i+3];
                    if( w > 0f ) {
                        sum[i] /= w;
                        sum[i+1] /= w;
                        sum[i+2] /= w;
                    }
                    sum[i+3] = 1f;
                }
                own.position(at);
                own.put(sum);
            }

            /** Reads a finished row as red, green, blue triples. */
            public void read(int y, float[] rgb) {
                own.position(y*width*CHANNELS);
                own.get(sum);
                for(int x=0;x<width;x++) {
                    rgb[x*3] = sum[x*CHANNELS];
                    rgb[x*3+1] = sum[x*CHANNELS+1];
                    rgb[x*3+2] = sum[x*CHANNELS+2];
                }
            }
        }

        public Worker worker() {
            return new Worker();
        }

        /** Finished picture as w by h red, green, blue triples, for statistics and base layers. */
        public float[] small(int w, int h) {
            float[] r = new float[w*h*3];
            FloatBuffer own = store.duplicate();
            for(int y=0;y<h;y++) {
                int sy = h > 1 ? y*(height-1)/(h-1) : 0;
                for(int x=0;x<w;x++) {
                    int sx = w > 1 ? x*(width-1)/(w-1) : 0;
                    int at = (sy*width+sx)*CHANNELS, to = (y*w+x)*3;
                    r[to] = own.get(at);
                    r[to+1] = own.get(at+1);
                    r[to+2] = own.get(at+2);
                }
            }
            return r;
        }
    }
}
