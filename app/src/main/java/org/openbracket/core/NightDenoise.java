/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Noise reduction for dark areas, on the linear merge before the tone curve. Colour noise is the
 * worst part in the dark: magenta and yellow specks. There the colour comes from a smooth copy at
 * a quarter of the size, while the brightness stays sharp; in the darkest areas the brightness is
 * also smoothed a little, except at edges. How dark counts is measured in the brightest frame,
 * so bright areas and well lit scenes stay untouched.
 */
public final class NightDenoise {
    public static final int FACTOR = 4;
    private static final float LR = 0.2126f, LG = 0.7152f, LB = 0.0722f;
    private final float[] small; // linear red, green, blue, w by h, weighted to the dark pixels
    private final int w, h, width, height;
    private final float seen, strength;

    /**
     * @param maxExposure factor from the merged values to the brightest frame
     * @param strength 0 off, 1 full
     */
    public NightDenoise(HdrMerge.Accumulator acc, float maxExposure, float strength) {
        width = acc.width;
        height = acc.height;
        w = Math.max(1, width/FACTOR);
        h = Math.max(1, height/FACTOR);
        seen = maxExposure;
        this.strength = Math.max(0f, Math.min(1f, strength));
        small = new float[w*h*3];
        float[] weight = new float[w*h];
        HdrMerge.Accumulator.Worker reader = acc.worker();
        float[] rgb = new float[width*3];
        for(int y=0;y<h*FACTOR && y<height;y++) {
            reader.read(y, rgb);
            int sy = y/FACTOR;
            for(int x=0;x<w*FACTOR && x<width;x++) {
                float r = rgb[x*3], g = rgb[x*3+1], b = rgb[x*3+2];
                float l = LR*r + LG*g + LB*b;
                float k = 1f/(1f + Math.max(0f, l)*seen/0.02f); // lights do not colour the dark around them
                int i = sy*w + x/FACTOR;
                small[i*3] += k*r;
                small[i*3+1] += k*g;
                small[i*3+2] += k*b;
                weight[i] += k;
            }
        }
        for(int i=0;i<w*h;i++) {
            float k = weight[i] > 0f ? 1f/weight[i] : 0f;
            small[i*3] *= k;
            small[i*3+1] *= k;
            small[i*3+2] *= k;
        }
    }

    private static float smooth(float from, float to, float v) {
        float t = Math.max(0f, Math.min(1f, (v-from)/(to-from)));
        return t*t*(3f-2f*t);
    }

    private float sample(int ch, int x0, int x1, int y0, int y1, float fx, float fy) {
        float top = small[(y0*w+x0)*3+ch] + (small[(y0*w+x1)*3+ch]-small[(y0*w+x0)*3+ch])*fx;
        float low = small[(y1*w+x0)*3+ch] + (small[(y1*w+x1)*3+ch]-small[(y1*w+x0)*3+ch])*fx;
        return Math.max(0f, top + (low-top)*fy);
    }

    /** Works on one row of linear colours in place. */
    public void row(float[] rgb, int y) {
        if( strength <= 0f )
            return;
        float gy = Math.max(0f, Math.min(h-1f, (y+0.5f)/FACTOR-0.5f));
        int y0 = (int)gy, y1 = Math.min(h-1, y0+1);
        float fy = gy-y0;
        for(int x=0;x<width;x++) {
            float r = Math.max(0f, rgb[x*3]), g = Math.max(0f, rgb[x*3+1]), b = Math.max(0f, rgb[x*3+2]);
            float l = LR*r + LG*g + LB*b;
            float s = l*seen;
            float kc = strength*(1f - smooth(0.004f, 0.08f, s));
            float kl = 0.7f*strength*(1f - smooth(0.0008f, 0.015f, s));
            if( kc <= 0.001f )
                continue;
            float gx = Math.max(0f, Math.min(w-1f, (x+0.5f)/FACTOR-0.5f));
            int x0 = (int)gx, x1 = Math.min(w-1, x0+1);
            float fx = gx-x0;
            float c0 = sample(0, x0, x1, y0, y1, fx, fy), c1 = sample(1, x0, x1, y0, y1, fx, fy), c2 = sample(2, x0, x1, y0, y1, fx, fy);
            float ls = LR*c0 + LG*c1 + LB*c2;
            if( ls <= 1e-7f )
                continue;
            // edges such as the rim of a lamp keep their own brightness
            float edge = Math.abs(l-ls)/(ls+1e-6f);
            kl *= Math.max(0f, Math.min(1f, 1.5f - edge/2f));
            float lNew = l + kl*(ls-l);
            float scale = lNew/ls; // smooth colour carried to the new brightness
            float keep = lNew/Math.max(l, 1e-7f);
            rgb[x*3] = r*keep + kc*(c0*scale - r*keep);
            rgb[x*3+1] = g*keep + kc*(c1*scale - g*keep);
            rgb[x*3+2] = b*keep + kc*(c2*scale - b*keep);
        }
    }
}
