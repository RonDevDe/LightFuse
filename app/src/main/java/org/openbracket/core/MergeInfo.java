/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.Arrays;
import java.util.Locale;

/** What a merge was made of, written into the picture so it can be told apart from a single shot. */
public final class MergeInfo {
    private MergeInfo() { }

    /** Exposure steps of the frames in EV relative to the reference, sorted, rounded to tenths. */
    public static float[] evs(HdrMerge.Plan p) {
        float[] r = new float[p.frames];
        for(int i=0;i<p.frames;i++)
            r[i] = Math.round(-10.0*Math.log(Math.max(1e-6f, p.gain(i)))/Math.log(2.0))/10f;
        Arrays.sort(r);
        return r;
    }

    /** Distinct steps rounded to half stops, as "-2 / 0 / +2"; frames per step in brackets when more than one. */
    public static String steps(float[] evs) {
        if( evs == null || evs.length == 0 )
            return "";
        StringBuilder b = new StringBuilder();
        int i = 0;
        while( i < evs.length ) {
            float half = Math.round(evs[i]*2f)/2f;
            int n = 0;
            while( i < evs.length && Math.round(evs[i]*2f)/2f == half ) {
                i++;
                n++;
            }
            if( b.length() > 0 )
                b.append(" / ");
            b.append(half == 0f ? "0" : String.format(Locale.ROOT, half == (int)half ? "%+d" : "%+.1f", half == (int)half ? (Object)(int)half : (Object)half));
            if( n > 1 )
                b.append(" (").append(n).append("×)");
        }
        return b.toString();
    }
}
