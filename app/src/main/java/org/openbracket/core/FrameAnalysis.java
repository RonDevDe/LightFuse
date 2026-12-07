/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Compares the frames of a series on small brightness images: how far each frame is shifted, how
 * sharp it is and how much differs after alignment. Works across exposures.
 */
public final class FrameAnalysis {
    private FrameAnalysis() { }

    public static final class Frame {
        public int index;
        public double brightness; // median, 0..255
        public int group; // frames with about the same exposure share a group, 0 is the darkest
        public int shiftX, shiftY; // pixels of the analysis image, relative to the reference frame
        public double shiftPercent; // shift as a share of the image width
        public double sharpness; // 0..100, relative to the sharpest frame of the group
        public double difference; // percent of pixels that still differ from the reference
        public boolean reference; // the frame all others are aligned to
        /** Shift and red areas mean something: false when this frame or the reference is nearly black. */
        public boolean measurable = true;
    }

    private static final int MAX_LEVEL_SHIFT = 2, LEVELS = 3;
    private static final int CLIP_LOW = 8, CLIP_HIGH = 247, NOISE_FLOOR = 20;

    static int median(int[] luma) {
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        int half = luma.length/2, sum = 0;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum > half )
                return i;
        }
        return 255;
    }

    /**
     * Threshold of the bitmaps for alignment: the median, or in dark frames a high percentile, so
     * the lit parts such as lamps, windows and bright trunks make the pattern instead of noise.
     * Both frames use the same rule, so different exposures still match.
     */
    static int threshold(int[] luma, boolean dark) {
        int med = median(luma);
        if( !dark )
            return med;
        int[] hist = new int[256];
        for(int v : luma)
            hist[Math.max(0, Math.min(255, v))]++;
        int want = (int)(luma.length*0.93), sum = 0;
        for(int i=0;i<256;i++) {
            sum += hist[i];
            if( sum > want )
                return Math.max(med, i);
        }
        return med;
    }

    private static int[] half(int[] a, int w, int h) {
        int nw = w/2, nh = h/2;
        int[] r = new int[nw*nh];
        for(int y=0;y<nh;y++) {
            for(int x=0;x<nw;x++) {
                int i = 2*y*w+2*x;
                r[y*nw+x] = (a[i]+a[i+1]+a[i+w]+a[i+w+1])/4;
            }
        }
        return r;
    }

    /** Cost of a shift between two median threshold images, so differing exposures still compare. */
    private static double cost(int[] a, int[] b, int w, int h, int medA, int medB, int dx, int dy) {
        int margin = Math.max(Math.abs(dx), Math.abs(dy))+1;
        long bad = 0, n = 0;
        for(int y=margin;y<h-margin;y++) {
            for(int x=margin;x<w-margin;x++) {
                int va = a[y*w+x], vb = b[(y+dy)*w+x+dx];
                if( Math.abs(va-medA) < 4 || Math.abs(vb-medB) < 4 )
                    continue;
                if( (va > medA) != (vb > medB) )
                    bad++;
                n++;
            }
        }
        return n == 0 ? Double.MAX_VALUE : (double)bad/n;
    }

    /** Offset that moves "other" onto "reference", found coarse to fine. */
    public static int[] align(int[] reference, int[] other, int w, int h) {
        int levels = LEVELS;
        while( levels > 1 && (w>>(levels-1)) < 32 )
            levels--;
        int[][] ra = new int[levels][], ob = new int[levels][];
        int[] ws = new int[levels], hs = new int[levels];
        ra[0] = reference; ob[0] = other; ws[0] = w; hs[0] = h;
        for(int l=1;l<levels;l++) {
            ra[l] = half(ra[l-1], ws[l-1], hs[l-1]);
            ob[l] = half(ob[l-1], ws[l-1], hs[l-1]);
            ws[l] = ws[l-1]/2;
            hs[l] = hs[l-1]/2;
        }
        int dx = 0, dy = 0;
        for(int l=levels-1;l>=0;l--) {
            dx *= 2;
            dy *= 2;
            boolean dark = Math.min(median(ra[l]), median(ob[l])) < 24;
            int medA = threshold(ra[l], dark), medB = threshold(ob[l], dark);
            double best = Double.MAX_VALUE;
            int bx = dx, by = dy;
            for(int j=-MAX_LEVEL_SHIFT;j<=MAX_LEVEL_SHIFT;j++) {
                for(int i=-MAX_LEVEL_SHIFT;i<=MAX_LEVEL_SHIFT;i++) {
                    double c = cost(ra[l], ob[l], ws[l], hs[l], medA, medB, dx+i, dy+j);
                    if( c < best-1e-9 || (Math.abs(c-best) <= 1e-9 && Math.abs(dx+i)+Math.abs(dy+j) < Math.abs(bx)+Math.abs(by)) ) {
                        best = c;
                        bx = dx+i;
                        by = dy+j;
                    }
                }
            }
            dx = bx;
            dy = by;
        }
        return new int[]{dx, dy};
    }

    /**
     * Sharpness from the strongest edges at half size: the mean of the top 1 % of gradients.
     * Shaking spreads the edges of lamps and contours, so they get weaker. Noise is halved by the
     * reduction and hardly reaches the strongest edges, so dark frames are no longer judged by
     * their noise. Only frames of one exposure are compared with each other.
     */
    static double edgeSharpness(int[] luma, int w, int h) {
        if( w < 8 || h < 8 )
            return 0.0;
        int[] a = half(luma, w, h);
        int hw = w/2, hh = h/2;
        int[] hist = new int[1021];
        int n = 0;
        for(int y=1;y<hh-1;y++) {
            for(int x=1;x<hw-1;x++) {
                int i = y*hw+x;
                int g = Math.abs(a[i+1]-a[i-1]) + Math.abs(a[i+hw]-a[i-hw]);
                hist[Math.min(1020, g)]++;
                n++;
            }
        }
        int want = Math.max(1, n/100), got = 0;
        double sum = 0;
        for(int g=1020;g>=0 && got<want;g--) {
            int take = Math.min(hist[g], want-got);
            sum += (double)take*g;
            got += take;
        }
        return sum/Math.max(1, got);
    }

    /**
     * Tone curve from "other" to "reference". For each brightness of the reference the median of
     * what the other frame shows there: fits any camera curve, and a moved object is a minority
     * in every brightness step, so it does not bend the curve. Beyond the known range the curve
     * continues at slope 1, so tones only the moved object has stay visible as differences.
     */
    static int[] toneCurve(int[] ref, int[] other, int w, int h, int dx, int dy) {
        int[][] hist = new int[256][256];
        int[] count = new int[256];
        int margin = Math.max(Math.abs(dx), Math.abs(dy))+1;
        for(int y=margin;y<h-margin;y++) {
            for(int x=margin;x<w-margin;x++) {
                int r = ref[y*w+x];
                hist[r][other[(y+dy)*w+x+dx]]++;
                count[r]++;
            }
        }
        int[] forward = new int[256];
        java.util.Arrays.fill(forward, -1);
        int floor = 0;
        for(int r=0;r<256;r++) {
            if( count[r] < 3 )
                continue;
            int half = count[r]/2, sum = 0;
            for(int o=0;o<256;o++) {
                sum += hist[r][o];
                if( sum > half ) {
                    floor = Math.max(floor, o); // the true curve only rises
                    forward[r] = floor;
                    break;
                }
            }
        }
        int[] curve = new int[256];
        java.util.Arrays.fill(curve, -1);
        int firstR = -1, firstO = -1, lastR = -1, lastO = -1;
        for(int r=0;r<256;r++) {
            int o = forward[r];
            if( o < 0 )
                continue;
            if( firstR < 0 ) {
                firstR = r;
                firstO = o;
            }
            else {
                for(int v=lastO+1;v<o;v++)
                    curve[v] = lastR+(r-lastR)*(v-lastO)/(o-lastO);
            }
            if( curve[o] < 0 )
                curve[o] = r;
            lastR = r;
            lastO = o;
        }
        if( firstR < 0 ) {
            for(int v=0;v<256;v++)
                curve[v] = v;
            return curve;
        }
        for(int v=firstO-1;v>=0;v--)
            curve[v] = Math.max(0, firstR-(firstO-v));
        for(int v=lastO+1;v<256;v++)
            curve[v] = Math.min(255, lastR+(v-lastO));
        return curve;
    }

    private static int[] blur(int[] a, int w, int h) {
        int[] r = a.clone();
        for(int y=1;y<h-1;y++) {
            for(int x=1;x<w-1;x++) {
                int s = 0;
                for(int j=-1;j<=1;j++)
                    for(int i=-1;i<=1;i++)
                        s += a[(y+j)*w+x+i];
                r[y*w+x] = s/9;
            }
        }
        return r;
    }

    /**
     * Marks what really changed between two aligned frames, 0..255. Small shifts at edges, noise
     * and the coarse tones of a dark frame are not marked, and single points are dropped: a block
     * counts only when a good part of it differs.
     */
    public static int[] heat(int[] ref, int[] other, int w, int h, int dx, int dy) {
        int[] curve = toneCurve(ref, other, w, h, dx, dy);
        int[] a = blur(ref, w, h), b = blur(other, w, h);
        int[] raw = new int[w*h];
        int margin = Math.max(Math.abs(dx), Math.abs(dy))+2;
        int[] hist = new int[256];
        int samples = 0;
        for(int y=margin;y<h-margin;y++) {
            for(int x=margin;x<w-margin;x++) {
                int va = a[y*w+x], vb = b[(y+dy)*w+x+dx];
                if( va < CLIP_LOW || va > CLIP_HIGH || vb < CLIP_LOW || vb > CLIP_HIGH )
                    continue;
                int best = 255;
                for(int j=-1;j<=1;j++) {
                    for(int i=-1;i<=1;i++) {
                        int o = b[(y+dy+j)*w+x+dx+i];
                        int steep = curve[Math.min(255, o+3)]-curve[Math.max(0, o-3)];
                        best = Math.min(best, Math.max(0, Math.abs(va-curve[o])-steep));
                    }
                }
                raw[y*w+x] = best;
                hist[best]++;
                samples++;
            }
        }
        int limit = NOISE_FLOOR;
        if( samples > 0 ) {
            int sum = 0;
            for(int v=0;v<256;v++) {
                sum += hist[v];
                if( sum*2 >= samples ) {
                    limit = Math.max(NOISE_FLOOR, 6*v);
                    break;
                }
            }
        }
        int[] r = new int[w*h];
        int size = Math.max(4, w/40);
        for(int by=0;by<h;by+=size) {
            for(int bx=0;bx<w;bx+=size) {
                int over = 0, total = 0;
                for(int y=by;y<Math.min(h, by+size);y++) {
                    for(int x=bx;x<Math.min(w, bx+size);x++) {
                        total++;
                        if( raw[y*w+x] > limit )
                            over++;
                    }
                }
                if( over*2 < total )
                    continue;
                for(int y=by;y<Math.min(h, by+size);y++) {
                    for(int x=bx;x<Math.min(w, bx+size);x++) {
                        if( raw[y*w+x] > limit )
                            r[y*w+x] = Math.min(255, 110+(raw[y*w+x]-limit)*4);
                    }
                }
            }
        }
        return r;
    }

    /** Percent of the picture that really differs. */
    static double difference(int[] ref, int[] other, int w, int h, int dx, int dy) {
        int[] m = heat(ref, other, w, h, dx, dy);
        long bad = 0;
        for(int v : m) {
            if( v > 0 )
                bad++;
        }
        return 100.0*bad/m.length;
    }

    /** Frames in series order. The frame with the middle brightness is the reference. */
    public static List<Frame> analyze(List<int[]> lumas, int w, int h) {
        int n = lumas.size();
        List<Frame> frames = new ArrayList<>();
        double[] raw = new double[n];
        Integer[] order = new Integer[n];
        for(int i=0;i<n;i++) {
            Frame f = new Frame();
            f.index = i;
            f.brightness = median(lumas.get(i));
            frames.add(f);
            order[i] = i;
            raw[i] = edgeSharpness(lumas.get(i), w, h);
        }
        final List<Frame> fs = frames;
        Arrays.sort(order, (a, b) -> Double.compare(fs.get(a).brightness, fs.get(b).brightness));
        int group = 0;
        for(int i=0;i<n;i++) {
            Frame f = frames.get(order[i]);
            if( i > 0 ) {
                double prev = Math.max(frames.get(order[i-1]).brightness, 1.0);
                if( f.brightness/prev > 1.18 )
                    group++;
            }
            f.group = group;
        }
        for(int g=0;g<=group;g++) {
            double best = 0;
            for(Frame f : frames) {
                if( f.group == g )
                    best = Math.max(best, raw[f.index]);
            }
            for(Frame f : frames) {
                if( f.group == g )
                    f.sharpness = best <= 0 ? 100.0 : 100.0*raw[f.index]/best;
            }
        }
        int refIndex = order[n/2];
        for(Frame f : frames) {
            f.reference = f.index == refIndex;
            if( f.index == refIndex )
                continue;
            int[] s = align(lumas.get(refIndex), lumas.get(f.index), w, h);
            f.shiftX = s[0];
            f.shiftY = s[1];
            f.shiftPercent = 100.0*Math.hypot(s[0], s[1])/w;
            f.difference = difference(lumas.get(refIndex), lumas.get(f.index), w, h, s[0], s[1]);
            f.measurable = f.brightness >= MEASURABLE && frames.get(refIndex).brightness >= MEASURABLE;
        }
        return frames;
    }

    private static double score(Frame f) {
        return f.sharpness - 8.0*f.shiftPercent - 1.5*f.difference;
    }

    /** The best frame of every exposure group. */
    public static boolean[] recommend(List<Frame> frames) {
        boolean[] on = new boolean[frames.size()];
        int groups = 0;
        for(Frame f : frames)
            groups = Math.max(groups, f.group+1);
        for(int g=0;g<groups;g++) {
            Frame best = null;
            for(Frame f : frames) {
                if( f.group == g && (best == null || score(f) > score(best)) )
                    best = f;
            }
            if( best != null )
                on[best.index] = true;
        }
        return on;
    }

    /** For a merger that averages frames: everything except clearly weaker frames of a group. */
    public static boolean[] recommendAll(List<Frame> frames) {
        boolean[] on = recommend(frames);
        for(Frame f : frames) {
            for(Frame best : frames) {
                if( on[best.index] && best.group == f.group && best.index != f.index && score(f) >= score(best)-15.0 )
                    on[f.index] = true;
            }
        }
        return on;
    }

    /** Assessment over the chosen frames: 0 calm, 1 slight, 2 strong movement. */
    public static int movementLevel(List<Frame> frames, boolean[] chosen) {
        double shift = 0, diff = 0;
        for(Frame f : frames) {
            if( chosen[f.index] ) {
                shift = Math.max(shift, f.shiftPercent);
                diff = Math.max(diff, f.difference);
            }
        }
        if( shift > 2.5 || diff > 8.0 )
            return 2;
        return shift > 0.8 || diff > 2.0 ? 1 : 0;
    }

    /** Why autoSelect left frames out. */
    public static final class Selection {
        public boolean[] on;
        public int byDifference, byBlur, byMotion;
    }

    /**
     * Automatic frame choice from what the review shows: the red difference areas (the larger,
     * the worse), the sharpness within the same exposure and, for night series, the movement the
     * control points measured at the moment of release. A frame is left out when its difference
     * area is above 3 % and more than twice the median of the series, when it reaches less than
     * 70 % of the sharpest frame of its exposure, or when the points were red. Each exposure
     * keeps at least its best frame.
     * @param motion movement per frame from the night log, or null; red from 1.2 preview pixels
     */
    /** Median brightness below which a frame holds too little to compare shapes. */
    public static final double MEASURABLE = 4.0;

    public static Selection autoSelect(List<Frame> frames, float[] motion) {
        int n = frames.size();
        Selection s = new Selection();
        s.on = new boolean[n];
        double[] diffs = new double[n];
        int k = 0;
        for(Frame f : frames)
            if( !f.reference && f.measurable )
                diffs[k++] = f.difference;
        double[] sorted = java.util.Arrays.copyOf(diffs, k);
        java.util.Arrays.sort(sorted);
        double median = k == 0 ? 0 : sorted[k/2];
        double limit = Math.max(3.0, 2.0*median);
        int groups = 0;
        for(Frame f : frames)
            groups = Math.max(groups, f.group+1);
        double[] bestSharp = new double[groups];
        for(Frame f : frames)
            bestSharp[f.group] = Math.max(bestSharp[f.group], f.sharpness);
        for(Frame f : frames) {
            boolean keep = true;
            if( !f.reference && f.measurable && f.difference > limit ) {
                keep = false;
                s.byDifference++;
            }
            else if( f.sharpness < 0.7*bestSharp[f.group] ) {
                keep = false;
                s.byBlur++;
            }
            else if( motion != null && f.index < motion.length && !Float.isNaN(motion[f.index]) && motion[f.index] >= 1.2f ) {
                keep = false;
                s.byMotion++;
            }
            s.on[f.index] = keep || f.reference;
        }
        // each exposure keeps its best frame
        for(int g=0;g<groups;g++) {
            Frame best = null;
            boolean any = false;
            for(Frame f : frames)
                if( f.group == g ) {
                    any |= s.on[f.index];
                    if( best == null || score(f) > score(best) )
                        best = f;
                }
            if( !any && best != null )
                s.on[best.index] = true;
        }
        return s;
    }
}
