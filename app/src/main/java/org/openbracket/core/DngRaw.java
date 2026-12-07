/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads and develops the uncompressed Bayer DNG files that Android writes. Steps: black and white
 * level, lens shading gain maps (OpcodeList2), white balance from AsShotNeutral, bilinear
 * demosaicing and the colour matrix to linear sRGB in the way dcraw does it. Everything works
 * row by row, so a frame needs only its raw data in memory.
 */
public final class DngRaw {
    public final int width, height, orientation;
    public final float exposureTime;
    private final ByteBuffer data;
    private final int stride, bits;
    private final int[] cfa = new int[4]; // colour of (0,0),(1,0),(0,1),(1,1): 0 red, 1 green, 2 blue
    private final float[] black = new float[4];
    private final float white;
    private final float[] multiplier = new float[3];
    private final float[] rgbCam = new float[9];
    private final List<GainMap> maps = new ArrayList<>();

    private static final class GainMap {
        int top, left, bottom, right, rowPitch, colPitch, pointsV, pointsH;
        double spacingV, spacingH, originV, originH;
        float[] gains;
    }

    private static final class Entry {
        int type, count, offset;
    }

    public static final class FormatException extends Exception {
        FormatException(String m) { super(m); }
    }

    private static int typeSize(int type) {
        switch( type ) {
            case 3: case 8: return 2;
            case 4: case 9: case 11: return 4;
            case 5: case 10: case 12: return 8;
            default: return 1;
        }
    }

    private static Map<Integer, Entry> ifd(ByteBuffer b, int at, List<Integer> next) {
        Map<Integer, Entry> m = new HashMap<>();
        int n = b.getShort(at)&0xFFFF;
        for(int i=0;i<n;i++) {
            int p = at+2+i*12;
            Entry e = new Entry();
            int tag = b.getShort(p)&0xFFFF;
            e.type = b.getShort(p+2)&0xFFFF;
            e.count = b.getInt(p+4);
            e.offset = typeSize(e.type)*(long)e.count <= 4 ? p+8 : b.getInt(p+8);
            m.put(tag, e);
        }
        if( next != null )
            next.add(b.getInt(at+2+n*12));
        return m;
    }

    private static double value(ByteBuffer b, Entry e, int i) {
        int at = e.offset + i*typeSize(e.type);
        switch( e.type ) {
            case 1: case 7: return b.get(at)&0xFF;
            case 3: return b.getShort(at)&0xFFFF;
            case 8: return b.getShort(at);
            case 4: return b.getInt(at)&0xFFFFFFFFL;
            case 9: return b.getInt(at);
            case 5: return (b.getInt(at)&0xFFFFFFFFL)/(double)Math.max(1L, b.getInt(at+4)&0xFFFFFFFFL);
            case 10: return b.getInt(at)/(double)(b.getInt(at+4) == 0 ? 1 : b.getInt(at+4));
            case 11: return b.getFloat(at);
            case 12: return b.getDouble(at);
            default: return 0;
        }
    }

    private static Entry find(Map<Integer, Entry> a, Map<Integer, Entry> b, int tag) {
        Entry e = a.get(tag);
        return e != null ? e : b.get(tag);
    }

    public DngRaw(byte[] file) throws FormatException {
        ByteBuffer b = ByteBuffer.wrap(file);
        if( file.length < 16 )
            throw new FormatException("too short");
        b.order(file[0] == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        if( (b.getShort(2)&0xFFFF) != 42 )
            throw new FormatException("no TIFF");
        List<Integer> next = new ArrayList<>();
        Map<Integer, Entry> first = ifd(b, b.getInt(4), next);
        Map<Integer, Entry> raw = null;
        List<Map<Integer, Entry>> all = new ArrayList<>();
        all.add(first);
        Entry sub = first.get(330);
        if( sub != null ) {
            for(int i=0;i<sub.count;i++)
                all.add(ifd(b, (int)value(b, sub, i), null));
        }
        for(Map<Integer, Entry> m : all) {
            Entry ph = m.get(262);
            if( ph != null && value(b, ph, 0) == 32803 )
                raw = m;
        }
        if( raw == null )
            throw new FormatException("no CFA image");
        width = (int)value(b, raw.get(256), 0);
        height = (int)value(b, raw.get(257), 0);
        bits = raw.get(258) == null ? 16 : (int)value(b, raw.get(258), 0);
        Entry compression = raw.get(259);
        if( bits != 16 || (compression != null && value(b, compression, 0) != 1) )
            throw new FormatException("only uncompressed 16 bit");
        Entry strips = raw.get(273);
        if( strips == null )
            throw new FormatException("no strips");
        int start = (int)value(b, strips, 0);
        stride = width*2;
        for(int i=1;i<strips.count;i++) {
            if( (int)value(b, strips, i) != start + i*(int)value(b, raw.get(278), 0)*stride )
                throw new FormatException("strips not contiguous");
        }
        data = b.duplicate().order(b.order());
        data.position(0);
        this.dataStart = start;
        Entry pattern = raw.get(33422);
        for(int i=0;i<4;i++)
            cfa[i] = pattern == null ? new int[]{0, 1, 1, 2}[i] : (int)value(b, pattern, i);
        Entry bl = find(raw, first, 50714);
        for(int i=0;i<4;i++)
            black[i] = bl == null ? 0f : (float)value(b, bl, Math.min(i, bl.count-1));
        Entry wl = find(raw, first, 50717);
        white = wl == null ? 65535f : (float)value(b, wl, 0);
        Entry o = find(first, raw, 274);
        orientation = o == null ? 1 : (int)value(b, o, 0);
        float t = 0;
        Entry exif = first.get(34665);
        if( exif != null ) {
            Entry et = ifd(b, (int)value(b, exif, 0), null).get(33434);
            if( et != null )
                t = (float)value(b, et, 0);
        }
        Entry et = first.get(33434);
        if( t == 0 && et != null )
            t = (float)value(b, et, 0);
        exposureTime = t;
        Entry neutral = find(first, raw, 50728);
        float[] n = {1f, 1f, 1f};
        if( neutral != null && neutral.count >= 3 ) {
            for(int i=0;i<3;i++)
                n[i] = (float)Math.max(1e-3, value(b, neutral, i));
        }
        for(int i=0;i<3;i++)
            multiplier[i] = n[1]/n[i];
        double[] cam = colourMatrix(b, first, raw);
        invertCamRgb(cam);
        Entry ops = find(raw, first, 51009);
        if( ops != null )
            readGainMaps(file, ops.offset, ops.count);
    }

    private final int dataStart;

    private static double[] colourMatrix(ByteBuffer b, Map<Integer, Entry> first, Map<Integer, Entry> raw) {
        Entry m1 = find(first, raw, 50721), m2 = find(first, raw, 50722);
        Entry i1 = find(first, raw, 50778), i2 = find(first, raw, 50779);
        Entry use = m1;
        if( m2 != null && m2.count >= 9 && (i2 != null && value(b, i2, 0) == 21 || i1 == null || value(b, i1, 0) != 21) )
            use = m2;
        if( use == null || use.count < 9 )
            return new double[]{1,0,0, 0,1,0, 0,0,1};
        double[] m = new double[9];
        for(int i=0;i<9;i++)
            m[i] = value(b, use, i);
        return m;
    }

    private static final double[] XYZ_RGB = {0.412453, 0.357580, 0.180423, 0.212671, 0.715160, 0.072169, 0.019334, 0.119193, 0.950227};

    /** dcraw: camera from sRGB, rows normalised so white stays white, then inverted. */
    private void invertCamRgb(double[] camXyz) {
        double[] camRgb = new double[9];
        for(int i=0;i<3;i++) {
            double sum = 0;
            for(int j=0;j<3;j++) {
                double v = 0;
                for(int k=0;k<3;k++)
                    v += camXyz[i*3+k]*XYZ_RGB[k*3+j];
                camRgb[i*3+j] = v;
                sum += v;
            }
            for(int j=0;j<3;j++)
                camRgb[i*3+j] /= sum == 0 ? 1 : sum;
        }
        double[] inv = invert(camRgb);
        for(int i=0;i<9;i++)
            rgbCam[i] = (float)inv[i];
    }

    static double[] invert(double[] m) {
        double a = m[0], b = m[1], c = m[2], d = m[3], e = m[4], f = m[5], g = m[6], h = m[7], i = m[8];
        double det = a*(e*i-f*h) - b*(d*i-f*g) + c*(d*h-e*g);
        if( Math.abs(det) < 1e-12 )
            return new double[]{1,0,0, 0,1,0, 0,0,1};
        return new double[]{(e*i-f*h)/det, (c*h-b*i)/det, (b*f-c*e)/det,
                (f*g-d*i)/det, (a*i-c*g)/det, (c*d-a*f)/det,
                (d*h-e*g)/det, (b*g-a*h)/det, (a*e-b*d)/det};
    }

    private void readGainMaps(byte[] file, int at, int length) {
        ByteBuffer b = ByteBuffer.wrap(file).order(ByteOrder.BIG_ENDIAN); // opcode lists are always big endian
        int n = b.getInt(at);
        int p = at+4;
        for(int k=0;k<n && p+16 <= at+length;k++) {
            int id = b.getInt(p), bytes = b.getInt(p+12);
            int params = p+16;
            if( id == 9 && bytes >= 76 ) {
                GainMap g = new GainMap();
                g.top = b.getInt(params); g.left = b.getInt(params+4); g.bottom = b.getInt(params+8); g.right = b.getInt(params+12);
                g.rowPitch = Math.max(1, b.getInt(params+24)); g.colPitch = Math.max(1, b.getInt(params+28));
                g.pointsV = b.getInt(params+32); g.pointsH = b.getInt(params+36);
                g.spacingV = b.getDouble(params+40); g.spacingH = b.getDouble(params+48);
                g.originV = b.getDouble(params+56); g.originH = b.getDouble(params+64);
                int planes = Math.max(1, b.getInt(params+72));
                int count = g.pointsV*g.pointsH*planes;
                if( count > 0 && params+76+count*4 <= params+bytes ) {
                    g.gains = new float[g.pointsV*g.pointsH];
                    for(int i=0;i<g.gains.length;i++)
                        g.gains[i] = b.getFloat(params+76+i*planes*4);
                    maps.add(g);
                }
            }
            p = params+bytes;
        }
    }

    private float gainAt(int x, int y) {
        float r = 1f;
        for(GainMap g : maps) {
            if( y < g.top || y >= g.bottom || x < g.left || x >= g.right || (y-g.top)%g.rowPitch != 0 || (x-g.left)%g.colPitch != 0 )
                continue;
            double v = ((double)y/height - g.originV)/Math.max(1e-9, g.spacingV);
            double h = ((double)x/width - g.originH)/Math.max(1e-9, g.spacingH);
            v = Math.max(0, Math.min(g.pointsV-1, v));
            h = Math.max(0, Math.min(g.pointsH-1, h));
            int v0 = (int)v, h0 = (int)h, v1 = Math.min(g.pointsV-1, v0+1), h1 = Math.min(g.pointsH-1, h0+1);
            double fv = v-v0, fh = h-h0;
            float[] m = g.gains;
            double top = m[v0*g.pointsH+h0]*(1-fh) + m[v0*g.pointsH+h1]*fh;
            double low = m[v1*g.pointsH+h0]*(1-fh) + m[v1*g.pointsH+h1]*fh;
            r *= (float)(top*(1-fv) + low*fv);
        }
        return r;
    }

    private int colour(int x, int y) {
        return cfa[(y&1)*2 + (x&1)];
    }

    /** Raw row y, black removed, lens shading corrected, as a share of the white level. */
    public void normalRow(int y, float[] out) {
        y = Math.max(0, Math.min(height-1, y));
        int at = dataStart + y*stride;
        for(int x=0;x<width;x++) {
            int v = data.getShort(at+x*2)&0xFFFF;
            float bl = black[(y&1)*2 + (x&1)];
            float g = maps.isEmpty() ? 1f : gainAt(x, y);
            out[x] = (v-bl)/(white-bl)*g;
        }
    }

    /**
     * Develops rows one after another; keeps five raw rows. Colours are filled in with the
     * gradient corrected interpolation of Malvar, He and Cutler (2004): the missing colours follow
     * the local detail of the colour that is there, so edges stay sharp and get fewer colour
     * fringes than with plain averaging.
     */
    public final class Developer {
        private final float[][] rows = new float[5][width];
        private final int[] have = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};

        /** Raw row y, mirrored at the top and bottom edge (by two, so the colour pattern stays). */
        private float[] raw(int y) {
            if( y < 0 )
                y = -y;
            if( y >= height )
                y = 2*(height-1)-y;
            y = Math.max(0, Math.min(height-1, y));
            int slot = Math.floorMod(y, 5);
            if( have[slot] != y ) {
                normalRow(y, rows[slot]);
                have[slot] = y;
            }
            return rows[slot];
        }

        private int mx(int x) {
            if( x < 0 )
                x = -x;
            if( x >= width )
                x = 2*(width-1)-x;
            return Math.max(0, Math.min(width-1, x));
        }

        /**
         * @param rgb linear sRGB, three per pixel, white balanced
         * @param level highest raw share around each pixel, for clipping
         */
        public void row(int y, float[] rgb, float[] level) {
            float[] u2 = raw(y-2), u1 = raw(y-1), m = raw(y), d1 = raw(y+1), d2 = raw(y+2);
            float[] c = new float[3];
            for(int x=0;x<width;x++) {
                int l1 = mx(x-1), r1 = mx(x+1), l2 = mx(x-2), r2 = mx(x+2);
                int here = colour(x, y);
                float v = m[x];
                float maxRaw = Math.max(v, Math.max(Math.max(m[l1], m[r1]), Math.max(u1[x], d1[x])));
                c[here] = v;
                if( here == 1 ) {
                    int rowColour = colour(l1, y), colColour = colour(x, y > 0 ? y-1 : y+1);
                    // colour of the row neighbours at a green pixel
                    float rowC = (5f*v + 4f*(m[l1]+m[r1]) - (m[l2]+m[r2]) - (u1[l1]+u1[r1]+d1[l1]+d1[r1]) + 0.5f*(u2[x]+d2[x]))/8f;
                    // colour of the column neighbours
                    float colC = (5f*v + 4f*(u1[x]+d1[x]) - (u2[x]+d2[x]) - (u1[l1]+u1[r1]+d1[l1]+d1[r1]) + 0.5f*(m[l2]+m[r2]))/8f;
                    c[rowColour] = Math.max(0f, rowC);
                    c[colColour] = Math.max(0f, colC);
                }
                else {
                    float g = (4f*v + 2f*(m[l1]+m[r1]+u1[x]+d1[x]) - (m[l2]+m[r2]+u2[x]+d2[x]))/8f;
                    float o = (6f*v + 2f*(u1[l1]+u1[r1]+d1[l1]+d1[r1]) - 1.5f*(m[l2]+m[r2]+u2[x]+d2[x]))/8f;
                    c[1] = Math.max(0f, g);
                    c[2-here] = Math.max(0f, o);
                    maxRaw = Math.max(maxRaw, Math.max(Math.max(u1[l1], u1[r1]), Math.max(d1[l1], d1[r1])));
                }
                float cr = c[0]*multiplier[0], cg = c[1]*multiplier[1], cb = c[2]*multiplier[2];
                rgb[x*3] = rgbCam[0]*cr + rgbCam[1]*cg + rgbCam[2]*cb;
                rgb[x*3+1] = rgbCam[3]*cr + rgbCam[4]*cg + rgbCam[5]*cb;
                rgb[x*3+2] = rgbCam[6]*cr + rgbCam[7]*cg + rgbCam[8]*cb;
                level[x] = maxRaw;
            }
        }
    }

    public Developer developer() {
        return new Developer();
    }

    /**
     * Small developed copy as ARGB in display encoding, about w pixels wide, from 2 by 2 cells.
     * @param halfLuma if not null, receives the brightness of the half size picture, (width/2)*(height/2)
     */
    public int[] small(int w, int[] size, byte[] halfLuma) {
        int hw = width/2, hh = height/2;
        int h = Math.max(1, w*hh/hw);
        float[] acc = new float[w*h*3];
        int[] cnt = new int[w*h];
        float[] r0 = new float[width], r1 = new float[width];
        for(int cy=0;cy<hh;cy++) {
            normalRow(cy*2, r0);
            normalRow(cy*2+1, r1);
            int sy = Math.min(h-1, cy*h/hh);
            for(int cx=0;cx<hw;cx++) {
                float[] c = new float[3];
                int x = cx*2;
                c[colour(x, cy*2)] += r0[x];
                c[colour(x+1, cy*2)] += r0[x+1];
                c[colour(x, cy*2+1)] += r1[x];
                c[colour(x+1, cy*2+1)] += r1[x+1];
                c[1] *= 0.5f;
                float cr = c[0]*multiplier[0], cg = c[1]*multiplier[1], cb = c[2]*multiplier[2];
                float lr = rgbCam[0]*cr + rgbCam[1]*cg + rgbCam[2]*cb;
                float lg = rgbCam[3]*cr + rgbCam[4]*cg + rgbCam[5]*cb;
                float lb = rgbCam[6]*cr + rgbCam[7]*cg + rgbCam[8]*cb;
                if( halfLuma != null )
                    halfLuma[cy*hw+cx] = (byte)encode8(0.2126f*lr + 0.7152f*lg + 0.0722f*lb);
                int sx = Math.min(w-1, cx*w/hw), i = sy*w+sx;
                acc[i*3] += lr;
                acc[i*3+1] += lg;
                acc[i*3+2] += lb;
                cnt[i]++;
            }
        }
        int[] out = new int[w*h];
        for(int i=0;i<out.length;i++) {
            float k = cnt[i] == 0 ? 0 : 1f/cnt[i];
            out[i] = 0xFF000000 | (encode8(acc[i*3]*k)<<16) | (encode8(acc[i*3+1]*k)<<8) | encode8(acc[i*3+2]*k);
        }
        size[0] = w;
        size[1] = h;
        return out;
    }

    static int encode8(float v) {
        v = Math.max(0f, Math.min(1f, v));
        double e = v <= 0.0031308 ? 12.92*v : 1.055*Math.pow(v, 1/2.4)-0.055;
        return (int)(e*255+0.5);
    }

    /** Degrees to turn the developed picture clockwise, from the TIFF orientation. */
    public int rotation() {
        switch( orientation ) {
            case 3: return 180;
            case 6: return 90;
            case 8: return 270;
            default: return 0;
        }
    }
}
