/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import java.util.HashMap;
import java.util.Map;

/**
 * Movement of the control points at the moment each night frame was released, in preview pixels
 * (192 wide), per series. The review uses it to leave out frames taken while the phone moved.
 * Kept while the app runs; a later review without it falls back to the sharpness measure.
 */
final class NightLog {
    private NightLog() { }
    private static final Map<String, float[]> MOTION = new HashMap<>();

    static synchronized void put(String series, float[] motion) {
        MOTION.put(series, motion);
    }

    static synchronized float[] get(String series) {
        return series == null ? null : MOTION.get(series);
    }
}
