/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Last steps on the finished picture. A camera JPEG gets these from the phone; a picture
 * developed from RAW needs them here, otherwise it looks grey and soft:
 * - look: a little more colour and a gentle S-curve, applied to display values;
 * - sharpen: unsharp masking on the brightness with a 3 by 3 blur, gentle on small differences
 *   (noise) and weaker in the darkest parts.
 */
public final class Finishing {
    private Finishing() { }

    /** Display values 0..1, three per pixel, in place. */
    public static void look(float[] rgb, int pixels, float saturation, float contrast) {
        for(int x=0;x<pixels;x++) {
            float r = rgb[x*3], g = rgb[x*3+1], b = rgb[x*3+2];
            float l = 0.2126f*r + 0.7152f*g + 0.0722f*b;
            r = l + saturation*(r-l);
            g = l + saturation*(g-l);
            b = l + saturation*(b-l);
            rgb[x*3] = curve(r, contrast);
            rgb[x*3+1] = curve(g, contrast);
            rgb[x*3+2] = curve(b, contrast);
        }
    }

    private static float curve(float v, float k) {
        v = Math.max(0f, Math.min(1f, v));
        return v + k*(v*v*(3f-2f*v) - v);
    }

    /**
     * Sharpens row mid with its neighbours up and down (ARGB) into out.
     * @param amount 0 none, 1 strong
     * @param threshold differences below this (0..255) are sharpened less, so grain stays calm
     */
    public static void sharpenRow(int[] up, int[] mid, int[] down, int[] out, int w, float amount, int threshold) {
        for(int x=0;x<w;x++) {
            int l = Math.max(0, x-1), r = Math.min(w-1, x+1);
            int c = mid[x];
            float y = luma(c);
            float blur = (luma(up[l]) + luma(up[x]) + luma(up[r]) + luma(mid[l]) + y + luma(mid[r]) + luma(down[l]) + luma(down[x]) + luma(down[r]))/9f;
            float d = y - blur;
            float ad = Math.abs(d);
            if( ad < threshold )
                d *= ad/threshold; // small differences are mostly noise
            float dark = Math.max(0f, Math.min(1f, (y-8f)/32f)); // the darkest parts stay as they are
            float add = amount*d*dark;
            out[x] = (c & 0xFF000000) | (clamp(((c>>16)&255)+add)<<16) | (clamp(((c>>8)&255)+add)<<8) | clamp((c&255)+add);
        }
    }

    private static float luma(int c) {
        return 0.2126f*((c>>16)&255) + 0.7152f*((c>>8)&255) + 0.0722f*(c&255);
    }

    private static int clamp(float v) {
        int i = Math.round(v);
        return i < 0 ? 0 : Math.min(255, i);
    }
}
