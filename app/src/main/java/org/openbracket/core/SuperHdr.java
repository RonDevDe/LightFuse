/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/**
 * Strongly exaggerated HDR look. A colour matrix cannot do this, because it treats every pixel
 * alike. Here an edge-preserving base layer (fast guided filter) splits the picture into large
 * brightness areas and fine detail. The areas get a tone curve, the detail is amplified, and the
 * colours are pushed hardest where they are weakest. Everything works row by row, so that a large
 * picture needs no second full-size pixel array.
 */
public final class SuperHdr {
    private SuperHdr() { }

    /** Shadows opened up: everything in the dark becomes visible and colourful. */
    public static final int OPEN = 1;
    /** Shadows stay dark, but with heavy local contrast and deep colours. */
    public static final int DEEP = 2;

    /** Side of the grid the base layer is computed on. */
    public static final int GRID = 480;
    private static final int LUT = 1024;
    private static final float EPSILON = 0.012f, CORING = 0.0045f;
    private static final float LR = 0.2126f, LG = 0.7152f, LB = 0.0722f;

    /** Coefficients of the guided filter on the small grid. Independent of tone and amount. */
    public static final class Base {
        final int w, h;
        final float[] a, b;
        Base(int w, int h, float[] a, float[] b) {
            this.w = w; this.h = h; this.a = a; this.b = b;
        }

        /** Coefficients of a row of the full picture, so edges stay sharp at any size. */
        void fill(int y, int width, int height, float[] rowA, float[] rowB) {
            float gy = height > 1 ? y*(h-1f)/(height-1f) : 0f;
            int y0 = (int)gy, y1 = Math.min(h-1, y0+1);
            float fy = gy-y0;
            for(int x=0;x<width;x++) {
                float gx = width > 1 ? x*(w-1f)/(width-1f) : 0f;
                int x0 = (int)gx, x1 = Math.min(w-1, x0+1);
                float fx = gx-x0;
                int i00 = y0*w+x0, i10 = y0*w+x1, i01 = y1*w+x0, i11 = y1*w+x1;
                rowA[x] = mix(mix(a[i00], a[i10], fx), mix(a[i01], a[i11], fx), fy);
                rowB[x] = mix(mix(b[i00], b[i10], fx), mix(b[i01], b[i11], fx), fy);
            }
        }

        private static float mix(float a, float b, float t) {
            return a + (b-a)*t;
        }
    }

    /** Size of the grid for a picture of the given size. */
    public static int[] gridSize(int width, int height) {
        int edge = Math.max(width, height);
        if( edge <= GRID )
            return new int[]{width, height};
        return new int[]{Math.max(1, width*GRID/edge), Math.max(1, height*GRID/edge)};
    }

    /** @param grid ARGB pixels of the picture scaled down to gridSize(). */
    public static Base prepare(int[] grid, int w, int h) {
        float[] luma = new float[w*h];
        for(int i=0;i<luma.length;i++)
            luma[i] = luma(grid[i]);
        return prepare(luma, w, h);
    }

    /** @param luma brightness 0..1 of the picture scaled down to gridSize() */
    public static Base prepare(float[] luma, int w, int h) {
        int n = w*h;
        float[] square = new float[n];
        for(int i=0;i<n;i++)
            square[i] = luma[i]*luma[i];
        int radius = Math.max(1, Math.max(w, h)/28);
        float[] mean = box(luma, w, h, radius), meanSquare = box(square, w, h, radius);
        float[] a = new float[n], b = new float[n];
        for(int i=0;i<n;i++) {
            float variance = Math.max(0f, meanSquare[i] - mean[i]*mean[i]);
            a[i] = variance/(variance + EPSILON);
            b[i] = mean[i]*(1f - a[i]);
        }
        return new Base(w, h, box(a, w, h, radius), box(b, w, h, radius));
    }

    private static float luma(int argb) {
        return (LR*((argb>>16)&255) + LG*((argb>>8)&255) + LB*(argb&255))/255f;
    }

    /** Box mean with clamped window, O(n) per pass. */
    static float[] box(float[] in, int w, int h, int r) {
        float[] across = new float[in.length], out = new float[in.length];
        float[] sum = new float[w+1];
        for(int y=0;y<h;y++) {
            int row = y*w;
            sum[0] = 0;
            for(int x=0;x<w;x++)
                sum[x+1] = sum[x] + in[row+x];
            for(int x=0;x<w;x++) {
                int from = Math.max(0, x-r), to = Math.min(w, x+r+1);
                across[row+x] = (sum[to]-sum[from])/(to-from);
            }
        }
        float[] column = new float[h+1];
        for(int x=0;x<w;x++) {
            column[0] = 0;
            for(int y=0;y<h;y++)
                column[y+1] = column[y] + across[y*w+x];
            for(int y=0;y<h;y++) {
                int from = Math.max(0, y-r), to = Math.min(h, y+r+1);
                out[y*w+x] = (column[to]-column[from])/(to-from);
            }
        }
        return out;
    }

    /** Applies the look to the rows of one picture. */
    public static final class Mapper {
        private final Base base;
        private final int width, height;
        private final float amount;
        private final float[] tone = new float[LUT+1], detail = new float[LUT+1], chroma = new float[LUT+1];
        private final float[] rowA, rowB;
        private final float vibrance;

        /** @param amount 0 keeps the picture, 1 is the full look. */
        public Mapper(Base base, int tone, float amount, int width, int height) {
            this.base = base;
            this.width = width;
            this.height = height;
            this.amount = Math.max(0f, Math.min(1f, amount));
            this.rowA = new float[width];
            this.rowB = new float[width];
            this.vibrance = 1.3f*this.amount;
            for(int i=0;i<=LUT;i++) {
                float v = i/(float)LUT;
                this.tone[i] = v + this.amount*(curve(tone, v) - v);
                float dark = (1f-v)*(1f-v);
                float gain = tone == DEEP ? 3.2f + 0.6f*dark : 2.2f + 2.2f*dark;
                this.detail[i] = 1f + this.amount*(gain-1f);
                float push = (tone == DEEP ? 1.45f + 0.5f*dark : 1.4f + 0.9f*dark) - 0.45f*smooth(0.6f, 0.95f, v);
                this.chroma[i] = 1f + this.amount*(push-1f); // near-white stays near white
            }
        }

        private static float curve(int tone, float v) {
            float high = smooth(0.55f, 1f, v);
            if( tone == DEEP ) {
                float s = v*v*(3f-2f*v); // S-curve
                return 0.62f*v + 0.38f*s - 0.10f*high;
            }
            float inv = 1f-v;
            float lift = 0.62f*inv*inv*(float)Math.pow(v, 0.55);
            return v + lift - 0.14f*high;
        }

        private static float smooth(float from, float to, float v) {
            float t = Math.max(0f, Math.min(1f, (v-from)/(to-from)));
            return t*t*(3f-2f*t);
        }

        /** Maps one row in place. Alpha stays as it is. */
        public void row(int[] argb, int y) {
            if( amount == 0f )
                return;
            base.fill(y, width, height, rowA, rowB);
            float[] o = new float[3];
            for(int x=0;x<width;x++) {
                int p = argb[x];
                pixel(((p>>16)&255)/255f, ((p>>8)&255)/255f, (p&255)/255f, x, o);
                argb[x] = (p & 0xFF000000) | (byte8(o[0])<<16) | (byte8(o[1])<<8) | byte8(o[2]);
            }
        }

        /** Maps display values 0..1, three per pixel, in place. Keeps the precision of a merge. */
        public void row(float[] rgb, int y) {
            if( amount == 0f )
                return;
            base.fill(y, width, height, rowA, rowB);
            float[] o = new float[3];
            for(int x=0;x<width;x++) {
                pixel(rgb[x*3], rgb[x*3+1], rgb[x*3+2], x, o);
                rgb[x*3] = o[0];
                rgb[x*3+1] = o[1];
                rgb[x*3+2] = o[2];
            }
        }

        private void pixel(float r, float g, float b, int x, float[] o) {
            float l = LR*r + LG*g + LB*b;
            float area = Math.max(0f, Math.min(1f, rowA[x]*l + rowB[x]));
            float d = l - area;
            d *= d*d/(d*d + CORING*CORING); // keeps sensor noise out of the amplified detail
            int at = (int)(area*LUT + 0.5f);
            float out = soft(tone[at] + detail[at]*d);
            float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            float saturation = max > 0.004f ? (max-min)/max : 0f;
            float c = chroma[at]*(1f + vibrance*(1f-saturation)*saturation*2f);
            float cr = c*(r-l), cg = c*(g-l), cb = c*(b-l);
            // shrink towards grey instead of clipping one channel, so hues do not break
            float top = Math.max(cr, Math.max(cg, cb)), low = Math.min(cr, Math.min(cg, cb));
            float fit = 1f;
            if( out+top > 1f && top > 0f )
                fit = (1f-out)/top;
            if( out+low < 0f && low < 0f )
                fit = Math.min(fit, -out/low);
            o[0] = out+fit*cr;
            o[1] = out+fit*cg;
            o[2] = out+fit*cb;
        }

        /** Rolls off the ends instead of cutting them, so strong detail keeps structure. */
        private static float soft(float v) {
            if( v > 0.9f )
                return 1f - 0.1f*(float)Math.exp(-(v-0.9f)/0.1f);
            if( v < 0.06f )
                return 0.06f*(float)Math.exp((v-0.06f)/0.06f);
            return v;
        }

        private static int byte8(float v) {
            int i = (int)(v*255f + 0.5f);
            return i < 0 ? 0 : Math.min(i, 255);
        }
    }
}
