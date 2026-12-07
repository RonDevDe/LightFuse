/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** 4x5 colour matrices in Android ColorMatrix layout. No Android dependency, so it can be unit tested. */
public final class ColorAdjust {
    private ColorAdjust() { }
    private static final float LR = 0.2126f, LG = 0.7152f, LB = 0.0722f;

    public static float[] identity() {
        return new float[]{1,0,0,0,0, 0,1,0,0,0, 0,0,1,0,0, 0,0,0,1,0};
    }

    /** Returns the matrix that applies first, then second. */
    public static float[] concat(float[] first, float[] second) {
        float[] r = new float[20];
        for(int row=0;row<4;row++) {
            for(int col=0;col<5;col++) {
                float v = 0;
                for(int k=0;k<4;k++)
                    v += second[row*5+k]*first[k*5+col];
                if( col == 4 )
                    v += second[row*5+4];
                r[row*5+col] = v;
            }
        }
        return r;
    }

    public static float[] lerp(float[] a, float[] b, float t) {
        float[] r = new float[20];
        for(int i=0;i<20;i++)
            r[i] = a[i] + (b[i]-a[i])*t;
        return r;
    }

    /** Applies the matrix to one RGB pixel with channels 0..255. */
    public static float[] apply(float[] m, float r, float g, float b) {
        float[] o = new float[3];
        for(int i=0;i<3;i++) {
            float v = m[i*5]*r + m[i*5+1]*g + m[i*5+2]*b + m[i*5+3]*255f + m[i*5+4];
            o[i] = Math.max(0f, Math.min(255f, v));
        }
        return o;
    }

    /** Applies the matrix to ARGB pixels in place. Alpha stays as it is. */
    public static void applyRow(float[] m, int[] argb, int n) {
        for(int i=0;i<n;i++) {
            int p = argb[i];
            float[] o = apply(m, (p>>16)&255, (p>>8)&255, p&255);
            argb[i] = (p & 0xFF000000) | ((int)(o[0]+0.5f)<<16) | ((int)(o[1]+0.5f)<<8) | (int)(o[2]+0.5f);
        }
    }

    public static float[] brightness(float gain) {
        return new float[]{gain,0,0,0,0, 0,gain,0,0,0, 0,0,gain,0,0, 0,0,0,1,0};
    }

    public static float[] contrast(float f) {
        float o = 127.5f*(1f-f);
        return new float[]{f,0,0,0,o, 0,f,0,0,o, 0,0,f,0,o, 0,0,0,1,0};
    }

    public static float[] saturation(float s) {
        float r = LR*(1-s), g = LG*(1-s), b = LB*(1-s);
        return new float[]{r+s,g,b,0,0, r,g+s,b,0,0, r,g,b+s,0,0, 0,0,0,1,0};
    }

    public static float[] grayscale(float amount) {
        return saturation(1f-Math.max(0f, Math.min(1f, amount)));
    }

    public static float[] sepia(float a) {
        a = Math.max(0f, Math.min(1f, a));
        float[] s = {0.393f,0.769f,0.189f,0,0, 0.349f,0.686f,0.168f,0,0, 0.272f,0.534f,0.131f,0,0, 0,0,0,1,0};
        return lerp(identity(), s, a);
    }

    public static float[] hueRotate(float degrees) {
        double a = Math.toRadians(degrees);
        float c = (float)Math.cos(a), s = (float)Math.sin(a);
        return new float[]{
                0.213f+c*0.787f-s*0.213f, 0.715f-c*0.715f-s*0.715f, 0.072f-c*0.072f+s*0.928f, 0, 0,
                0.213f-c*0.213f+s*0.143f, 0.715f+c*0.285f+s*0.140f, 0.072f-c*0.072f-s*0.283f, 0, 0,
                0.213f-c*0.213f-s*0.787f, 0.715f-c*0.715f+s*0.715f, 0.072f+c*0.928f+s*0.072f, 0, 0,
                0,0,0,1,0};
    }

    /** Colour wash that approximates the soft-light tints of the design mockup. */
    public static float[] tint(int rgb, float amount) {
        float r = ((rgb>>16)&255)/255f, g = ((rgb>>8)&255)/255f, b = (rgb&255)/255f;
        float k = 0.35f*amount;
        return new float[]{1+k*(2*r-1),0,0,0,0, 0,1+k*(2*g-1),0,0,0, 0,0,1+k*(2*b-1),0,0, 0,0,0,1,0};
    }

    /** Warm/cool balance, -1..1. */
    public static float[] warmth(float w) {
        float k = 0.18f*w;
        return new float[]{1+k,0,0,0,0, 0,1,0,0,0, 0,0,1-k,0,0, 0,0,0,1,0};
    }

    /** The four True HDR style sliders, each -1..1 with 0 meaning no change. */
    public static float[] sliders(float warmth, float contrast, float saturation, float brightness) {
        float[] m = warmth(warmth);
        m = concat(m, contrast(contrast >= 0 ? 1f+contrast : 1f+0.6f*contrast));
        m = concat(m, saturation(1f+saturation));
        return concat(m, brightness(1f+0.6f*brightness));
    }
}
