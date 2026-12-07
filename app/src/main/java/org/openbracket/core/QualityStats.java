/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Numbers for the quality tab of a photo: histograms of brightness and the three colours,
 * clipping, contrast, the used tonal range, sharpness in a 3 by 3 grid and grain in flat areas.
 * Works on an ARGB copy of any size; about 1600 pixels wide is plenty.
 */
public final class QualityStats {
    public final int[] luma = new int[256], red = new int[256], green = new int[256], blue = new int[256];
    public int pixels;
    public double mean; // brightness 0..255
    public double shadowClip, highlightClip; // percent of pixels at 0..2 and 253..255 in any channel
    public double contrast; // p95 - p5 of the brightness
    public double rmsContrast; // standard deviation of the brightness
    public double range; // p99.5 - p0.5 of the brightness, the used tonal range
    public double[] sharpness = new double[9]; // grid row by row, mean of the strongest 2 % of edges
    public double noise; // grain in the flattest areas, 0..255
    public double centreToEdge; // mean sharpness of the 8 outer cells over the centre cell

    public static QualityStats of(int[] argb, int w, int h) {
        QualityStats q = new QualityStats();
        int[] l = new int[w*h];
        long sum = 0;
        int low = 0, high = 0;
        for(int i=0;i<argb.length;i++) {
            int c = argb[i], r = (c>>16)&255, g = (c>>8)&255, b = c&255;
            int y = (54*r + 183*g + 19*b)>>8;
            l[i] = y;
            q.luma[y]++;
            q.red[r]++;
            q.green[g]++;
            q.blue[b]++;
            sum += y;
            if( Math.min(r, Math.min(g, b)) <= 2 )
                low++;
            if( Math.max(r, Math.max(g, b)) >= 253 )
                high++;
        }
        int n = argb.length;
        q.pixels = n;
        q.mean = sum/(double)Math.max(1, n);
        q.shadowClip = 100.0*low/Math.max(1, n);
        q.highlightClip = 100.0*high/Math.max(1, n);
        q.contrast = percentile(q.luma, n, 0.95) - percentile(q.luma, n, 0.05);
        q.range = percentile(q.luma, n, 0.995) - percentile(q.luma, n, 0.005);
        double var = 0;
        for(int i=0;i<256;i++)
            var += q.luma[i]*(i-q.mean)*(i-q.mean);
        q.rmsContrast = Math.sqrt(var/Math.max(1, n));
        // sharpness per cell and grain in flat 8 by 8 blocks
        int cw = w/3, ch = h/3;
        double flatSum = 0;
        int flatN = 0;
        double[] blockGrain = new double[(w/8)*(h/8)];
        double[] blockStructure = new double[blockGrain.length];
        for(int cy=0;cy<3;cy++)
            for(int cx=0;cx<3;cx++) {
                int[] hist = new int[1021];
                int count = 0;
                for(int y=Math.max(1, cy*ch);y<Math.min(h-1, (cy+1)*ch);y++)
                    for(int x=Math.max(1, cx*cw);x<Math.min(w-1, (cx+1)*cw);x++) {
                        int i = y*w+x;
                        int gr = Math.abs(l[i+1]-l[i-1]) + Math.abs(l[i+w]-l[i-w]);
                        hist[Math.min(1020, gr)]++;
                        count++;
                    }
                int want = Math.max(1, count/50), got = 0;
                double s = 0;
                for(int g=1020;g>=0 && got<want;g--) {
                    int take = Math.min(hist[g], want-got);
                    s += (double)take*g;
                    got += take;
                }
                q.sharpness[cy*3+cx] = s/Math.max(1, got);
            }
        int bw = w/8;
        for(int by=0;by<h/8;by++)
            for(int bx=0;bx<bw;bx++) {
                double grain = 0, structure = 0;
                for(int y=by*8+1;y<by*8+7;y++)
                    for(int x=bx*8+1;x<bx*8+7;x++) {
                        int i = y*w+x;
                        double around = (l[i-1]+l[i+1]+l[i-w]+l[i+w])/4.0;
                        grain += Math.abs(l[i]-around);
                        structure += Math.abs(l[i+1]-l[i-1]) + Math.abs(l[i+w]-l[i-w]);
                    }
                blockGrain[by*bw+bx] = grain/36;
                blockStructure[by*bw+bx] = structure/36;
            }
        // the flattest tenth of the blocks shows the grain without detail
        double[] sorted = blockStructure.clone();
        java.util.Arrays.sort(sorted);
        double limit = sorted.length == 0 ? 0 : sorted[sorted.length/10];
        for(int i=0;i<blockGrain.length;i++)
            if( blockStructure[i] <= limit ) {
                flatSum += blockGrain[i];
                flatN++;
            }
        q.noise = flatN == 0 ? 0 : flatSum/flatN;
        double outer = 0;
        for(int i=0;i<9;i++)
            if( i != 4 )
                outer += q.sharpness[i];
        q.centreToEdge = q.sharpness[4] <= 0 ? 0 : outer/8/q.sharpness[4];
        return q;
    }

    static double percentile(int[] hist, int n, double p) {
        long want = (long)(n*p), sum = 0;
        for(int i=0;i<hist.length;i++) {
            sum += hist[i];
            if( sum > want )
                return i;
        }
        return hist.length-1;
    }
}
