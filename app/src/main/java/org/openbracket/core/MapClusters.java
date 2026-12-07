/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Groups map points that would overlap at the current zoom. */
public final class MapClusters {
    private MapClusters() { }

    public static final class Cluster {
        public double x, y; // world position 0..1, centre of the group
        public final List<Integer> members = new ArrayList<>();
    }

    public static List<Cluster> build(double[] xs, double[] ys, double worldPixels, double cellPixels) {
        Map<Long,Cluster> cells = new HashMap<>();
        List<Cluster> order = new ArrayList<>();
        for(int i=0;i<xs.length;i++) {
            long cx = (long)Math.floor(xs[i]*worldPixels/cellPixels), cy = (long)Math.floor(ys[i]*worldPixels/cellPixels);
            long key = (cx<<32)^(cy&0xffffffffL);
            Cluster c = cells.get(key);
            if( c == null ) {
                c = new Cluster();
                cells.put(key, c);
                order.add(c);
            }
            c.members.add(i);
            c.x += xs[i];
            c.y += ys[i];
        }
        for(Cluster c : order) {
            c.x /= c.members.size();
            c.y /= c.members.size();
        }
        return order;
    }
}
