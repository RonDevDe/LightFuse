/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** Proposes the three metering zones from a small brightness picture of the viewfinder. */
public final class ZoneFinder {
    private ZoneFinder() { }

    private static final int COLUMNS = 8, MIN_RANGE = 30;
    private static final double MIN_DISTANCE = 0.22;

    /**
     * @return {x, y} as shares of the frame for lights, midtones and shadows, or null when the
     *         picture has no clear light and dark parts
     */
    public static float[][] find(int[] luma, int w, int h) {
        int size = Math.max(4, w/COLUMNS);
        int cols = w/size, rows = h/size;
        if( cols < 3 || rows < 3 )
            return null;
        int n = cols*rows;
        double[] mean = new double[n], detail = new double[n], clip = new double[n];
        for(int r=0;r<rows;r++) {
            for(int c=0;c<cols;c++) {
                long sum = 0, grad = 0;
                int clipped = 0;
                for(int y=r*size;y<(r+1)*size;y++) {
                    for(int x=c*size;x<(c+1)*size;x++) {
                        int v = luma[y*w+x];
                        sum += v;
                        if( v >= 250 )
                            clipped++;
                        if( x+1 < w && y+1 < h )
                            grad += Math.abs(v-luma[y*w+x+1]) + Math.abs(v-luma[(y+1)*w+x]);
                    }
                }
                int area = size*size, i = r*cols+c;
                mean[i] = (double)sum/area;
                detail[i] = (double)grad/area;
                clip[i] = (double)clipped/area;
            }
        }
        double[] sorted = mean.clone();
        java.util.Arrays.sort(sorted);
        double low = sorted[n/20], high = sorted[n-1-n/20], median = sorted[n/2];
        if( high-low < MIN_RANGE )
            return null;
        int[] picked = new int[3];
        // the brightest part that still shows something, the sun itself says little
        picked[0] = best(mean, n, cols, rows, null, 0, i -> mean[i] - 120.0*Math.max(0.0, clip[i]-0.5) + 0.5*detail[i]);
        // the darkest part, preferably with some structure
        picked[2] = best(mean, n, cols, rows, new int[]{picked[0]}, 1, i -> -mean[i] + 0.5*detail[i]);
        // the main subject: much detail at middle brightness, near the centre
        picked[1] = best(mean, n, cols, rows, new int[]{picked[0], picked[2]}, 2, i -> {
            double dx = ((i%cols)+0.5)/cols-0.5, dy = ((i/cols)+0.5)/rows-0.5;
            return 2.0*detail[i] - 0.4*Math.abs(mean[i]-median) - 40.0*Math.hypot(dx, dy);
        });
        float[][] r = new float[3][2];
        for(int k=0;k<3;k++) {
            r[k][0] = (float)(((picked[k]%cols)+0.5)/cols);
            r[k][1] = (float)(((picked[k]/cols)+0.5)/rows);
        }
        return r;
    }

    private interface Score {
        double of(int cell);
    }

    private static int best(double[] mean, int n, int cols, int rows, int[] avoid, int avoidCount, Score score) {
        int best = -1;
        double top = -Double.MAX_VALUE;
        for(int i=0;i<n;i++) {
            int c = i%cols, r = i/cols;
            if( c == 0 || r == 0 || c == cols-1 || r == rows-1 )
                continue; // a zone needs room around it
            boolean near = false;
            for(int k=0;k<avoidCount;k++) {
                double dx = (double)(c-avoid[k]%cols)/cols, dy = (double)(r-avoid[k]/cols)/rows;
                if( Math.hypot(dx, dy) < MIN_DISTANCE )
                    near = true;
            }
            if( near )
                continue;
            double s = score.of(i);
            if( s > top ) {
                top = s;
                best = i;
            }
        }
        return best >= 0 ? best : cols+1;
    }
}
