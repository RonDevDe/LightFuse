/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.Arrays;

/**
 * Turns a linear picture into display values. The operators follow the published methods that
 * Luminance HDR also offers (GPL-2.0-or-later): Reinhard and Devlin 2005, Drago 2003, Durand and
 * Dorsey 2002. Written anew for rows; the fast bilateral filter is replaced by the guided filter
 * of SuperHdr. Filmic uses the ACES curve fit by Narkowicz, as the Open Camera path does.
 */
public final class ToneOps {
    private ToneOps() { }

    public static final int NATURAL = 0, FILMIC = 1, BRIGHT = 2, DETAIL = 3, SHADOWS = 4, CLEAR = 5, NIGHT = 6;
    public static final int COUNT = 7;

    /** Operators that need the edge-preserving base layer. */
    static boolean local(int op) {
        return op == DETAIL || op == SHADOWS || op == CLEAR;
    }
    private static final float LR = 0.2126f, LG = 0.7152f, LB = 0.0722f;
    private static final float[] ENCODE = new float[16385];

    static {
        for(int i=0;i<ENCODE.length;i++) {
            double v = i/16384.0;
            ENCODE[i] = (float)(v <= 0.0031308 ? 12.92*v : 1.055*Math.pow(v, 1/2.4)-0.055);
        }
    }

    private static float encode(float v) {
        return ENCODE[(int)(Math.max(0f, Math.min(1f, v))*16384f + 0.5f)];
    }

    /** Brightness statistics and, for DETAIL, the base layer. Shared by all threads. */
    public static final class Scene {
        final int op;
        final float average, max, min, m, exposure, logMin, logRange, nightExposure;
        final SuperHdr.Base base;
        /** Strength of the local methods: 0 gives Natural, 1 the full method. */
        final float amount;

        /** @param small linear red, green, blue triples, w by h */
        public Scene(int op, float[] small, int w, int h) {
            this(op, small, w, h, 1f);
        }

        public Scene(int op, float[] small, int w, int h, float amount) {
            this.op = op;
            this.amount = Math.max(0f, Math.min(1f, amount));
            int n = w*h;
            float[] l = new float[n];
            double logs = 0;
            for(int i=0;i<n;i++) {
                float v = Math.max(1e-5f, LR*small[i*3] + LG*small[i*3+1] + LB*small[i*3+2]);
                l[i] = v;
                logs += Math.log(v);
            }
            average = (float)Math.exp(logs/n);
            float[] sorted = l.clone();
            Arrays.sort(sorted);
            max = Math.max(1e-3f, sorted[Math.min(n-1, (int)(n*0.999))]);
            min = sorted[(int)(n*0.002)];
            double span = Math.log(max)-Math.log(min);
            double key = span <= 0 ? 0.5 : (Math.log(max)-Math.log(average))/span;
            m = (float)(0.3+0.7*Math.pow(key, 1.4));
            // In very dark scenes the limits open up, otherwise Filmic and Night stay almost black
            // when a few lamps are the brightest part. 0 for normal scenes, 1 below 1/250 average.
            dark = Math.max(0f, Math.min(1f, (float)((Math.log10(0.02)-Math.log10(average))/0.7)));
            // lights stay below white by day; at night they may clip, as in any night photo
            exposure = Math.max(0.25f, Math.min(Math.min(6f + 34f*dark, 0.28f/average), 3f*(1f + 200f*dark*dark)/max));
            // night stays night: the middle tones a little above the scene, not daylight (0.5.3)
            nightExposure = Math.max(0.5f, Math.min(20f + 20f*dark, 0.06f/average));
            logMin = (float)Math.log10(min);
            logRange = Math.max(0.1f, (float)Math.log10(max)-logMin);
            if( local(op) ) {
                float[] guide = new float[n];
                for(int i=0;i<n;i++)
                    guide[i] = normal(l[i]);
                base = SuperHdr.prepare(guide, w, h);
            }
            else
                base = null;
            if( local(op) )
                calibrate(small, w, h);
        }

        /**
         * Brightness of the local methods: their area compression leaves the picture darker
         * than the phone's own HDR. The middle grey of the result is brought to about 0.45
         * (display value), within 0.8 to 3 times (0.5.2).
         */
        float localGain = 1f;
        /** 0 for normal scenes, 1 for very dark ones. */
        float dark;

        private void calibrate(float[] small, int w, int h) {
            for(int round=0;round<2;round++) {
                Mapper m = new Mapper(this, w, h);
                float[] row = new float[w*3], out = new float[w*3], luma = new float[w*h];
                for(int y=0;y<h;y++) {
                    System.arraycopy(small, y*w*3, row, 0, row.length);
                    m.row(row, y, out);
                    for(int x=0;x<w;x++)
                        luma[y*w+x] = LR*out[x*3] + LG*out[x*3+1] + LB*out[x*3+2];
                }
                Arrays.sort(luma);
                float median = Math.max(0.02f, luma[luma.length/2]);
                // daylight to about 0.45, very dark scenes only to about 0.2 like Night Sight (0.5.3)
                float target = 0.45f - 0.25f*dark;
                localGain = Math.max(0.6f, Math.min(dark > 0.3f ? 1.5f : 3f, localGain*(float)Math.pow(target/median, 2.2)));
            }
        }

        float normal(float luma) {
            return Math.max(0f, Math.min(1f, ((float)Math.log10(Math.max(1e-5f, luma))-logMin)/logRange));
        }
    }

    /** One per thread. */
    public static final class Mapper {
        private final Scene s;
        private final int width, height;
        private final float[] rowA, rowB;
        private final float scale;

        public Mapper(Scene s, int width, int height) {
            this.s = s;
            this.width = width;
            this.height = height;
            rowA = new float[width];
            rowB = new float[width];
            float p = (float)Math.pow(s.average, s.m);
            scale = (s.max+p)/s.max; // Reinhard-Devlin: the brightest tone reaches white
        }

        private float reinhard(float v) {
            v *= 1f - 0.8f*s.dark; // in very dark scenes Natural also keeps the night (0.5.3)
            return scale*v/(v+(float)Math.pow(s.average, s.m));
        }

        private static float reinhardNight(float v) {
            return v*(1f+v/4f)/(1f+v);
        }

        private static float aces(float x) {
            return (x*(2.51f*x+0.03f))/(x*(2.43f*x+0.59f)+0.14f);
        }

        /** @param linear three floats per pixel; display values go to out, three per pixel */
        public void row(float[] linear, int y, float[] out) {
            if( local(s.op) )
                s.base.fill(y, width, height, rowA, rowB);
            float dragoScale = 1f/(float)Math.log(1.0+s.max*s.exposure);
            for(int x=0;x<width;x++) {
                float r = Math.max(0f, linear[x*3]), g = Math.max(0f, linear[x*3+1]), b = Math.max(0f, linear[x*3+2]);
                float l = Math.max(1e-5f, LR*r + LG*g + LB*b);
                float ro, go, bo;
                switch( s.op ) {
                    case FILMIC:
                        ro = aces(r*s.exposure);
                        go = aces(g*s.exposure);
                        bo = aces(b*s.exposure);
                        break;
                    case BRIGHT: {
                        float e = l*s.exposure;
                        float bias = (float)Math.pow(l/s.max, 0.19f); // Drago with bias 0.85
                        float d = dragoScale*(float)Math.log(1.0+e)/(float)Math.log(2.0+8.0*bias)*1.9f;
                        float k = d/l;
                        ro = r*k;
                        go = g*k;
                        bo = b*k;
                        break;
                    }
                    case DETAIL:
                    case SHADOWS:
                    case CLEAR: {
                        // DETAIL after Durand and Dorsey. SHADOWS compresses the areas further, so dark
                        // areas come up. CLEAR keeps more area contrast and strengthens the detail.
                        float range = s.op == SHADOWS ? 1.2f : s.op == CLEAR ? 2.0f : 1.7f;
                        float gain = s.op == SHADOWS ? 1.15f : s.op == CLEAR ? 1.5f : 1.25f;
                        float sat = s.op == SHADOWS ? 0.8f : s.op == CLEAR ? 0.9f : 0.75f; // Clear keeps more colour, like HDR+
                        float n = s.normal(l);
                        float area = Math.max(0f, Math.min(1f, rowA[x]*n + rowB[x]));
                        float detail = (n-area)*s.logRange;
                        float log = area*s.logRange;
                        float target = Math.min(1f, range/s.logRange);
                        float d = s.localGain*(float)Math.pow(10.0, log*target - target*s.logRange + gain*detail);
                        ro = d*(float)Math.pow(r/l, sat);
                        go = d*(float)Math.pow(g/l, sat);
                        bo = d*(float)Math.pow(b/l, sat);
                        break;
                    }
                    case NIGHT: {
                        // after the Night Sight look: brighter than the scene, but still night, deep shadows go to black
                        float e = s.nightExposure;
                        ro = reinhardNight(r*e);
                        go = reinhardNight(g*e);
                        bo = reinhardNight(b*e);
                        break;
                    }
                    default:
                        ro = reinhard(r);
                        go = reinhard(g);
                        bo = reinhard(b);
                }
                out[x*3] = encode(ro);
                out[x*3+1] = encode(go);
                out[x*3+2] = encode(bo);
                if( s.op == CLEAR || s.op == NIGHT ) {
                    float black = s.op == NIGHT ? 0.06f : 0.02f, mix = s.op == NIGHT ? 0.6f : 0.35f;
                    for(int c=0;c<3;c++) {
                        float v = Math.max(0f, Math.min(1f, (out[x*3+c]-black)/(1f-black)));
                        out[x*3+c] = v + mix*(v*v*(3f-2f*v)-v); // S-curve
                    }
                }
                if( s.dark > 0f ) {
                    // dark shadows lose colour, as the eye at night: no violet or blue noise there
                    float shown = LR*out[x*3] + LG*out[x*3+1] + LB*out[x*3+2];
                    float keep = 1f - 0.7f*s.dark*Math.max(0f, 1f - shown/0.3f);
                    for(int c=0;c<3;c++)
                        out[x*3+c] = shown + keep*(out[x*3+c]-shown);
                }
                if( local(s.op) && s.amount < 1f ) {
                    // below full strength the method is mixed with Natural
                    float k = s.amount;
                    out[x*3] = encode(reinhard(r)) + k*(out[x*3]-encode(reinhard(r)));
                    out[x*3+1] = encode(reinhard(g)) + k*(out[x*3+1]-encode(reinhard(g)));
                    out[x*3+2] = encode(reinhard(b)) + k*(out[x*3+2]-encode(reinhard(b)));
                }
            }
        }
    }
}
