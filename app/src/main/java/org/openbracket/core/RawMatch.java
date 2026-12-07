/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Brings a developed RAW frame to the brightness and colour of the JPEG of the same frame, so
 * RAW and JPEG frames can be merged together. The camera JPEG has its own tone curve (on a Pixel
 * deep shadows about 7 times darker than the RAW, the middle tones about 1.3 times brighter),
 * so one factor is not enough: the curve is measured in quarter stops of brightness from the
 * small copies of both, as the median ratio of the JPEG made linear to the RAW, and kept
 * rising. A 3 by 3 colour matrix, fitted on the middle tones, then matches white balance and
 * saturation (the JPEG is more saturated). On a real frame the curve left 9 % mean difference
 * in green instead of 28 % with a single factor.
 */
public final class RawMatch {
    static final int BINS = 64; // quarter stops from 2^-16 to 1
    private RawMatch() { }

    public static final class Curve {
        final float[] ratio = new float[BINS];
        /** Colour matrix row by row, applied after the curve; keeps grey grey in brightness. */
        public final float[] colour = {1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f};

        float ratio(float luma) {
            if( luma <= 0f )
                return ratio[0];
            float b = (float)((Math.log(luma)/Math.log(2) + 16)*4) - 0.5f;
            if( b <= 0f )
                return ratio[0];
            if( b >= BINS-1 )
                return ratio[BINS-1];
            int i = (int)b;
            float t = b-i;
            return ratio[i] + t*(ratio[i+1]-ratio[i]);
        }

        /** Linear RAW colours of a row, three per pixel, to the JPEG scale, in place. */
        public void apply(float[] rgb) {
            for(int i=0;i<rgb.length;i+=3) {
                float l = 0.2126f*rgb[i] + 0.7152f*rgb[i+1] + 0.0722f*rgb[i+2];
                float k = ratio(l);
                float r = rgb[i]*k, g = rgb[i+1]*k, b = rgb[i+2]*k;
                float[] m = colour;
                rgb[i] = Math.max(0f, m[0]*r + m[1]*g + m[2]*b);
                rgb[i+1] = Math.max(0f, m[3]*r + m[4]*g + m[5]*b);
                rgb[i+2] = Math.max(0f, m[6]*r + m[7]*g + m[8]*b);
            }
        }
    }

    private static int bin(float luma) {
        if( luma <= 0f )
            return 0;
        return Math.max(0, Math.min(BINS-1, (int)((Math.log(luma)/Math.log(2) + 16)*4)));
    }

    /**
     * @param jpeg small copy of the JPEG, ARGB
     * @param raw small copy of the DNG of the same frame and size, ARGB in sRGB encoding
     * @param linear 8-bit JPEG value to linear, as the merge plan uses it
     */
    public static Curve curve(int[] jpeg, int[] raw, float[] linear) {
        int n = Math.min(jpeg.length, raw.length);
        float[][] per = new float[BINS][n];
        int[] count = new int[BINS];
        for(int i=0;i<n;i++) {
            int j = jpeg[i], r = raw[i];
            int jr = (j>>16)&255, jg = (j>>8)&255, jb = j&255;
            int rr = (r>>16)&255, rg = (r>>8)&255, rb = r&255;
            if( Math.max(jr, Math.max(jg, jb)) > 250 || Math.max(rr, Math.max(rg, rb)) > 250 )
                continue; // clipped in either
            float jl = 0.2126f*linear[jr] + 0.7152f*linear[jg] + 0.0722f*linear[jb];
            float rl = 0.2126f*decode(rr) + 0.7152f*decode(rg) + 0.0722f*decode(rb);
            if( rl <= 0f || jl <= 0f )
                continue;
            int b = bin(rl);
            per[b][count[b]++] = jl/rl;
        }
        Curve c = new Curve();
        boolean[] have = new boolean[BINS];
        int any = -1;
        for(int b=0;b<BINS;b++)
            if( count[b] >= 20 ) {
                c.ratio[b] = median(per[b], count[b]);
                have[b] = true;
                any = b;
            }
        if( any < 0 ) { // nothing to compare: keep the RAW as it is
            java.util.Arrays.fill(c.ratio, 1f);
            return c;
        }
        // empty bins take the nearest measured one
        for(int b=0;b<BINS;b++)
            if( !have[b] ) {
                int best = -1;
                for(int d=1;d<BINS && best<0;d++) {
                    if( b-d >= 0 && have[b-d] )
                        best = b-d;
                    else if( b+d < BINS && have[b+d] )
                        best = b+d;
                }
                c.ratio[b] = c.ratio[best];
            }
        // the mapped brightness must keep rising, else gradients would turn over
        double prevOut = 0;
        for(int b=0;b<BINS;b++) {
            double centre = Math.pow(2, (b+0.5)/4.0 - 16);
            double out = centre*c.ratio[b];
            if( out < prevOut )
                c.ratio[b] = (float)(prevOut/centre);
            prevOut = centre*c.ratio[b];
        }
        // colour matrix by least squares on pixels with all colours in the middle tones
        double[][] ata = new double[3][3], atb = new double[3][3];
        int used = 0;
        for(int i=0;i<n;i++) {
            int j = jpeg[i], r = raw[i];
            boolean ok = true;
            for(int ch=0;ch<3 && ok;ch++) {
                int shift = 16-8*ch, jv = (j>>shift)&255, r8 = (r>>shift)&255;
                ok = jv >= 20 && jv <= 235 && r8 >= 10 && r8 <= 245;
            }
            if( !ok )
                continue;
            float lr = decode((r>>16)&255), lg = decode((r>>8)&255), lb = decode(r&255);
            float k = c.ratio(0.2126f*lr + 0.7152f*lg + 0.0722f*lb);
            double[] x = {lr*k, lg*k, lb*k};
            double[] y = {linear[(j>>16)&255], linear[(j>>8)&255], linear[j&255]};
            // weight by 1/brightness, so dark and bright pixels count by their relative error
            double w = 1.0/Math.max(1e-4, 0.2126*y[0] + 0.7152*y[1] + 0.0722*y[2]);
            w *= w;
            for(int a=0;a<3;a++)
                for(int b=0;b<3;b++) {
                    ata[a][b] += w*x[a]*x[b];
                    atb[a][b] += w*x[a]*y[b];
                }
            used++;
        }
        if( used >= 100 ) {
            double[][] inv = invert(ata);
            if( inv != null ) {
                float[] m = new float[9];
                for(int out=0;out<3;out++)
                    for(int in=0;in<3;in++) {
                        double v = 0;
                        for(int k=0;k<3;k++)
                            v += inv[in][k]*atb[k][out];
                        m[out*3+in] = (float)v;
                    }
                // grey stays at the brightness the curve gives: rows scaled so that luma of (1,1,1) is 1
                double lum = 0;
                for(int out=0;out<3;out++)
                    lum += (out == 0 ? 0.2126 : out == 1 ? 0.7152 : 0.0722)*(m[out*3]+m[out*3+1]+m[out*3+2]);
                boolean sane = lum > 0.2 && lum < 5;
                for(int q=0;q<9 && sane;q++)
                    sane = Math.abs(m[q]) < 4;
                if( sane )
                    for(int q=0;q<9;q++)
                        c.colour[q] = (float)(m[q]/lum);
            }
        }
        return c;
    }

    private static double[][] invert(double[][] a) {
        double det = a[0][0]*(a[1][1]*a[2][2]-a[1][2]*a[2][1]) - a[0][1]*(a[1][0]*a[2][2]-a[1][2]*a[2][0]) + a[0][2]*(a[1][0]*a[2][1]-a[1][1]*a[2][0]);
        if( Math.abs(det) < 1e-30 )
            return null;
        double[][] r = new double[3][3];
        r[0][0] = (a[1][1]*a[2][2]-a[1][2]*a[2][1])/det;
        r[0][1] = (a[0][2]*a[2][1]-a[0][1]*a[2][2])/det;
        r[0][2] = (a[0][1]*a[1][2]-a[0][2]*a[1][1])/det;
        r[1][0] = (a[1][2]*a[2][0]-a[1][0]*a[2][2])/det;
        r[1][1] = (a[0][0]*a[2][2]-a[0][2]*a[2][0])/det;
        r[1][2] = (a[0][2]*a[1][0]-a[0][0]*a[1][2])/det;
        r[2][0] = (a[1][0]*a[2][1]-a[1][1]*a[2][0])/det;
        r[2][1] = (a[0][1]*a[2][0]-a[0][0]*a[2][1])/det;
        r[2][2] = (a[0][0]*a[1][1]-a[0][1]*a[1][0])/det;
        return r;
    }

    static float decode(int v) {
        double e = v/255.0;
        return (float)(e <= 0.04045 ? e/12.92 : Math.pow((e+0.055)/1.055, 2.4));
    }

    private static float median(float[] a, int n) {
        float[] c = java.util.Arrays.copyOf(a, n);
        java.util.Arrays.sort(c);
        return c[n/2];
    }
}
