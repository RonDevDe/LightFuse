/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Pixel by pixel check of a frame against the reference, as the robust merge of HDR+ and Night
 * Sight does it: where the aligned frame shows something else than the reference (a moving
 * branch, a passing car, a rest of misalignment), it does not count there. The tolerance grows
 * with brightness and with the gain a dark frame needs, so plain noise is not mistaken for
 * motion. The reference itself is never checked.
 */
public final class Robust {
    private Robust() { }

    static final float RELATIVE = 0.15f, FLOOR = 0.006f;

    /** 1 for a match, falling to 0 at three times the tolerance. Values are linear, on the reference scale. */
    public static float weight(float ref, float frame, float gain) {
        float tol = RELATIVE*Math.max(ref, frame) + FLOOR*(1f + (float)Math.sqrt(Math.max(1f, gain)));
        float d = Math.abs(ref-frame);
        if( d <= tol )
            return 1f;
        if( d >= 3f*tol )
            return 0f;
        return 1f - (d-tol)/(2f*tol);
    }

    /**
     * Weights for one JPEG row already aligned to the reference row y.
     * @param linear 8-bit to linear as in the merge plan
     * @param gain brings the frame to the brightness of the reference
     */
    public static void jpegRow(byte[] refLuma, int w, int y, int[] row, float[] linear, float gain, float[] out) {
        int at = y*w;
        for(int x=0;x<w;x++) {
            int r = refLuma[at+x]&255, c = row[x];
            int f = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
            out[x] = r >= 250 || f >= 250 || f <= 2 ? 1f : weight(linear[r], linear[f]*gain, gain);
        }
    }

    /**
     * Weights for a row of linear colours (RAW) aligned to the reference.
     * @param refLinear linear brightness of the reference along this row
     * @param level raw share of the white level, clipped pixels are not compared
     */
    public static void linearRow(float[] refLinear, float[] rgb, float[] level, float gain, float[] out) {
        for(int x=0;x<out.length;x++) {
            float f = (0.2126f*rgb[x*3] + 0.7152f*rgb[x*3+1] + 0.0722f*rgb[x*3+2])*gain;
            out[x] = level[x] > 0.95f || refLinear[x] < 0f ? 1f : weight(refLinear[x], f, gain);
        }
    }
}
