/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** Finds entries that show the same lens, because phones report one lens under several camera ids. */
public final class LensGroups {
    private LensGroups() { }
    private static final double SAME_FOCAL = 1.06;

    /** @return for each entry whether it stands for its lens. Logical cameras never do. */
    public static boolean[] primary(boolean[] front, boolean[] logical, double[] focal) {
        int n = front.length;
        boolean[] r = new boolean[n];
        for(int i=0;i<n;i++) {
            if( logical[i] )
                continue;
            boolean best = true;
            for(int j=0;j<n && best;j++) {
                if( j == i || logical[j] || front[j] != front[i] || !sameLens(focal[i], focal[j]) )
                    continue;
                best = i < j; // the first reported id is the normal way to the lens
            }
            r[i] = best;
        }
        return r;
    }

    private static boolean sameLens(double a, double b) {
        if( a <= 0 || b <= 0 )
            return false; // unknown focal length, keep the entry
        return Math.max(a, b)/Math.min(a, b) < SAME_FOCAL;
    }
}
