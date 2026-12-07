/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class CoreTest {
    private static void assertMatrix(float[] e, float[] a) {
        assertArrayEquals(e, a, 1e-4f);
    }

    @Test public void neutralSlidersChangeNothing() {
        assertMatrix(ColorAdjust.identity(), ColorAdjust.sliders(0, 0, 0, 0));
    }

    @Test public void concatAppliesInOrder() {
        float[] m = ColorAdjust.concat(ColorAdjust.brightness(2f), ColorAdjust.contrast(0.5f));
        float[] o = ColorAdjust.apply(m, 100, 100, 100);
        // 100*2 = 200, then contrast around 127.5: 127.5 + (200-127.5)*0.5
        assertEquals(163.75f, o[0], 0.01f);
    }

    @Test public void contrastKeepsMidGrey() {
        assertEquals(127.5f, ColorAdjust.apply(ColorAdjust.contrast(1.5f), 127.5f, 127.5f, 127.5f)[1], 0.01f);
    }

    @Test public void saturationZeroIsGrey() {
        float[] o = ColorAdjust.apply(ColorAdjust.saturation(0), 200, 40, 10);
        assertEquals(o[0], o[1], 0.01f);
        assertEquals(o[1], o[2], 0.01f);
    }

    @Test public void warmthRaisesRedAndLowersBlue() {
        float[] o = ColorAdjust.apply(ColorAdjust.warmth(1), 100, 100, 100);
        assertTrue(o[0] > 100 && o[2] < 100);
        assertEquals(100f, o[1], 0.01f);
    }

    @Test public void hueRotationOfZeroIsIdentity() {
        assertMatrix(ColorAdjust.identity(), ColorAdjust.hueRotate(0));
    }

    @Test public void strengthZeroIsIdentity() {
        for(LookCatalog.Look l : LookCatalog.all())
            assertMatrix(ColorAdjust.identity(), ColorAdjust.lerp(ColorAdjust.identity(), LookCatalog.matrix(l), 0f));
    }

    @Test public void catalogIsComplete() {
        assertEquals(25, LookCatalog.all().size());
        int n = 0;
        for(int i=0;i<LookCatalog.N_CATEGORIES;i++) {
            assertFalse(LookCatalog.inCategory(i).isEmpty());
            n += LookCatalog.inCategory(i).size();
        }
        assertEquals(25, n);
        float[] o = ColorAdjust.apply(LookCatalog.matrix(LookCatalog.byId("m1")), 200, 40, 10);
        assertEquals(o[0], o[2], 0.01f);
    }

    private static byte[] jpeg() throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(new byte[]{(byte)0xFF,(byte)0xD8});
        seg(o, 0xE0, "JFIF\0data");
        seg(o, 0xE1, "Exif\0\0GPSSECRET");
        seg(o, 0xE1, "http://ns.adobe.com/xap/1.0/\0SECRET");
        seg(o, 0xE2, "ICC_PROFILE\0colour");
        seg(o, 0xED, "Photoshop 3.0\0SECRET");
        seg(o, 0xFE, "SECRET comment");
        seg(o, 0xDB, "qtable");
        seg(o, 0xDA, "scan");
        o.write(new byte[]{1,2,(byte)0xFF,0,3,(byte)0xFF,(byte)0xD3,4});
        o.write(new byte[]{(byte)0xFF,(byte)0xD9});
        o.write("TRAILER SECRET".getBytes("ISO-8859-1"));
        return o.toByteArray();
    }

    private static void seg(ByteArrayOutputStream o, int m, String s) throws Exception {
        byte[] b = s.getBytes("ISO-8859-1");
        o.write(0xFF); o.write(m); o.write((b.length+2)>>8); o.write((b.length+2)&255); o.write(b);
    }

    @Test public void stripperRemovesMetadataOnly() throws Exception {
        String r = new String(JpegMetadataStripper.strip(jpeg()), "ISO-8859-1");
        assertFalse(r.contains("SECRET"));
        assertTrue(r.contains("ICC_PROFILE"));
        assertTrue(r.contains("qtable"));
        assertTrue(r.contains("JFIF"));
        assertTrue(r.endsWith("ÿÙ"));
        assertTrue(r.contains("\u0001\u0002ÿ\u0000\u0003ÿÓ\u0004"));
    }

    @Test(expected = java.io.IOException.class) public void stripperRejectsOtherFiles() throws Exception {
        JpegMetadataStripper.strip(new byte[]{1,2,3,4});
    }

    @Test public void sharperFrameWins() {
        int[] flat = new int[100], busy = new int[100];
        for(int i=0;i<100;i++) {
            flat[i] = 100;
            busy[i] = (i*7)%2 == 0 ? 0 : 255;
        }
        double a = Sharpness.laplacianVariance(flat, 10, 10), b = Sharpness.laplacianVariance(busy, 10, 10);
        assertTrue(b > a);
        assertArrayEquals(new int[]{1, 3, 4}, Sharpness.bestOfPairs(new double[]{a, b, a, b, b, a}));
    }

    @Test public void seriesNames() {
        assertEquals(SeriesName.Kind.ORIGINAL, SeriesName.parse("IMG_20261105_101500_2.jpg").kind);
        assertEquals("IMG_20261105_101500", SeriesName.parse("IMG_20261105_101500_2.dng").base);
        assertEquals(SeriesName.Kind.RESULT, SeriesName.parse("IMG_20261105_101500_HDR.jpg").kind);
        assertEquals(SeriesName.Kind.VARIANT, SeriesName.parse("IMG_20261105_101500_HDR_V1777.jpg").kind);
        assertEquals("IMG_20261105_101500", SeriesName.parse("IMG_20261105_101500_HDR_V1777.jpg").base);
        assertEquals("IMG_a_HDR_V5.jpg", SeriesName.variantName("IMG_a_HDR.jpg", 5));
        assertEquals("IMG_a_HDR_V6.jpg", SeriesName.variantName("IMG_a_HDR_V5.jpg", 6));
    }

    @Test public void coordinates() {
        assertArrayEquals(new double[]{54.08, 12.13}, GeoCoord.parse("54.08, 12.13"), 1e-9);
        assertArrayEquals(new double[]{54.08, 12.13}, GeoCoord.parse("54,08 12,13"), 1e-9);
        assertArrayEquals(new double[]{54.08, 12.13}, GeoCoord.parse("54,08; 12,13"), 1e-9);
        assertArrayEquals(new double[]{54.08, -12.13}, GeoCoord.parse("54.08,-12.13"), 1e-9);
        assertArrayEquals(new double[]{54.08, 12.13}, GeoCoord.parse(GeoCoord.format(54.08, 12.13)), 1e-9);
        assertNull(GeoCoord.parse("91, 0"));
        assertNull(GeoCoord.parse("hallo"));
        assertNull(GeoCoord.parse(""));
    }

    @Test public void tileMaths() {
        assertEquals(0.5, TileMath.lonToX(0), 1e-12);
        assertEquals(0.5, TileMath.latToY(0), 1e-12);
        assertEquals(54.08, TileMath.yToLat(TileMath.latToY(54.08)), 1e-9);
        assertEquals(12.13, TileMath.xToLon(TileMath.lonToX(12.13)), 1e-9);
        assertEquals(3, TileMath.wrap(-1, 2));
        assertEquals(0, TileMath.wrap(4, 2));
        assertEquals("https://t/1/2/3.png", TileMath.tileUrl("https://t/{z}/{x}/{y}.png", 1, 2, 3));
        assertFalse(TileMath.isValidTemplate("http://t/{z}/{x}/{y}.png"));
    }

    @Test public void tilesAreKeptAtLeastSevenDays() {
        long now = 1000000L, week = TileMath.MIN_CACHE_MS;
        assertEquals(now+week, TileMath.expiry("max-age=60", 0, now));
        assertEquals(now+week*2000L/1000L, TileMath.expiry("public, max-age=" + week*2/1000, 0, now));
        assertEquals(now+week, TileMath.expiry(null, 0, now));
    }

    private static PhotoItem item(long id, String name, long date, String place) {
        PhotoItem p = new PhotoItem();
        p.id = id; p.name = name; p.date = date; p.place = place;
        return p;
    }

    @Test public void sortingAndSeriesHiding() {
        List<PhotoItem> l = new ArrayList<>(Arrays.asList(item(1, "b.jpg", 10, null), item(2, "a.jpg", 30, "Ostsee"), item(3, "c.jpg", 20, "Alpen")));
        PhotoItem.sort(l, PhotoItem.Sort.NEWEST);
        assertEquals(2, l.get(0).id);
        PhotoItem.sort(l, PhotoItem.Sort.OLDEST);
        assertEquals(1, l.get(0).id);
        PhotoItem.sort(l, PhotoItem.Sort.NAME);
        assertEquals(2, l.get(0).id);
        PhotoItem.sort(l, PhotoItem.Sort.PLACE);
        assertEquals(3, l.get(0).id);
        assertEquals(1, l.get(2).id);
        List<PhotoItem> s = Arrays.asList(item(1, "IMG_a_0.jpg", 1, null), item(2, "IMG_a_HDR.jpg", 1, null), item(3, "IMG_b_0.jpg", 1, null));
        assertEquals(2, PhotoItem.hideSeriesOriginals(s).size());
        assertEquals("a b", PhotoItem.normalizeTag("  a   b "));
    }

    @Test public void zonesFollowTheScene() {
        double[] e = ZoneMeter.exposures(0.8, 0.18, 0.02);
        assertTrue(e[0] < 0);
        assertEquals(0.0, e[1], 0.01);
        assertTrue(e[2] > 1.5);
        assertTrue(e[0] < e[1] && e[1] < e[2]);
    }

    @Test public void zonesKeepASpreadAndALimit() {
        double[] flat = ZoneMeter.exposures(0.18, 0.18, 0.18);
        assertTrue(flat[1]-flat[0] >= ZoneMeter.MIN_SPREAD-1e-9);
        assertTrue(flat[2]-flat[1] >= ZoneMeter.MIN_SPREAD-1e-9);
        double[] dark = ZoneMeter.exposures(0.0, 0.0, 0.0);
        assertTrue(dark[2] <= ZoneMeter.MAX_STOPS+ZoneMeter.MIN_SPREAD);
        assertTrue(dark[0] < dark[1] && dark[1] < dark[2]);
        double[] clipped = ZoneMeter.exposures(1.0, 0.9, 0.5);
        assertTrue(clipped[0] < -1.0);
        assertTrue(clipped[0] < clipped[1] && clipped[1] < clipped[2]);
    }

    @Test public void linearLightConversion() {
        assertEquals(0.0, ZoneMeter.toLinear(0), 1e-9);
        assertEquals(1.0, ZoneMeter.toLinear(1), 1e-9);
        assertEquals(0.214, ZoneMeter.toLinear(0.5), 0.001);
    }

    private static int[] scene(int w, int h, int dx, int dy, double gain) {
        java.util.Random r = new java.util.Random(7);
        int[] base = new int[(w+40)*(h+40)];
        for(int i=0;i<base.length;i++)
            base[i] = 40+r.nextInt(150);
        // smooth so it behaves like a photo
        int[] s = new int[w*h];
        for(int y=0;y<h;y++) {
            for(int x=0;x<w;x++) {
                int sum = 0;
                for(int j=0;j<4;j++)
                    for(int i=0;i<4;i++)
                        sum += base[(y+20+dy+j-2)*(w+40)+x+20+dx+i-2];
                s[y*w+x] = (int)Math.min(255, sum/16*gain);
            }
        }
        return s;
    }

    @Test public void alignmentFindsTheShiftAcrossExposures() {
        int[] a = scene(160, 120, 0, 0, 1.0);
        int[] b = scene(160, 120, 5, -3, 1.6);
        int[] s = FrameAnalysis.align(a, b, 160, 120);
        assertEquals(-5, s[0]);
        assertEquals(3, s[1]);
    }

    private static int[] blur(int[] a, int w, int h) {
        int[] r = a.clone();
        for(int y=1;y<h-1;y++)
            for(int x=1;x<w-1;x++)
                r[y*w+x] = (a[y*w+x]*2+a[y*w+x-1]+a[y*w+x+1]+a[y*w+x-w]+a[y*w+x+w])/6;
        return r;
    }

    @Test public void analysisGroupsExposuresAndPrefersTheSharpFrame() {
        int w = 160, h = 120;
        int[] dark = scene(w, h, 0, 0, 0.4), bright = scene(w, h, 0, 0, 2.0), mid = scene(w, h, 0, 0, 1.0);
        List<int[]> l = Arrays.asList(blur(blur(dark, w, h), w, h), dark, mid, mid.clone(), bright, blur(blur(bright, w, h), w, h));
        List<FrameAnalysis.Frame> f = FrameAnalysis.analyze(l, w, h);
        assertEquals(f.get(0).group, f.get(1).group);
        assertEquals(f.get(2).group, f.get(3).group);
        assertTrue(f.get(1).group < f.get(2).group && f.get(2).group < f.get(4).group);
        boolean[] on = FrameAnalysis.recommend(f);
        assertTrue(on[1]);
        assertFalse(on[0]);
        assertTrue(on[4]);
        assertFalse(on[5]);
        int chosen = 0;
        for(boolean b : on)
            chosen += b ? 1 : 0;
        assertEquals(3, chosen);
    }

    @Test public void movementIsReported() {
        int w = 160, h = 120;
        List<int[]> calm = Arrays.asList(scene(w, h, 0, 0, 1.0), scene(w, h, 0, 0, 1.0), scene(w, h, 0, 0, 1.0));
        List<FrameAnalysis.Frame> f = FrameAnalysis.analyze(calm, w, h);
        assertEquals(0, FrameAnalysis.movementLevel(f, new boolean[]{true, true, true}));
        List<int[]> moved = Arrays.asList(scene(w, h, 0, 0, 1.0), scene(w, h, 0, 0, 1.0), scene(w, h, 6, 4, 1.0));
        f = FrameAnalysis.analyze(moved, w, h);
        assertEquals(2, FrameAnalysis.movementLevel(f, new boolean[]{true, true, true}));
    }

    @Test public void originalsAreOnlyDeletedWhenSafe() {
        assertTrue(OriginalsPolicy.deleteOriginals(false, true));
        assertFalse(OriginalsPolicy.deleteOriginals(false, false));
        assertFalse(OriginalsPolicy.deleteOriginals(true, true));
    }

    @Test public void originalsOverviewShowsOneEntryPerSeries() {
        List<PhotoItem> s = new ArrayList<>();
        for(String n : new String[]{"IMG_a_1.jpg", "IMG_a_0.jpg", "IMG_b_0.jpg", "IMG_a_0.dng"}) {
            PhotoItem p = item(s.size(), n, 1, null);
            p.mime = n.endsWith("jpg") ? "image/jpeg" : "image/x-adobe-dng";
            s.add(p);
        }
        List<PhotoItem> r = PhotoItem.onePerSeries(s);
        assertEquals(2, r.size());
        assertEquals("IMG_a_0.jpg", r.get(0).name);
    }

    private static int[] toned(int[] a, double gamma, int seed) {
        java.util.Random r = new java.util.Random(seed);
        int[] o = new int[a.length];
        for(int i=0;i<a.length;i++) {
            double v = 255.0*Math.pow(a[i]/255.0, gamma)+r.nextGaussian()*2.0;
            o[i] = (int)Math.max(0, Math.min(255, v));
        }
        return o;
    }

    private static int marked(int[] m) {
        int n = 0;
        for(int v : m)
            n += v > 0 ? 1 : 0;
        return n;
    }

    @Test public void sameSceneIsNotMarkedAcrossExposures() {
        int w = 160, h = 120;
        int[] a = scene(w, h, 0, 0, 1.0);
        for(double gamma : new double[]{0.5, 0.7, 1.4, 2.0}) {
            int[] m = FrameAnalysis.heat(a, toned(a, gamma, 3), w, h, 0, 0);
            assertTrue("gamma " + gamma + ": " + marked(m), marked(m) < w*h/200);
        }
    }

    @Test public void sceneWithHardEdgesIsNotMarkedAfterAShift() {
        int w = 160, h = 120;
        int[] a = new int[w*h], b = new int[w*h];
        for(int y=0;y<h;y++) {
            for(int x=0;x<w;x++) {
                a[y*w+x] = ((x/20+y/20)%2 == 0) ? 60 : 180;
                b[y*w+x] = (((x+1)/20+y/20)%2 == 0) ? 90 : 230; // one pixel left over after alignment
            }
        }
        int[] m = FrameAnalysis.heat(a, b, w, h, 0, 0);
        assertTrue(String.valueOf(marked(m)), marked(m) < w*h/100);
    }

    @Test public void aMovedObjectIsMarked() {
        int w = 160, h = 120;
        int[] a = scene(w, h, 0, 0, 1.0), b = toned(a, 0.7, 5);
        for(int y=40;y<80;y++)
            for(int x=60;x<110;x++)
                b[y*w+x] = 20+(x%2)*5;
        int[] m = FrameAnalysis.heat(a, b, w, h, 0, 0);
        int inside = 0;
        for(int y=44;y<76;y++)
            for(int x=64;x<106;x++)
                inside += m[y*w+x] > 0 ? 1 : 0;
        assertTrue(String.valueOf(inside), inside > 32*42/2);
        assertTrue(marked(m)-inside < 40*50/2);
    }

    private static int[] landscape(int w, int h) {
        int[] l = new int[w*h];
        java.util.Random r = new java.util.Random(1);
        for(int y=0;y<h;y++) {
            for(int x=0;x<w;x++) {
                int v = y < h/3 ? 225 : y < 2*h/3 ? 120+((x/3+y/3)%2)*40 : 18;
                l[y*w+x] = v+r.nextInt(5);
            }
        }
        return l;
    }

    @Test public void zonesAreProposedFromThePicture() {
        int w = 96, h = 128;
        float[][] z = ZoneFinder.find(landscape(w, h), w, h);
        assertNotNull(z);
        assertTrue("lights " + z[0][1], z[0][1] < 0.4f);
        assertTrue("mids " + z[1][1], z[1][1] > 0.3f && z[1][1] < 0.72f);
        assertTrue("shadows " + z[2][1], z[2][1] > 0.6f);
        for(int i=0;i<3;i++)
            for(int j=i+1;j<3;j++)
                assertTrue(Math.hypot(z[i][0]-z[j][0], z[i][1]-z[j][1]) > 0.15);
    }

    @Test public void aFlatPictureGetsNoProposal() {
        int[] flat = new int[96*128];
        java.util.Arrays.fill(flat, 120);
        assertNull(ZoneFinder.find(flat, 96, 128));
    }

    @Test public void mapGroupsNearbyPoints() {
        double[] x = {0.5, 0.50001, 0.9}, y = {0.5, 0.50001, 0.1};
        List<MapClusters.Cluster> c = MapClusters.build(x, y, 256*1024, 48);
        assertEquals(2, c.size());
        assertEquals(2, c.get(0).members.size());
        assertEquals(3, MapClusters.build(x, y, 256.0*(1<<22), 48).size());
    }

    @Test public void mapShowsEachShotOnce() {
        List<PhotoItem> l = new ArrayList<>();
        for(String n : new String[]{"IMG_a_HDR_V1.jpg", "IMG_a_HDR.jpg", "IMG_a_0.jpg", "IMG_b.jpg"}) {
            PhotoItem p = item(l.size(), n, 1, null);
            p.lat = 54; p.lon = 12; p.bucket = "OpenBracket";
            l.add(p);
        }
        l.get(3).bucket = "Originale";
        List<PhotoItem> m = PhotoItem.forMap(l, "Originale");
        assertEquals(1, m.size());
        assertEquals("IMG_a_HDR.jpg", m.get(0).name);
    }

    private static int[] fill(int w, int h, int argb) {
        int[] p = new int[w*h];
        java.util.Arrays.fill(p, argb);
        return p;
    }

    private static int mapOne(int argb, int tone, float amount) {
        int[] grid = fill(16, 16, argb), row = fill(16, 1, argb);
        new SuperHdr.Mapper(SuperHdr.prepare(grid, 16, 16), tone, amount, 16, 1).row(row, 0);
        return row[8];
    }

    private static int channelSum(int p) {
        return ((p>>16)&255)+((p>>8)&255)+(p&255);
    }

    private static int spread(int p) {
        int r = (p>>16)&255, g = (p>>8)&255, b = p&255;
        return Math.max(r, Math.max(g, b))-Math.min(r, Math.min(g, b));
    }

    @Test public void superHdrAmountZeroKeepsPixels() {
        int dark = 0xFF302418;
        assertEquals(dark, mapOne(dark, SuperHdr.OPEN, 0f));
    }

    @Test public void superHdrOpenLiftsShadowsAboveDeep() {
        int dark = 0xFF302418;
        int open = mapOne(dark, SuperHdr.OPEN, 1f), deep = mapOne(dark, SuperHdr.DEEP, 1f);
        assertTrue(channelSum(open) > channelSum(dark)*13/10);
        assertTrue(channelSum(open) > channelSum(deep));
    }

    @Test public void superHdrPushesColourAndKeepsGreyAndAlpha() {
        int muted = 0x80805A40;
        int mapped = mapOne(muted, SuperHdr.DEEP, 1f);
        assertTrue(spread(mapped) > spread(muted)*14/10);
        assertEquals(0x80, mapped>>>24);
        assertEquals(0, spread(mapOne(0xFF777777, SuperHdr.OPEN, 1f)));
    }

    @Test public void superHdrKeepsHardEdgeWithoutHalo() {
        int w = 64, h = 64;
        int[] p = new int[w*h];
        for(int i=0;i<p.length;i++)
            p[i] = i%w < w/2 ? 0xFF202020 : 0xFFD0D0D0;
        SuperHdr.Base b = SuperHdr.prepare(p, w, h);
        SuperHdr.Mapper m = new SuperHdr.Mapper(b, SuperHdr.OPEN, 1f, w, h);
        int[] row = java.util.Arrays.copyOfRange(p, 32*w, 33*w);
        m.row(row, 32);
        int nearEdge = row[w/2-2]&255, farAway = row[2]&255;
        assertTrue(Math.abs(nearEdge-farAway) < 60); // area stays even up to the edge
    }

    @Test public void colourRowMatchesSinglePixel() {
        int[] row = {0xFF102030};
        float[] m = ColorAdjust.saturation(1.4f);
        ColorAdjust.applyRow(m, row, 1);
        float[] o = ColorAdjust.apply(m, 0x10, 0x20, 0x30);
        assertEquals(Math.round(o[0]), (row[0]>>16)&255);
        assertEquals(0xFF, row[0]>>>24);
    }

    @Test public void firstEntryOfOneLensIsPrimary() {
        boolean[] front = {false, false, false, false, true};
        boolean[] logical = {true, false, false, false, false};
        double[] focal = {24, 24, 24.5, 123, 20};
        boolean[] p = LensGroups.primary(front, logical, focal);
        assertFalse(p[0]); assertTrue(p[1]); assertFalse(p[2]); assertTrue(p[3]); assertTrue(p[4]);
    }

    private static int[] bracket(int w, int h, double stops) {
        int[] p = new int[w*h];
        for(int y=0;y<h;y++) {
            for(int x=0;x<w;x++) {
                double light = 0.05*Math.pow(40.0, (double)x/(w-1)); // lights above white at normal exposure
                light *= 1.0+0.2*Math.sin(y*0.5)*Math.sin(x*0.7);
                double v = Math.min(1.0, light*Math.pow(2.0, stops));
                int e = (int)(255*(v <= 0.0031308 ? 12.92*v : 1.055*Math.pow(v, 1/2.4)-0.055)+0.5);
                p[y*w+x] = 0xFF000000|(e<<16)|(e<<8)|e;
            }
        }
        return p;
    }

    private static HdrMerge.Accumulator merged(List<int[]> series, int w, int h, boolean ghosts) {
        HdrMerge.Plan plan = HdrMerge.plan(series, w, h, ghosts);
        java.nio.FloatBuffer store = java.nio.ByteBuffer.allocateDirect(w*h*16).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
        HdrMerge.Accumulator a = new HdrMerge.Accumulator(plan, w, h, store);
        HdrMerge.Accumulator.Worker worker = a.worker();
        int[] row = new int[w];
        for(int i=0;i<series.size();i++) {
            for(int y=0;y<h;y++) {
                System.arraycopy(series.get(i), a.sourceRow(i, y)*w, row, 0, w);
                worker.add(i, row, y);
            }
        }
        for(int y=0;y<h;y++)
            worker.finishRow(y);
        return a;
    }

    @Test public void mergeFindsExposureRatiosAndRestoresHighlights() {
        int w = 96, h = 64;
        List<int[]> series = Arrays.asList(bracket(w, h, -2), bracket(w, h, 0), bracket(w, h, 2));
        HdrMerge.Plan plan = HdrMerge.plan(series, w, h, false);
        assertEquals(1, plan.reference);
        assertEquals(4.0f, plan.gain[0][1], 0.5f);
        assertEquals(0.25f, plan.gain[2][1], 0.05f);
        float[] rgb = new float[w*3];
        merged(series, w, h, false).worker().read(32, rgb);
        double truth = 2.0*(1.0+0.2*Math.sin(32*0.5)*Math.sin((w-1)*0.7));
        assertEquals(truth, rgb[(w-1)*3], truth*0.15); // far above what the normal frame can show
    }

    @Test public void longerSeriesReachesFurtherAndKeepsZones() {
        double[] three = {-2, 0, 2};
        assertArrayEquals(three, ZoneMeter.series(three, 3), 1e-9);
        double[] five = ZoneMeter.series(three, 5);
        assertEquals(-4, five[0], 1e-9);
        assertEquals(0, five[2], 1e-9);
        assertEquals(4, five[4], 1e-9);
        double[] seven = ZoneMeter.series(three, 7);
        assertEquals(-6, seven[0], 1e-9);
        assertEquals(6, seven[6], 1e-9);
        assertEquals(3, ZoneMeter.autoCount(three));
        assertEquals(5, ZoneMeter.autoCount(new double[]{-4, 0, 2}));
    }

    @Test public void recipeSurvivesTextAndBrokenParts() {
        MergeRecipe r = new MergeRecipe();
        r.ownMerger = true;
        r.superTone = SuperHdr.DEEP;
        r.look = "k1";
        r.sliders[2] = 150;
        MergeRecipe back = MergeRecipe.parse(r.toString());
        assertTrue(back.ownMerger);
        assertEquals(SuperHdr.DEEP, back.superTone);
        assertEquals("k1", back.look);
        assertEquals(150, back.sliders[2]);
        assertEquals(70, MergeRecipe.parse("amount=x;nonsense").superAmount);
        assertEquals(6, MergeRecipe.builtIn().length);
        assertTrue(MergeRecipe.night().calmLights);
        MergeRecipe raw = new MergeRecipe();
        raw.raw = true;
        raw.removeSpots = true;
        assertTrue(MergeRecipe.parse(raw.toString()).raw && MergeRecipe.parse(raw.toString()).removeSpots);
    }

    @Test public void toneOperatorsStayInRangeAndKeepOrder() {
        int w = 32;
        float[] small = new float[w*3];
        for(int i=0;i<w*3;i++)
            small[i] = 0.002f*(float)Math.pow(1.25, i/3.0);
        for(int op=0;op<ToneOps.COUNT;op++) {
            ToneOps.Scene scene = new ToneOps.Scene(op, small, w, 1);
            float[] out = new float[w*3];
            new ToneOps.Mapper(scene, w, 1).row(small, 0, out);
            for(int x=0;x<w;x++) {
                assertTrue(out[x*3] >= 0f && out[x*3] <= 1f);
                if( x > 0 )
                    assertTrue("operator "+op, out[x*3] >= out[(x-1)*3]-0.02f);
            }
        }
    }

    private static byte[] texture(int w, int h, int dx, int dy) {
        byte[] l = new byte[w*h];
        java.util.Random r = new java.util.Random(4);
        int[] dots = new int[60];
        for(int i=0;i<dots.length;i++)
            dots[i] = r.nextInt(w*h);
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                int sx = x-dx, sy = y-dy;
                int v = 30 + (int)(20*Math.sin(sx*0.21)*Math.cos(sy*0.17));
                for(int d : dots)
                    if( Math.abs(d%w-sx) < 3 && Math.abs(d/w-sy) < 3 )
                        v = 230;
                l[y*w+x] = (byte)Math.max(0, Math.min(255, v));
            }
        return l;
    }

    @Test public void fineAlignFindsFullResolutionShift() {
        int w = 640, h = 480;
        byte[] ref = texture(w, h, 0, 0), frame = texture(w, h, 7, -5);
        FineAlign.Patches p = FineAlign.choose(ref, w, h, 20);
        assertTrue(p.count() > 0);
        int[] f = FineAlign.refine(ref, frame, w, h, p, FineAlign.exposureTable(1f), 4, -2, 12);
        assertEquals(7, f[0]);
        assertEquals(-5, f[1]);
        assertEquals(1, f[2]);
    }

    @Test public void fineAlignKeepsPredictionWithoutStructure() {
        int w = 200, h = 150;
        byte[] flat = new byte[w*h];
        FineAlign.Patches p = FineAlign.choose(flat, w, h, 10);
        assertEquals(0, p.count());
        assertEquals(0, FineAlign.refine(flat, flat, w, h, p, FineAlign.exposureTable(1f), 3, 2, 8)[2]);
    }

    @Test public void nightTrackerFollowsLightsAndKnowsDarkness() {
        int w = 192, h = 144;
        int[] a = new int[w*h], b = new int[w*h], dark = new int[w*h];
        int[][] lights = {{40, 40}, {150, 30}, {90, 100}};
        for(int[] l : lights) {
            for(int y=-2;y<=2;y++)
                for(int x=-2;x<=2;x++) {
                    a[(l[1]+y)*w+l[0]+x] = 220;
                    b[(l[1]+y+2)*w+l[0]+x-3] = 220;
                }
        }
        int[] points = NightTracker.pick(a, w, h);
        assertEquals(6, points.length);
        int[] off = NightTracker.track(a, b, w, h, points, 8);
        for(int i=0;i<off.length;i+=2) {
            assertEquals(-3, off[i]);
            assertEquals(2, off[i+1]);
        }
        assertEquals(Math.hypot(3, 2), NightTracker.movement(off), 1e-9);
        assertEquals(0, NightTracker.pick(dark, w, h).length);
        assertArrayEquals(new double[]{-4, -2, 0, 0, 0}, NightTracker.evs(5, 2), 1e-9);
    }

    @Test public void fileNamesFollowPatternAndStaySeriesSafe() {
        java.util.Date d = new java.util.GregorianCalendar(2026, 10, 7, 9, 5, 3).getTime();
        assertEquals("IMG_20261107_090503", FileNamer.name(FileNamer.DEFAULT, d, "HDR", "1x"));
        assertEquals("Urlaub-HDR-1x_20261107", FileNamer.name("Urlaub {Modus} {Kamera}_{Datum}", d, "HDR", "1x"));
        assertEquals("Serie_12x", FileNamer.name("Serie_12", d, "", ""));
        assertTrue(FileNamer.isNight("IMG_1" + FileNamer.NIGHT));
        assertEquals(SeriesName.Kind.ORIGINAL, SeriesName.parse("IMG_20261107_090503_NIGHT_4.jpg").kind);
        assertEquals("IMG_20261107_090503_NIGHT", SeriesName.parse("IMG_20261107_090503_NIGHT_4.jpg").base);
    }

    @Test public void dngIsDevelopedWithShadingWhiteBalanceAndColour() throws Exception {
        byte[] file;
        try( java.io.InputStream in = getClass().getResourceAsStream("test.dng") ) {
            assertNotNull(in);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while( (n = in.read(buf)) > 0 )
                o.write(buf, 0, n);
            file = o.toByteArray();
        }
        DngRaw d = new DngRaw(file);
        assertEquals(400, d.width);
        assertEquals(300, d.height);
        assertEquals(90, d.rotation());
        DngRaw.Developer dev = d.developer();
        float[] rgb = new float[d.width*3], level = new float[d.width];
        dev.row(120, rgb, level);
        float[] red = {rgb[85*3], rgb[85*3+1], rgb[85*3+2]};
        assertTrue(red[0] > 6*red[1] && red[0] > 6*red[2]); // test picture: 0.8, 0.1, 0.1
        dev.row(10, rgb, level);
        dev.row(150, rgb, new float[d.width]);
        float centre = rgb[200*3+1];
        dev.row(10, rgb, level);
        float corner = rgb[10*3+1];
        assertEquals(0.067/0.3, corner/centre, 0.02); // shading corrected: as in the test picture
        assertTrue(level[10] > 0f && level[10] < 0.6f);
    }

    @Test public void excludedSpotLeavesEveryFrameAtItsOwnPlace() {
        int w = 40, h = 30;
        List<int[]> frames = Arrays.asList(fill(w, h, 0xFF404040), fill(w, h, 0xFF808080), fill(w, h, 0xFF909090));
        HdrMerge.Plan p = HdrMerge.plan(frames, w, h, false);
        p.shiftX[2] = 3;
        HdrMerge.excludeSpots(p, java.util.Collections.singletonList(new FlareSpots.Spot(0.5f, 0.5f, 0.05f)));
        assertEquals(0f, p.keep[2][15*w+20-6], 1e-6f);
        assertEquals(1f, p.keep[2][15*w+20], 1e-6f);
    }

    @Test public void mergeInfoStepsGroupHalfStops() {
        assertEquals("-2 / 0 (3×) / +1.5", MergeInfo.steps(new float[]{-2.04f, -0.1f, 0f, 0.1f, 1.46f}));
        assertEquals("", MergeInfo.steps(null));
    }

    @Test public void nightStagesFiveByThree() {
        double[] e = NightTracker.stageEvs(5, 3);
        assertEquals(15, e.length);
        assertEquals(-2.0, e[0], 1e-9);
        assertEquals(-2.0, e[2], 1e-9);
        assertEquals(0.0, e[7], 1e-9);
        assertEquals(2.0, e[14], 1e-9);
        assertEquals(-2.0, NightTracker.stageEvs(3, 1)[0], 1e-9);
    }

    @Test public void normalizedTrackingFindsShiftAcrossExposure() {
        int w = 64, h = 48;
        java.util.Random rnd = new java.util.Random(3);
        int[] ref = new int[w*h], cur = new int[w*h];
        for(int i=0;i<ref.length;i++)
            ref[i] = 20 + rnd.nextInt(60);
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                int sx = Math.max(0, Math.min(w-1, x-2)), sy = Math.max(0, Math.min(h-1, y+1));
                cur[y*w+x] = Math.min(255, ref[sy*w+sx]*3); // brighter step, moved by (2, -1)
            }
        float[] cost = new float[1];
        int[] off = NightTracker.trackNormalized(ref, cur, w, h, new int[]{30, 20}, 4, cost);
        assertEquals(2, off[0]);
        assertEquals(-1, off[1]);
        assertTrue(cost[0] < 0.1f);
    }

    @Test public void noiseDoesNotMakeDarkFramesSharp() {
        int w = 96, h = 64;
        java.util.Random rnd = new java.util.Random(5);
        int[] sharp = new int[w*h], blurred = new int[w*h];
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                int v = x > 48 ? 30 : 4;
                sharp[y*w+x] = Math.max(0, v + rnd.nextInt(5)-2);
                int b = x > 52 ? 30 : x < 44 ? 4 : 4 + (x-44)*26/8;
                blurred[y*w+x] = Math.max(0, b + rnd.nextInt(5)-2);
            }
        assertTrue(FrameAnalysis.edgeSharpness(sharp, w, h) > FrameAnalysis.edgeSharpness(blurred, w, h));
    }

    @Test public void stillDarkSceneShowsNoMovement() {
        // dark noisy preview with a few lamps, two frames of the same still scene
        int w = 192, h = 144;
        java.util.Random rnd = new java.util.Random(9);
        int[] a = new int[w*h], b = new int[w*h];
        int[][] lamps = {{30, 40}, {90, 60}, {150, 30}, {60, 110}, {140, 100}};
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                double v = 3;
                for(int[] l : lamps)
                    v += 120*Math.exp(-((x-l[0])*(x-l[0])+(y-l[1])*(y-l[1]))/6.0);
                a[y*w+x] = (int)Math.min(255, Math.max(0, v + rnd.nextGaussian()*2));
                b[y*w+x] = (int)Math.min(255, Math.max(0, v + rnd.nextGaussian()*2));
            }
        float g = NightTracker.stretchGain(a);
        int[] pts = NightTracker.pickStable(a, w, h, new int[0], NightTracker.MAX_POINTS);
        assertTrue(pts.length >= 6);
        float[] cost = new float[pts.length/2];
        int[] off = NightTracker.trackNormalized(NightTracker.stretch(a, g), NightTracker.stretch(b, g), w, h, pts, 6, cost);
        boolean[] out = new boolean[cost.length];
        float[] c = NightTracker.commonShift(off, cost, out);
        assertTrue(c[2] >= 2);
        assertTrue(Math.hypot(c[0], c[1]) < 0.75);
    }

    @Test public void qualityStatsSeeBlurAndClipping() {
        int w = 90, h = 90;
        int[] px = new int[w*h];
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                boolean sharpCell = x >= 30 && x < 60 && y >= 30 && y < 60;
                int v = sharpCell ? ((x+y)%4 < 2 ? 40 : 200) : 120 + (int)(20*Math.sin((x+y)/6.0));
                if( x < 5 )
                    v = 255;
                px[y*w+x] = 0xFF000000|(v<<16)|(v<<8)|v;
            }
        QualityStats q = QualityStats.of(px, w, h);
        assertTrue(q.sharpness[4] > q.sharpness[0]);
        assertTrue(q.centreToEdge < 1.0);
        assertTrue(q.highlightClip > 4.0);
        assertEquals(w*h, q.pixels);
    }

    /** A camera curve that is not sRGB: a softer shoulder, like a phone JPEG. */
    private static double cameraCurve(double lin) {
        double e = lin <= 0.0031308 ? 12.92*lin : 1.055*Math.pow(lin, 1/2.4)-0.055;
        e = Math.min(1.0, Math.max(0.0, e));
        return Math.pow(e, 0.8)*(1.15 - 0.15*e);
    }

    private static double inverseCamera(double v) {
        double lo = 0, hi = 1;
        for(int k=0;k<60;k++) {
            double mid = (lo+hi)/2;
            if( cameraCurve(mid) < v ) lo = mid; else hi = mid;
        }
        return lo;
    }

    @Test public void responseCurveLearnsCameraCurveFromSeries() {
        int w = 160, h = 120;
        java.util.Random rnd = new java.util.Random(4);
        double[] scene = new double[w*h];
        for(int i=0;i<scene.length;i++) {
            int x = i%w, y = i/w;
            scene[i] = 0.002*Math.pow(300, x/(double)w) * (0.6 + 0.4*Math.sin(y/5.0)) * (0.8 + 0.4*rnd.nextDouble());
        }
        double[] evs = {-3, -1.5, 0, 1.5, 3};
        java.util.List<int[]> frames = new java.util.ArrayList<>();
        double[] known = new double[evs.length];
        for(int f=0;f<evs.length;f++) {
            known[f] = Math.pow(2, evs[f]);
            int[] px = new int[w*h];
            for(int i=0;i<px.length;i++) {
                int v = (int)Math.round(255*cameraCurve(Math.min(1.0, scene[i]*known[f])));
                px[i] = 0xFF000000|(v<<16)|(v<<8)|v;
            }
            frames.add(px);
        }
        float[] g = ResponseCurve.learn(frames, w, h, new int[5], new int[5], known);
        assertNotNull(g);
        double truth = inverseCamera(200/255.0)/inverseCamera(100/255.0);
        double learned = g[200]/(double)g[100];
        double srgb = ZoneMeter.toLinear(200/255.0)/ZoneMeter.toLinear(100/255.0);
        assertEquals(truth, learned, truth*0.1);
        assertTrue(Math.abs(learned-truth) < Math.abs(srgb-truth));
        HdrMerge.Plan p = HdrMerge.plan(frames, w, h, false, false, known);
        assertTrue(p.learnedCurve());
        assertEquals("-3 / -1.5 / 0 / +1.5 / +3", MergeInfo.steps(MergeInfo.evs(p)));
    }

    @Test public void fineAlignFindsFractionOfPixel() {
        int w = 200, h = 160;
        byte[] ref = new byte[w*h], frame = new byte[w*h];
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                ref[y*w+x] = (byte)(128 + 100*Math.sin(x/4.0)*Math.cos(y/5.0));
                double sx = x - 2.4, sy = y + 1.25; // frame point (x+2.4, y-1.25) shows reference (x, y)
                frame[y*w+x] = (byte)(128 + 100*Math.sin(sx/4.0)*Math.cos(sy/5.0));
            }
        FineAlign.Patches p = FineAlign.choose(ref, w, h, 8);
        int[] t = new int[256];
        for(int i=0;i<256;i++)
            t[i] = i;
        int[] f = FineAlign.refine(ref, frame, w, h, p, t, 0, 0, 6);
        assertEquals(1, f[2]);
        assertEquals(2.4, f[0] + f[3]/16.0, 0.25);
        assertEquals(-1.25, f[1] + f[4]/16.0, 0.25);
    }

    @Test public void autoSelectLeavesOutRedAreasBlurAndMotion() {
        java.util.List<FrameAnalysis.Frame> fs = new java.util.ArrayList<>();
        double[][] v = {{0, 90, 0.5}, {0, 88, 9.0}, {1, 95, 0}, {1, 40, 1.0}, {2, 80, 1.2}, {2, 82, 0.8}};
        for(int i=0;i<v.length;i++) {
            FrameAnalysis.Frame f = new FrameAnalysis.Frame();
            f.index = i;
            f.group = (int)v[i][0];
            f.sharpness = v[i][1];
            f.difference = v[i][2];
            f.reference = i == 2;
            fs.add(f);
        }
        FrameAnalysis.Selection s = FrameAnalysis.autoSelect(fs, new float[]{0, 0, 0, 0, 2f, 0});
        assertTrue(s.on[0]);
        assertFalse(s.on[1]); // large red area
        assertTrue(s.on[2]);
        assertFalse(s.on[3]); // blurred
        assertFalse(s.on[4]); // moved
        assertTrue(s.on[5]);
        assertEquals(1, s.byDifference);
        assertEquals(1, s.byBlur);
        assertEquals(1, s.byMotion);
    }

    @Test public void rawPlanPicksThreeStepsAndLimitsRawOnly() {
        double[] evs = NightTracker.stageEvs(5, 3);
        boolean[] m = RawPlan.mask(evs, RawPlan.MIX);
        assertArrayEquals(new int[]{1, 7, 13}, RawPlan.frames(m)); // middle frame of the darkest, middle and brightest step
        assertEquals(0, RawPlan.frames(RawPlan.mask(evs, RawPlan.JPEG)).length);
        assertEquals(15, RawPlan.frames(RawPlan.mask(evs, RawPlan.RAW)).length);
        assertArrayEquals(new int[]{0, 2, 4}, RawPlan.frames(RawPlan.mask(new double[]{-3, -1.5, 0, 1.5, 3}, "mix")));
        assertArrayEquals(new int[]{0, 1, 2}, RawPlan.frames(RawPlan.mask(new double[]{-2, 0, 2}, null)));
        assertArrayEquals(new int[]{5, 1}, RawPlan.nightShape(7, 3, RawPlan.RAW));
        assertArrayEquals(new int[]{7, 3}, RawPlan.nightShape(7, 3, RawPlan.MIX));
    }

    @Test public void rawMatchFollowsTheJpegCurveAndColour() {
        int n = 6000;
        int[] jpeg = new int[n], raw = new int[n];
        float[] lin = new float[256];
        for(int v=0;v<256;v++)
            lin[v] = RawMatch.decode(v);
        java.util.Random rnd = new java.util.Random(3);
        float[] colour = {1.1f, 1f, 0.8f};
        for(int i=0;i<n;i++) {
            float v = (float)Math.pow(2, -9 + 8.5*rnd.nextDouble());
            float tone = v < 0.02f ? 0.4f : 1.25f; // dark shadows pressed down, middle tones lifted
            int p = 0xFF000000, q = 0xFF000000;
            for(int c=0;c<3;c++) {
                float tint = 0.7f + 0.6f*rnd.nextFloat(); // coloured pixels, so the colour matrix is defined
                p |= DngRaw.encode8(Math.min(1f, v*tint*tone*colour[c]))<<(16-8*c);
                q |= DngRaw.encode8(v*tint)<<(16-8*c);
            }
            jpeg[i] = p;
            raw[i] = q;
        }
        RawMatch.Curve k = RawMatch.curve(jpeg, raw, lin);
        float[] mid = {0.1f, 0.1f, 0.1f};
        k.apply(mid);
        assertEquals(0.125f*colour[0], mid[0], 0.015f);
        assertEquals(0.125f*colour[2], mid[2], 0.015f);
        float[] deep = {0.005f, 0.005f, 0.005f};
        k.apply(deep);
        assertEquals(0.002f, deep[1], 0.0006f);
    }

    @Test public void nightViewGainAndSceneFactor() {
        assertEquals(1f, NightView.viewGain(120), 0f);
        assertEquals(3f, NightView.viewGain(30), 0.01f);
        assertEquals(4f, NightView.viewGain(5), 0f);
        assertEquals(1f, NightView.sceneFactor(60), 0f);
        assertEquals(4f, NightView.sceneFactor(10), 0f); // lamp metered: two stops more for the scene
        float f = NightView.sceneFactor(30);
        assertTrue("factor " + f, f > 1.8f && f < 2.6f);
        assertEquals(12, NightView.median(new int[]{10, 12, 50}));
    }

    @Test public void warpAlignFindsTurnAndShift() {
        int w = 1200, h = 900;
        java.util.Random rnd = new java.util.Random(11);
        // texture of soft blobs
        float[] tex = new float[w*h];
        for(int k=0;k<1500;k++) {
            int cx = rnd.nextInt(w), cy = rnd.nextInt(h), r = 4 + rnd.nextInt(14);
            float v = 40 + rnd.nextInt(180);
            for(int y=Math.max(0, cy-r);y<Math.min(h, cy+r);y++)
                for(int x=Math.max(0, cx-r);x<Math.min(w, cx+r);x++)
                    if( (x-cx)*(x-cx)+(y-cy)*(y-cy) < r*r )
                        tex[y*w+x] = v;
        }
        byte[] ref = new byte[w*h], frame = new byte[w*h];
        int[] frameArgb = new int[w*h];
        double angle = Math.toRadians(0.8), ca = Math.cos(angle), sa = Math.sin(angle);
        // frame point = turned reference point plus a shift of (-12, 37)
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++)
                ref[y*w+x] = (byte)Math.round(tex[y*w+x]);
        for(int y=0;y<h;y++)
            for(int x=0;x<w;x++) {
                // inverse: which reference point lands at frame (x, y)
                double dx = x+12 - w/2.0, dy = y-37 - h/2.0;
                double rx = ca*dx + sa*dy + w/2.0, ry = -sa*dx + ca*dy + h/2.0;
                int ix = (int)Math.round(rx), iy = (int)Math.round(ry);
                int v = ix >= 0 && iy >= 0 && ix < w && iy < h ? Math.round(tex[iy*w+ix]) : 0;
                frame[y*w+x] = (byte)v;
                frameArgb[y*w+x] = 0xFF000000 | (v<<16) | (v<<8) | v;
            }
        int[] table = FineAlign.exposureTable(1f);
        WarpAlign.Field f = WarpAlign.measure(ref, frame, w, h, table, -12, 37, 64);
        WarpAlign.Warp warp = WarpAlign.fit(f, w, h, -12, 37);
        assertTrue("tiles " + warp.used + "/" + warp.tiles, warp.used > 50);
        assertTrue(warp.bent());
        // at the corners the motion differs from the centre by the turn: about 0.8 degrees of 750 pixels
        assertTrue("bend " + warp.bend(w, h), warp.bend(w, h) > 5 && warp.bend(w, h) < 15);
        for(double[] p : new double[][]{{100, 100}, {1100, 100}, {100, 800}, {1100, 800}, {600, 450}}) {
            double dx = p[0]-w/2.0, dy = p[1]-h/2.0;
            double fx = ca*dx - sa*dy + w/2.0 - 12, fy = sa*dx + ca*dy + h/2.0 + 37;
            assertEquals(fx, p[0] + warp.dx(p[0], p[1]), 1.0);
            assertEquals(fy, p[1] + warp.dy(p[0], p[1]), 1.0);
        }
        int[] row = new int[w];
        float[] keep = new float[w];
        WarpAlign.row(frameArgb, w, h, warp, 450, row, keep);
        int diff = 0, n = 0;
        for(int x=100;x<w-100;x++) {
            diff += Math.abs(((row[x]>>8)&255) - (ref[450*w+x]&255));
            n++;
        }
        assertTrue("mean difference " + diff/(double)n, diff/(double)n < 12);
        // the plain shift leaves the corners far off: the warp is needed
        assertEquals(1f, keep[600], 0f);
    }

    @Test public void robustKeepsNoiseAndDropsMotion() {
        assertEquals(1f, Robust.weight(0.2f, 0.22f, 1f), 0f); // noise
        assertEquals(0f, Robust.weight(0.2f, 0.6f, 1f), 0f); // a car passing
        assertEquals(1f, Robust.weight(0.002f, 0.012f, 16f), 0f); // dark frame lifted 4 stops: more tolerance
        assertTrue(Robust.weight(0.3f, 0.42f, 1f) > 0f && Robust.weight(0.3f, 0.42f, 1f) < 1f);
    }

    @Test public void twilightSeriesAreRecognisedOldAndNew() {
        assertTrue(FileNamer.isNight("IMG_20261128_201500" + FileNamer.TWILIGHT));
        assertTrue(FileNamer.isNight("IMG_20261108_202637_NIGHT")); // series up to 0.5.4
        assertFalse(FileNamer.isNight("IMG_20261128_201500"));
        // a pattern that ends in the mark itself gets an x, so a plain photo is never taken for a series
        assertEquals("ABC_TWILIGHTx", FileNamer.name("ABC_TWILIGHT", new java.util.Date(), null, null));
    }
}
