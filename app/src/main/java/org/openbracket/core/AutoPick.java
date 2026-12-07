/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Chooses among results of one series by holding each against the normal frame, as asked for in
 * the tests: as close to the normal frame as possible in shapes and edges (no ghosts, no shake,
 * nothing invented), but clearly brighter and with more real detail in the dark areas.
 *
 * All measures work on the brightness of small copies (about 320 pixels wide) of equal size.
 */
public final class AutoPick {
    private AutoPick() { }

    public static final class Score {
        public double similarity; // 0..1, correlation of edges with the normal frame
        public double brightness; // mean brightness 0..255
        public double gainEv; // brightness compared with the normal frame, in EV of the display values
        public double shadowDetail; // detail in the areas that are dark in the normal frame, noise taken off
        public double noise; // fine grain in those areas
        public double total;
        public boolean excluded; // too far from the normal frame
    }

    static int[] luma(int[] argb) {
        int[] l = new int[argb.length];
        for(int i=0;i<l.length;i++) {
            int c = argb[i];
            l[i] = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
        }
        return l;
    }

    private static float[] half(int[] a, int w, int h) {
        int nw = w/2, nh = h/2;
        float[] r = new float[nw*nh];
        for(int y=0;y<nh;y++)
            for(int x=0;x<nw;x++) {
                int i = 2*y*w+2*x;
                r[y*nw+x] = (a[i]+a[i+1]+a[i+w]+a[i+w+1])/4f;
            }
        return r;
    }

    /** Edge strength at half size on log brightness, so different tone curves still compare. */
    private static float[] edges(int[] luma, int w, int h) {
        float[] a = half(luma, w, h);
        int hw = w/2, hh = h/2;
        for(int i=0;i<a.length;i++)
            a[i] = (float)Math.log(4.0 + a[i]);
        float[] g = new float[hw*hh];
        for(int y=1;y<hh-1;y++)
            for(int x=1;x<hw-1;x++) {
                int i = y*hw+x;
                g[i] = Math.abs(a[i+1]-a[i-1]) + Math.abs(a[i+hw]-a[i-hw]);
            }
        return g;
    }

    private static int[] toInt(float[] a) {
        int[] r = new int[a.length];
        for(int i=0;i<a.length;i++)
            r[i] = Math.round(a[i]);
        return r;
    }

    /** Mean of the strongest 1 % of the values. */
    private static double top(float[] a) {
        float[] c = a.clone();
        java.util.Arrays.sort(c);
        int n = Math.max(1, c.length/100);
        double s = 0;
        for(int i=c.length-n;i<c.length;i++)
            s += c[i];
        return s/n;
    }

    private static double correlation(float[] a, float[] b, boolean[] use) {
        double sa = 0, sb = 0, n = 0;
        for(int i=0;i<a.length;i++)
            if( use[i] ) {
                sa += a[i];
                sb += b[i];
                n++;
            }
        if( n < 16 )
            return 0;
        double ma = sa/n, mb = sb/n, ab = 0, aa = 0, bb = 0;
        for(int i=0;i<a.length;i++)
            if( use[i] ) {
                double da = a[i]-ma, db = b[i]-mb;
                ab += da*db;
                aa += da*da;
                bb += db*db;
            }
        return aa <= 0 || bb <= 0 ? 0 : ab/Math.sqrt(aa*bb);
    }

    /**
     * @param normal ARGB of the normal frame
     * @param result ARGB of a result, same size
     */
    public static Score score(int[] normal, int[] result, int w, int h) {
        int[] ln = luma(normal), lr = luma(result);
        Score s = new Score();
        int hw = w/2, hh = h/2;
        float[] en = edges(ln, w, h), er = edges(lr, w, h);
        // shapes count where the normal frame shows something; pure black noise does not
        float[] hn = half(ln, w, h);
        boolean[] lit = new boolean[hw*hh];
        for(int i=0;i<lit.length;i++)
            lit[i] = hn[i] >= 12f && hn[i] <= 250f;
        // shapes at a quarter of the size: ghosts and double edges show, noise mostly not
        float[] qn = edges(toInt(half(ln, w, h)), hw, hh), qr = edges(toInt(half(lr, w, h)), hw, hh);
        // only where the normal frame shows clear shapes (its strongest 15 % of edges): those must
        // be there in the result too, at the same place. Areas that are black noise in the
        // normal frame cannot be compared and are left to the brightness and detail measures.
        float[] sorted = qn.clone();
        java.util.Arrays.sort(sorted);
        float strong = sorted[(int)(sorted.length*0.85)];
        boolean[] qlit = new boolean[qn.length];
        for(int i=0;i<qlit.length;i++)
            qlit[i] = qn[i] >= strong && qn[i] > 0f;
        double shape = Math.max(0, correlation(qn, qr, qlit));
        // shake and blur: the strongest edges of the result against those of the normal frame
        double crisp = Math.min(1.0, top(er)/Math.max(1e-6, top(en)));
        s.similarity = shape*(0.6 + 0.4*crisp);
        double sum = 0, sumN = 0;
        for(int i=0;i<lr.length;i++) {
            sum += lr[i];
            sumN += ln[i];
        }
        s.brightness = sum/lr.length;
        double meanN = Math.max(1.0, sumN/ln.length);
        s.gainEv = Math.log(Math.max(1.0, s.brightness)/meanN)/Math.log(2.0);
        // dark areas of the normal frame: the darkest 40 %
        int[] hist = new int[256];
        for(float v : hn)
            hist[Math.min(255, (int)v)]++;
        int limit = 0, count = 0;
        while( limit < 255 && count + hist[limit] <= hn.length*0.4 )
            count += hist[limit++];
        float[] hr = half(lr, w, h);
        double detail = 0, noise = 0;
        int nd = 0;
        for(int y=1;y<hh-1;y++)
            for(int x=1;x<hw-1;x++) {
                int i = y*hw+x;
                if( hn[i] > limit )
                    continue;
                detail += Math.abs(hr[i+1]-hr[i-1]) + Math.abs(hr[i+hw]-hr[i-hw]);
                // grain: one full size pixel against its neighbours
                int fx = 2*x, fy = 2*y, f = fy*w+fx;
                float box = (lr[f-1]+lr[f+1]+lr[f-w]+lr[f+w])/4f;
                noise += Math.abs(lr[f]-box);
                nd++;
            }
        if( nd > 0 ) {
            s.shadowDetail = detail/nd;
            s.noise = noise/nd;
        }
        return s;
    }

    /**
     * Which frames to merge. All candidates must use the same tone method, so only shake, ghosts
     * and alignment differ. The candidate closest to the normal frame wins; among those within
     * 0.03 of it the one with more frames, because it has less noise.
     * @param frames number of frames of each candidate
     */
    public static int chooseFrames(Score[] all, int[] frames) {
        double bestSimilarity = 0;
        for(Score s : all)
            bestSimilarity = Math.max(bestSimilarity, s.similarity);
        int best = -1;
        for(int i=0;i<all.length;i++) {
            Score s = all[i];
            s.excluded = s.similarity < bestSimilarity - 0.03;
            s.total = s.similarity;
            if( !s.excluded && (best < 0 || frames[i] > frames[best] || (frames[i] == frames[best] && s.similarity > all[best].similarity)) )
                best = i;
        }
        return best;
    }

    /**
     * Which tone method, all from the same merge, so the shapes are the same: clearly brighter
     * than the normal frame but still a night picture (more turns night into day), with the
     * most real detail in the dark areas and the least grain.
     */
    public static int chooseTone(Score[] all) {
        int best = -1;
        for(int i=0;i<all.length;i++) {
            Score s = all[i];
            // a night picture with visible shadows: mean brightness 60 to 95 of 255, at least 1 EV above the normal frame
            double light = s.gainEv < 1 ? Math.max(0, s.gainEv)*0.5 : s.brightness < 60 ? s.brightness/60.0 : s.brightness <= 95 ? 1 : Math.max(0, 1 - (s.brightness-95)/40.0);
            double dark = Math.max(0, s.shadowDetail - 1.5*s.noise)/12.0;
            s.total = 2.0*light + Math.min(1.5, dark);
            if( best < 0 || s.total > all[best].total )
                best = i;
        }
        return best;
    }
}
