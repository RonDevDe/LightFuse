/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** Picks the sharper frame of each exposure pair ("3x2" capture). */
public final class Sharpness {
    private Sharpness() { }

    /** Variance of the Laplacian: larger means sharper. */
    public static double laplacianVariance(int[] luma, int w, int h) {
        if( w < 3 || h < 3 || luma.length < w*h )
            return 0.0;
        double sum = 0, sum2 = 0;
        int n = 0;
        for(int y=1;y<h-1;y++) {
            for(int x=1;x<w-1;x++) {
                int i = y*w+x;
                int v = 4*luma[i] - luma[i-1] - luma[i+1] - luma[i-w] - luma[i+w];
                sum += v;
                sum2 += (double)v*v;
                n++;
            }
        }
        double mean = sum/n;
        return sum2/n - mean*mean;
    }

    /** For scores of adjacent pairs returns the index of the better frame per pair; ties keep the first. */
    public static int[] bestOfPairs(double[] scores) {
        if( scores.length % 2 != 0 )
            throw new IllegalArgumentException("pairs expected");
        int[] r = new int[scores.length/2];
        for(int i=0;i<r.length;i++)
            r[i] = scores[2*i+1] > scores[2*i] ? 2*i+1 : 2*i;
        return r;
    }
}
