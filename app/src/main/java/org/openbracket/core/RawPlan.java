/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Which frames of a series also give a RAW file.
 * MIX (default): JPEG for every frame, RAW for at most 3 frames of different brightness, the
 * darkest, the middle and the brightest step, each time the middle frame of its step.
 * JPEG: no RAW. RAW: every frame RAW, the series at most RAW_ONLY_MAX frames long.
 */
public final class RawPlan {
    public static final String MIX = "mix", JPEG = "jpeg", RAW = "raw";
    public static final int MIX_COUNT = 3, RAW_ONLY_MAX = 5;

    private RawPlan() { }

    public static String normalise(String mode) {
        return JPEG.equals(mode) || RAW.equals(mode) ? mode : MIX;
    }

    /** RAW frames for the exposure steps of a series (in EV, frames of one step next to each other). */
    public static boolean[] mask(double[] evs, String mode) {
        int n = evs.length;
        boolean[] m = new boolean[n];
        mode = normalise(mode);
        if( JPEG.equals(mode) )
            return m;
        if( RAW.equals(mode) || n <= MIX_COUNT ) {
            java.util.Arrays.fill(m, true);
            return m;
        }
        // the steps in order of brightness: start and end index of each run of equal EV
        java.util.List<int[]> steps = new java.util.ArrayList<>();
        int start = 0;
        for(int i=1;i<=n;i++)
            if( i == n || Math.abs(evs[i]-evs[start]) > 1e-6 ) {
                steps.add(new int[]{start, i});
                start = i;
            }
        steps.sort((a, b) -> Double.compare(evs[a[0]], evs[b[0]]));
        if( steps.size() >= MIX_COUNT ) {
            int[] pick = {0, (steps.size()-1)/2, steps.size()-1};
            for(int s : pick) {
                int[] r = steps.get(s);
                m[(r[0]+r[1]-1)/2] = true;
            }
        }
        else {
            // fewer steps than RAW frames: spread the RAW frames evenly over the series
            for(int k=0;k<MIX_COUNT;k++)
                m[(int)Math.round(k*(n-1)/(double)(MIX_COUNT-1))] = true;
        }
        return m;
    }

    /** Frame index of every RAW file in the order they arrive. */
    public static int[] frames(boolean[] mask) {
        int c = 0;
        for(boolean b : mask)
            if( b )
                c++;
        int[] f = new int[c];
        c = 0;
        for(int i=0;i<mask.length;i++)
            if( mask[i] )
                f[c++] = i;
        return f;
    }

    /** Steps and frames per step of a night series; RAW only keeps one frame per step and at most 5 steps. */
    public static int[] nightShape(int stages, int perStage, String mode) {
        if( RAW.equals(normalise(mode)) )
            return new int[]{Math.min(stages, RAW_ONLY_MAX), 1};
        return new int[]{stages, perStage};
    }
}
