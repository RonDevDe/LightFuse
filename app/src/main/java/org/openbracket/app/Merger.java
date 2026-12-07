/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import net.sourceforge.opencamera.HDRProcessor;
import net.sourceforge.opencamera.HDRProcessorException;

import org.openbracket.core.DngRaw;
import org.openbracket.core.FineAlign;
import org.openbracket.core.FlareSpots;
import org.openbracket.core.HdrMerge;
import org.openbracket.core.NightDenoise;
import org.openbracket.core.MergeRecipe;
import org.openbracket.core.SuperHdr;
import org.openbracket.core.ToneOps;
import org.openbracket.core.Robust;
import org.openbracket.core.WarpAlign;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Runs the HDR engine of Open Camera on any choice of frames, sorted by brightness inside. */
final class Merger {
    private Merger() { }

    enum Tone {
        NATURAL(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_REINHARD),
        FILMIC(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_ACES),
        BRIGHT(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_EXPONENTIAL),
        DETAIL(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_REINHARD), // this and below: own merger only
        SHADOWS(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_REINHARD),
        CLEAR(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_REINHARD),
        NIGHT(HDRProcessor.TonemappingAlgorithm.TONEMAPALGORITHM_REINHARD);
        final HDRProcessor.TonemappingAlgorithm algorithm;
        Tone(HDRProcessor.TonemappingAlgorithm a) { algorithm = a; }
    }

    /** Merges the bitmaps; they are consumed. A single frame is returned as it is. */
    static Bitmap merge(Context c, List<Bitmap> bitmaps, Tone tone) throws HDRProcessorException {
        List<Bitmap> list = new ArrayList<>(bitmaps);
        if( list.size() == 1 )
            return list.get(0);
        HDRProcessor p = new HDRProcessor(c, false);
        try {
            p.processHDR(list, true, null, false, null, 0.5f, 4, true, tone.algorithm, HDRProcessor.DROTonemappingAlgorithm.DROALGORITHM_GAINGAMMA);
        }
        finally {
            p.onDestroy();
        }
        return list.get(0);
    }

    /** Edge limit for full size merging, chosen so the frames fit into the free memory. 0 means no limit. */
    static int edgeLimit(Context c, int width, int height, int frames) {
        ActivityManager am = (ActivityManager)c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(m);
        long available = m.availMem/2;
        long needed = 4L*width*height*(frames+1);
        if( needed <= available )
            return 0;
        double scale = Math.sqrt((double)available/needed);
        return Math.max(1024, (int)(Math.max(width, height)*scale));
    }

    static Bitmap mergeFull(Context c, List<Uri> frames, Tone tone) throws IOException, HDRProcessorException {
        int[] size = MediaRepo.size(c, frames.get(0));
        int limit = edgeLimit(c, size[0], size[1], frames.size());
        List<Bitmap> bitmaps = new ArrayList<>();
        try {
            for(Uri u : frames) {
                Bitmap b = MediaRepo.decodeEditable(c, u, limit);
                if( b == null )
                    throw new IOException("cannot read frame");
                bitmaps.add(b);
            }
        }
        catch(IOException | RuntimeException | OutOfMemoryError e) {
            for(Bitmap b : bitmaps)
                b.recycle();
            throw e;
        }
        return merge(c, bitmaps, tone);
    }

    /** The chosen filter for the path without own merger. Consumes the bitmap. */
    static Bitmap withSuper(Bitmap in, MergeRecipe r) {
        if( r.superTone == 0 || r.superAmount == 0 )
            return in;
        Bitmap out = EditActivity.styled(in, EditActivity.superBase(in), r.superTone, r.superAmount/100f, null);
        in.recycle();
        return out;
    }

    private interface RowWork {
        void run(int from, int to) throws IOException;
    }

    private static void rows(ExecutorService pool, int threads, int height, RowWork work) throws IOException {
        List<Future<Void>> jobs = new ArrayList<>();
        for(int t=0;t<threads;t++) {
            final int from = height*t/threads, to = height*(t+1)/threads;
            jobs.add(pool.submit(() -> {
                work.run(from, to);
                return null;
            }));
        }
        try {
            for(Future<Void> j : jobs)
                j.get();
        }
        catch(InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted");
        }
        catch(ExecutionException e) {
            if( e.getCause() instanceof OutOfMemoryError )
                throw (OutOfMemoryError)e.getCause();
            throw new IOException(e.getCause());
        }
    }

    private interface Frames {
        Bitmap get(int index) throws IOException;
        void done(Bitmap b);
    }

    /** Picture of the own merger and what happened on the way. */
    static final class Result {
        Bitmap bitmap;
        int unaligned, spots;
        float[] evs; // steps of the frames, null for the Open Camera merge
        Bitmap[] variants; // one per asked tone method, for the automatic choice
    }

    private static byte[] luma(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        byte[] l = new byte[w*h];
        int[] row = new int[w];
        for(int y=0;y<h;y++) {
            b.getPixels(row, 0, w, 0, y, w, 1);
            for(int x=0;x<w;x++) {
                int c = row[x];
                l[y*w+x] = (byte)((54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8);
            }
        }
        return l;
    }

    private static int[] order(HdrMerge.Plan plan) {
        int[] o = new int[plan.frames];
        o[0] = plan.reference;
        int k = 1;
        for(int i=0;i<plan.frames;i++) {
            if( i != plan.reference )
                o[k++] = i;
        }
        return o;
    }

    private static int searchRange(HdrMerge.Plan plan, int width) {
        return Math.max(4, (int)Math.ceil(width/(double)plan.width)+3);
    }

    private static ExecutorService pool(int threads) {
        return Executors.newFixedThreadPool(threads);
    }

    private static int threads() {
        return Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors()));
    }

    /** Tile size for the local alignment: about 30 tiles across, at least 64 pixels. */
    private static int tile(int width) {
        return Math.max(64, Math.min(192, width/30));
    }

    /** Local alignment in tiles around the global offset gx, gy, the tile rows shared by the threads. */
    private static WarpAlign.Warp measureWarp(ExecutorService pool, int threads, byte[] ref, byte[] frame, int w, int h, int[] table,
                                              int gx, int gy) throws IOException {
        WarpAlign.Field f = new WarpAlign.Field();
        int t = tile(w), n = WarpAlign.tileRows(h, t);
        rows(pool, threads, n, (from, to) -> WarpAlign.measureRows(ref, frame, w, h, table, gx, gy, t, from, to, f));
        return WarpAlign.fit(f, w, h, gx, gy);
    }

    /** Worth warping: the tiles agree on a motion that differs from a plain shift by half a pixel or more. */
    private static boolean useWarp(WarpAlign.Warp warp, int w, int h) {
        return warp != null && warp.bent() && warp.bend(w, h) >= 0.5;
    }

    /**
     * Adds a JPEG frame: shifted as before, or through the warp when one is given. With refLuma
     * (only together with a warp, so the row already lies like the reference) every pixel is
     * checked against the reference (Robust); null for the reference and for HDR.
     */
    private static void addJpeg(ExecutorService pool, int threads, HdrMerge.Accumulator acc, HdrMerge.Plan plan, int current, Bitmap b,
                                int width, int height, WarpAlign.Warp warp, byte[] refLuma) throws IOException {
        final float share = acc.rowShare(current);
        final float[] linear = plan.linear();
        final float gain = plan.gain(current);
        final int[] all;
        if( warp != null ) {
            all = new int[width*height];
            b.getPixels(all, 0, width, 0, 0, width, height);
        }
        else
            all = null;
        rows(pool, threads, height, (from, to) -> {
            HdrMerge.Accumulator.Worker w = acc.worker();
            int[] row = new int[width], row2 = share > 0f && all == null ? new int[width] : null;
            float[] keep = all != null || refLuma != null ? new float[width] : null, check = refLuma != null ? new float[width] : null;
            for(int y=from;y<to;y++) {
                if( all != null )
                    WarpAlign.row(all, width, height, warp, y, row, keep);
                else {
                    b.getPixels(row, 0, width, 0, acc.sourceRow(current, y), width, 1);
                    if( row2 != null ) { // alignment finer than a pixel: part of the next row
                        b.getPixels(row2, 0, width, 0, acc.sourceRow2(current, y), width, 1);
                        for(int x=0;x<width;x++)
                            row[x] = HdrMerge.lerp(row[x], row2[x], share);
                    }
                    if( keep != null )
                        java.util.Arrays.fill(keep, 1f);
                }
                if( check != null && all != null ) {
                    Robust.jpegRow(refLuma, width, y, row, linear, gain, check);
                    for(int x=0;x<width;x++)
                        keep[x] *= check[x];
                }
                w.add(current, row, y, keep);
            }
        });
    }

    /** Frames go through one after the other, the reference first, so the memory stays the same for a longer series. */
    private static Result renderOwn(HdrMerge.Plan plan, Frames frames, int width, int height, FloatBuffer store, MergeRecipe r,
                                    List<int[]> small, int smallWidth, int smallHeight) throws IOException {
        return renderOwn(plan, frames, width, height, store, r, small, smallWidth, smallHeight, null);
    }

    private static Result renderOwn(HdrMerge.Plan plan, Frames frames, int width, int height, FloatBuffer store, MergeRecipe r,
                                    List<int[]> small, int smallWidth, int smallHeight, int[] tones) throws IOException {
        int threads = threads();
        ExecutorService pool = pool(threads);
        try {
            HdrMerge.Accumulator acc = new HdrMerge.Accumulator(plan, width, height, store);
            byte[] refLuma = null;
            FineAlign.Patches patches = null;
            int range = searchRange(plan, width);
            for(int frame : order(plan)) {
                final Bitmap b = frames.get(frame);
                if( frame == plan.reference ) {
                    refLuma = luma(b);
                    patches = FineAlign.choose(refLuma, width, height, range+2);
                    plan.setFine(frame, 0, 0, true);
                }
                WarpAlign.Warp warp = null;
                byte[] frameLuma = frame == plan.reference ? refLuma : luma(b);
                if( frame != plan.reference ) {
                    int[] table = FineAlign.exposureTable(plan.gain(frame));
                    int[] f = FineAlign.refine(refLuma, frameLuma, width, height, patches, table,
                            plan.coarseX(frame, width), plan.coarseY(frame, height), range);
                    warp = measureWarp(pool, threads, refLuma, frameLuma, width, height, table, f[0], f[1]);
                    if( !useWarp(warp, width, height) ) // night: the plain shift as warp, so every pixel can be checked
                        warp = r.robust ? WarpAlign.Warp.shift(f[0] + f[3]/16.0, f[1] + f[4]/16.0) : null;
                    if( warp != null )
                        plan.setFine(frame, 0, 0, 0f, 0f, f[2] == 1 || warp.bent()); // the warp carries the whole motion
                    else
                        plan.setFine(frame, f[0], f[1], f[3]/16f, f[4]/16f, f[2] == 1);
                }
                addJpeg(pool, threads, acc, plan, frame, b, width, height, warp, r.robust && warp != null ? refLuma : null);
                frames.done(b);
            }
            return finish(pool, threads, acc, plan, width, height, r, small, smallWidth, smallHeight, tones);
        }
        finally {
            pool.shutdown();
        }
    }

    private static Result finish(ExecutorService pool, int threads, HdrMerge.Accumulator acc, HdrMerge.Plan plan, int width, int height,
                                 MergeRecipe r, List<int[]> small, int smallWidth, int smallHeight) throws IOException {
        return finish(pool, threads, acc, plan, width, height, r, small, smallWidth, smallHeight, null);
    }

    private static Result finish(ExecutorService pool, int threads, HdrMerge.Accumulator acc, HdrMerge.Plan plan, int width, int height,
                                 MergeRecipe r, List<int[]> small, int smallWidth, int smallHeight, int[] tones) throws IOException {
        rows(pool, threads, height, (from, to) -> {
            HdrMerge.Accumulator.Worker w = acc.worker();
            for(int y=from;y<to;y++)
                w.finishRow(y);
        });
        NightDenoise denoise = r.denoise ? new NightDenoise(acc, plan.maxExposure(), 1f) : null;
        Result res = new Result();
        if( tones != null ) {
            res.variants = new Bitmap[tones.length];
            for(int i=0;i<tones.length;i++) {
                MergeRecipe one = r.copy();
                one.tone = tones[i];
                res.variants[i] = render(pool, threads, acc, width, height, one, denoise);
            }
        }
        res.bitmap = tones != null && tones.length > 0 ? res.variants[0] : render(pool, threads, acc, width, height, r, denoise);
        res.unaligned = plan.unaligned;
        res.evs = org.openbracket.core.MergeInfo.evs(plan);
        res.spots = plan.spots;
        return res;
    }

    /** Tone curve, SuperHDR and noise reduction from the finished linear store into a picture. */
    private static Bitmap render(ExecutorService pool, int threads, HdrMerge.Accumulator acc, int width, int height, MergeRecipe r,
                                 NightDenoise denoise) throws IOException {
        int[] grid = SuperHdr.gridSize(width, height);
        float[] reduced = acc.small(grid[0], grid[1]);
        ToneOps.Scene scene = new ToneOps.Scene(r.tone, reduced, grid[0], grid[1], r.toneAmount/100f);
        boolean styled = r.superTone != 0 && r.superAmount > 0;
        SuperHdr.Base base = styled ? displayBase(scene, reduced, grid[0], grid[1]) : null;
        Bitmap out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        rows(pool, threads, height, (from, to) -> {
            HdrMerge.Accumulator.Worker w = acc.worker();
            ToneOps.Mapper tone = new ToneOps.Mapper(scene, width, height);
            SuperHdr.Mapper look = styled ? new SuperHdr.Mapper(base, r.superTone, r.superAmount/100f, width, height) : null;
            float[] linear = new float[width*3], shown = new float[width*3];
            int[] row = new int[width];
            for(int y=from;y<to;y++) {
                w.read(y, linear);
                if( denoise != null )
                    denoise.row(linear, y);
                tone.row(linear, y, shown);
                if( look != null )
                    look.row(shown, y);
                if( r.rawLook )
                    org.openbracket.core.Finishing.look(shown, width, 1.22f, 0.14f); // what the camera does for its JPEG
                for(int x=0;x<width;x++)
                    row[x] = 0xFF000000 | (byte8(shown[x*3])<<16) | (byte8(shown[x*3+1])<<8) | byte8(shown[x*3+2]);
                out.setPixels(row, 0, width, 0, y, width, 1);
            }
        });
        if( r.rawLook )
            sharpen(out, 0.7f, 4); // RAW has none of the camera's sharpening
        return out;
    }

    /** Unsharp masking over the whole picture, three rows at a time. */
    private static void sharpen(Bitmap b, float amount, int threshold) {
        int w = b.getWidth(), h = b.getHeight();
        int[] up = new int[w], mid = new int[w], down = new int[w], out = new int[w];
        b.getPixels(mid, 0, w, 0, 0, w, 1);
        System.arraycopy(mid, 0, up, 0, w);
        for(int y=0;y<h;y++) {
            if( y+1 < h )
                b.getPixels(down, 0, w, 0, y+1, w, 1);
            else
                System.arraycopy(mid, 0, down, 0, w);
            org.openbracket.core.Finishing.sharpenRow(up, mid, down, out, w, amount, threshold);
            b.setPixels(out, 0, w, 0, y, w, 1);
            int[] t = up;
            up = mid;
            mid = down;
            down = t;
        }
    }

    private static int byte8(float v) {
        int i = (int)(v*255f + 0.5f);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static SuperHdr.Base displayBase(ToneOps.Scene scene, float[] small, int w, int h) {
        ToneOps.Mapper tone = new ToneOps.Mapper(scene, w, h);
        float[] row = new float[w*3], shown = new float[w*3], luma = new float[w*h];
        for(int y=0;y<h;y++) {
            System.arraycopy(small, y*w*3, row, 0, row.length);
            tone.row(row, y, shown);
            for(int x=0;x<w;x++)
                luma[y*w+x] = 0.2126f*shown[x*3] + 0.7152f*shown[x*3+1] + 0.0722f*shown[x*3+2];
        }
        return SuperHdr.prepare(luma, w, h);
    }

    private static HdrMerge.Plan plan(List<int[]> small, int w, int h, MergeRecipe r, double[] known) {
        float[] prior = null;
        if( r.useTracking && r.tracked != null && r.tracked.length == small.size()*2 ) {
            prior = new float[r.tracked.length];
            for(int i=0;i<prior.length;i+=2) {
                // share of the width to pixels of the small copies; more than 3 % is no trustworthy measurement
                boolean wild = Math.abs(r.tracked[i]) > 0.03f || Math.abs(r.tracked[i+1]) > 0.03f;
                prior[i] = wild ? Float.NaN : r.tracked[i]*w;
                prior[i+1] = wild ? Float.NaN : r.tracked[i+1]*w;
            }
        }
        HdrMerge.Plan p = HdrMerge.plan(small, w, h, r.reduceGhosts, r.calmLights, known, prior);
        if( r.removeSpots && p.frames > 1 ) {
            List<FlareSpots.Spot> spots = FlareSpots.find(p, small);
            HdrMerge.excludeSpots(p, spots);
            p.spots = spots.size();
        }
        return p;
    }

    /** Quick result for the review from the frames in memory, which stay untouched. */
    static Result ownPreview(List<Bitmap> bitmaps, List<int[]> small, int smallWidth, int smallHeight, MergeRecipe r, double[] known) throws IOException {
        return ownPreview(bitmaps, small, smallWidth, smallHeight, r, known, null);
    }

    /** With tones, one picture per tone method from a single merge, in Result.variants. */
    static Result ownPreview(List<Bitmap> bitmaps, List<int[]> small, int smallWidth, int smallHeight, MergeRecipe r, double[] known,
                             int[] tones) throws IOException {
        HdrMerge.Plan plan = plan(small, smallWidth, smallHeight, r, known);
        int width = bitmaps.get(0).getWidth(), height = bitmaps.get(0).getHeight();
        FloatBuffer store = ByteBuffer.allocateDirect(width*height*HdrMerge.CHANNELS*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        return renderOwn(plan, new Frames() {
            @Override public Bitmap get(int i) { return bitmaps.get(i); }
            @Override public void done(Bitmap b) { }
        }, width, height, store, r, small, smallWidth, smallHeight, tones);
    }

    private interface StoreWork<T> {
        T run(FloatBuffer store) throws IOException;
    }

    /** The linear picture lives in a temporary file, it can be larger than the app heap. */
    private static <T> T withStore(Context c, int width, int height, StoreWork<T> work) throws IOException {
        File file = new File(c.getCacheDir(), "merge.store");
        try( RandomAccessFile store = new RandomAccessFile(file, "rw") ) {
            store.setLength(0);
            long length = width*(long)height*HdrMerge.CHANNELS*4L;
            store.setLength(length);
            return work.run(store.getChannel().map(FileChannel.MapMode.READ_WRITE, 0, length).order(ByteOrder.nativeOrder()).asFloatBuffer());
        }
        finally {
            if( !file.delete() )
                file.deleteOnExit();
        }
    }

    /** Full size from JPEG frames. */
    static Result ownFull(Context c, List<Uri> uris, List<int[]> small, int smallWidth, int smallHeight, MergeRecipe r) throws IOException {
        HdrMerge.Plan plan = plan(small, smallWidth, smallHeight, r, MediaRepo.exposures(c, uris));
        int[] size = MediaRepo.size(c, uris.get(0));
        long bytesPerPixel = HdrMerge.CHANNELS*4L;
        long room = (long)(c.getCacheDir().getUsableSpace()*0.8);
        int limit = 0;
        if( size[0]*(long)size[1]*bytesPerPixel > room )
            limit = Math.max(1024, (int)(Math.max(size[0], size[1])*Math.sqrt((double)room/(size[0]*(long)size[1]*bytesPerPixel))));
        final int edge = limit;
        Bitmap first = MediaRepo.decode(c, uris.get(plan.reference), edge);
        if( first == null )
            throw new IOException("cannot read frame");
        int width = first.getWidth(), height = first.getHeight();
        return withStore(c, width, height, store -> renderOwn(plan, new Frames() {
            private Bitmap pending = first;
            @Override public Bitmap get(int i) throws IOException {
                Bitmap b = pending != null ? pending : MediaRepo.decode(c, uris.get(i), edge);
                pending = null;
                if( b == null || b.getWidth() != width || b.getHeight() != height )
                    throw new IOException("cannot read frame");
                return b;
            }
            @Override public void done(Bitmap b) { b.recycle(); }
        }, width, height, store, r, small, smallWidth, smallHeight));
    }

    private static byte[] readAll(Context c, Uri u) throws IOException {
        try( java.io.InputStream in = c.getContentResolver().openInputStream(u) ) {
            if( in == null )
                throw new IOException("cannot open " + u);
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(32*1024*1024);
            byte[] buf = new byte[1<<16];
            int n;
            while( (n = in.read(buf)) > 0 )
                o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    private static DngRaw dng(Context c, Uri u) throws IOException {
        try {
            return new DngRaw(readAll(c, u));
        }
        catch(DngRaw.FormatException e) {
            throw new IOException(e.getMessage());
        }
    }

    static final int RAW_SMALL = 320;

    /**
     * Full size from the DNG files of the series: developed in the app, in sensor orientation, and
     * turned at the end. Fine alignment works on half size brightness, so offsets stay even.
     */
    static Result rawFull(Context c, List<Uri> dngs, MergeRecipe r) throws IOException {
        List<int[]> small = new ArrayList<>();
        List<byte[]> halves = new ArrayList<>();
        int[] size = new int[2];
        int width = 0, height = 0, rotation = 0;
        for(Uri u : dngs) {
            DngRaw d = dng(c, u);
            if( width == 0 ) {
                width = d.width;
                height = d.height;
                rotation = d.rotation();
            }
            else if( d.width != width || d.height != height )
                throw new IOException("different sizes");
            // small copy for the plan and half size brightness for the fine alignment in one development
            byte[] half = new byte[(d.width/2)*(d.height/2)];
            small.add(d.small(RAW_SMALL, size, half));
            halves.add(half);
        }
        final int sw = size[0], sh = size[1], w = width, h = height, turn = rotation;
        HdrMerge.Plan plan = plan(small, sw, sh, r, MediaRepo.exposures(c, dngs));
        Result res = withStore(c, w, h, store -> {
            int threads = threads();
            ExecutorService pool = pool(threads);
            try {
                HdrMerge.Accumulator acc = new HdrMerge.Accumulator(plan, w, h, store);
                int hw = w/2, hh = h/2;
                byte[] refHalf = null;
                FineAlign.Patches patches = null;
                int range = Math.max(3, (int)Math.ceil(hw/(double)sw)+2);
                for(int frame : order(plan)) {
                    DngRaw d = dng(c, dngs.get(frame));
                    byte[] half = halves.get(frame);
                    halves.set(frame, null);
                    if( frame == plan.reference ) {
                        refHalf = half;
                        patches = FineAlign.choose(refHalf, hw, hh, range+2);
                        plan.setFine(frame, 0, 0, true);
                    }
                    WarpAlign.Warp warp = null;
                    if( frame != plan.reference ) {
                        int[] table = FineAlign.exposureTable(plan.gain(frame));
                        int[] f = FineAlign.refine(refHalf, half, hw, hh, patches, table,
                                plan.coarseX(frame, hw), plan.coarseY(frame, hh), range);
                        // tiles at half size, the motion then doubled for the full size
                        WarpAlign.Warp local = measureWarp(pool, threads, refHalf, half, hw, hh, table, f[0], f[1]);
                        if( useWarp(local, hw, hh) )
                            warp = local.scaled(2);
                        else if( r.robust )
                            warp = WarpAlign.Warp.shift(2*(f[0] + f[3]/16.0), 2*(f[1] + f[4]/16.0));
                        if( warp != null )
                            plan.setFine(frame, 0, 0, 0f, 0f, f[2] == 1 || warp.bent());
                        else {
                            // measured at half size: twice the shift, the rest as fraction of a pixel
                            float tx = 2f*(f[0] + f[3]/16f), ty = 2f*(f[1] + f[4]/16f);
                            int ix = Math.round(tx), iy = Math.round(ty);
                            plan.setFine(frame, ix, iy, tx-ix, ty-iy, f[2] == 1);
                        }
                    }
                    final byte[] refForCheck = r.robust && warp != null ? refHalf : null;
                    addRaw(pool, threads, acc, plan, frame, d, w, h, warp, null, refForCheck == null ? null : (y, out) -> {
                        // the reference brightness from its half size copy
                        int row = Math.min(hh-1, y/2)*hw;
                        for(int x=0;x<out.length;x++) {
                            int v = refForCheck[row + Math.min(hw-1, x/2)]&255;
                            out[x] = v >= 250 ? -1f : SRGB[v];
                        }
                    });
                }
                MergeRecipe developed = r.copy();
                developed.rawLook = true;
                return finish(pool, threads, acc, plan, w, h, developed, small, sw, sh);
            }
            finally {
                pool.shutdown();
            }
        });
        if( turn != 0 ) {
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(turn);
            Bitmap turned = Bitmap.createBitmap(res.bitmap, 0, 0, w, h, m, true);
            if( turned != res.bitmap )
                res.bitmap.recycle();
            res.bitmap = turned;
        }
        return res;
    }

    /**
     * Developed RAW rows of one frame for a run of rows. Each source row is developed once: with an
     * alignment finer than a pixel the second row of y is the first of the next y. Optional scale
     * per colour brings the RAW to the brightness and colour of the JPEG frames.
     */
    private static final class RawRows {
        private final DngRaw.Developer dev;
        private final int w;
        private final org.openbracket.core.RawMatch.Curve curve;
        private final int[] key = {Integer.MIN_VALUE, Integer.MIN_VALUE};
        private final float[][] rgbs, levels;
        private int next;
        final float[] rgb, level;

        RawRows(DngRaw.Developer dev, int w, org.openbracket.core.RawMatch.Curve curve) {
            this.dev = dev;
            this.w = w;
            this.curve = curve;
            rgbs = new float[2][w*3];
            levels = new float[2][w];
            rgb = new float[w*3];
            level = new float[w];
        }

        private int slot(int y) {
            for(int k=0;k<2;k++)
                if( key[k] == y ) {
                    next = 1-k;
                    return k;
                }
            int k = next;
            dev.row(y, rgbs[k], levels[k]);
            key[k] = y;
            next = 1-k;
            return k;
        }

        void at(HdrMerge.Accumulator acc, int frame, int y, float share) {
            int a = slot(acc.sourceRow(frame, y));
            float[] ra = rgbs[a], la = levels[a];
            if( share > 0f ) {
                int b = slot(acc.sourceRow2(frame, y));
                float[] rb = rgbs[b], lb = levels[b];
                for(int i=0;i<rgb.length;i++)
                    rgb[i] = ra[i] + share*(rb[i]-ra[i]);
                for(int i=0;i<w;i++)
                    level[i] = la[i] + share*(lb[i]-la[i]);
            }
            else {
                System.arraycopy(ra, 0, rgb, 0, rgb.length);
                System.arraycopy(la, 0, level, 0, w);
            }
            whiteLights(rgb, level);
            if( curve != null )
                curve.apply(rgb);
        }
    }

    /**
     * Where the sensor is nearly full, the colours turn towards white. Otherwise a clipped green
     * next to an unclipped red and blue becomes magenta after the white balance (night 0.5.3).
     */
    static void whiteLights(float[] rgb, float[] level) {
        for(int x=0;x<level.length;x++) {
            float v = level[x];
            if( v <= 0.85f )
                continue;
            float t = Math.min(1f, (v-0.85f)/0.12f);
            t = t*t*(3f-2f*t);
            int i = x*3;
            float m = Math.max(rgb[i], Math.max(rgb[i+1], rgb[i+2]));
            rgb[i] += t*(m-rgb[i]);
            rgb[i+1] += t*(m-rgb[i+1]);
            rgb[i+2] += t*(m-rgb[i+2]);
        }
    }

    private interface RefRow {
        /** Linear brightness of the reference along row y, -1 where it is clipped. */
        void fill(int y, float[] out);
    }

    private static final float[] SRGB = new float[256];
    static {
        for(int v=0;v<256;v++) {
            double e = v/255.0;
            SRGB[v] = (float)(e <= 0.04045 ? e/12.92 : Math.pow((e+0.055)/1.055, 2.4));
        }
    }

    /**
     * Developed RAW rows seen through a warp: the source rows a target row needs are developed
     * once and kept while later rows still need them, then sampled bilinearly.
     */
    private static final class RawWarp {
        private final DngRaw.Developer dev;
        private final int w, h;
        private final WarpAlign.Warp warp;
        private final org.openbracket.core.RawMatch.Curve curve;
        private final java.util.HashMap<Integer, float[][]> cache = new java.util.HashMap<>();
        private final java.util.ArrayDeque<float[][]> spare = new java.util.ArrayDeque<>();
        final float[] rgb, level, keep;

        RawWarp(DngRaw.Developer dev, int w, int h, WarpAlign.Warp warp, org.openbracket.core.RawMatch.Curve curve) {
            this.dev = dev;
            this.w = w;
            this.h = h;
            this.warp = warp;
            this.curve = curve;
            rgb = new float[w*3];
            level = new float[w];
            keep = new float[w];
        }

        void at(int y) {
            int[] span = warp.rowSpan(w, y);
            int lo = Math.max(0, y+span[0]), hi = Math.min(h-1, y+span[1]);
            // rows below lo are not needed any more, rows go upwards in each thread
            java.util.Iterator<java.util.Map.Entry<Integer, float[][]>> it = cache.entrySet().iterator();
            while( it.hasNext() ) {
                java.util.Map.Entry<Integer, float[][]> e = it.next();
                if( e.getKey() < lo || e.getKey() > hi ) {
                    spare.push(e.getValue());
                    it.remove();
                }
            }
            float[][][] rows = new float[Math.max(1, hi-lo+1)][][];
            for(int r=lo;r<=hi;r++) {
                float[][] got = cache.get(r);
                if( got == null ) {
                    got = spare.isEmpty() ? new float[][]{new float[w*3], new float[w]} : spare.pop();
                    dev.row(r, got[0], got[1]);
                    cache.put(r, got);
                }
                rows[r-lo] = got;
            }
            for(int x=0;x<w;x++) {
                double fx = x + warp.dx(x, y), fy = y + warp.dy(x, y);
                int ix = (int)Math.floor(fx), iy = (int)Math.floor(fy);
                keep[x] = ix >= 0 && iy >= 0 && ix+1 < w && iy+1 < h ? 1f : 0f;
                ix = Math.max(0, Math.min(w-2, ix));
                iy = Math.max(lo, Math.min(Math.max(lo, hi-1), iy));
                int iy2 = Math.min(hi, iy+1);
                float tx = (float)Math.max(0, Math.min(1, fx-ix)), ty = (float)Math.max(0, Math.min(1, fy-iy));
                float[][] a = rows[iy-lo], b = rows[iy2-lo];
                for(int c=0;c<3;c++) {
                    float top = a[0][ix*3+c] + tx*(a[0][ix*3+3+c]-a[0][ix*3+c]);
                    float bottom = b[0][ix*3+c] + tx*(b[0][ix*3+3+c]-b[0][ix*3+c]);
                    rgb[x*3+c] = top + ty*(bottom-top);
                }
                float lt = a[1][ix] + tx*(a[1][ix+1]-a[1][ix]), lb = b[1][ix] + tx*(b[1][ix+1]-b[1][ix]);
                level[x] = lt + ty*(lb-lt);
            }
            whiteLights(rgb, level);
            if( curve != null )
                curve.apply(rgb);
        }
    }

    /** Adds a RAW frame, shifted or through a warp; with ref every pixel is checked against the reference. */
    private static void addRaw(ExecutorService pool, int threads, HdrMerge.Accumulator acc, HdrMerge.Plan plan, int current, DngRaw d,
                               int width, int height, WarpAlign.Warp warp, org.openbracket.core.RawMatch.Curve curve, RefRow ref) throws IOException {
        final float share = acc.rowShare(current);
        final float gain = plan.gain(current);
        rows(pool, threads, height, (from, to) -> {
            HdrMerge.Accumulator.Worker worker = acc.worker();
            float[] refLinear = ref != null ? new float[width] : null, check = ref != null ? new float[width] : null;
            if( warp != null ) {
                RawWarp raw = new RawWarp(d.developer(), width, height, warp, curve);
                for(int y=from;y<to;y++) {
                    raw.at(y);
                    if( ref != null ) {
                        ref.fill(y, refLinear);
                        Robust.linearRow(refLinear, raw.rgb, raw.level, gain, check);
                        for(int x=0;x<width;x++)
                            raw.keep[x] *= check[x];
                    }
                    worker.addLinear(current, raw.rgb, raw.level, y, raw.keep);
                }
            }
            else {
                RawRows raw = new RawRows(d.developer(), width, curve);
                for(int y=from;y<to;y++) {
                    raw.at(acc, current, y, share);
                    worker.addLinear(current, raw.rgb, raw.level, y);
                }
            }
        });
    }

    /**
     * RAW+JPEG: every frame has a JPEG, some also a DNG (dngs holds null for the others). The plan
     * and the fine alignment come from the JPEG frames; a frame with a DNG gives its pixels from
     * the RAW, brought to the tone curve and colour of its own JPEG (RawMatch). All in sensor
     * orientation, the result is turned at the end. Needs JPEG and DNG of the same size.
     */
    static Result mixedFull(Context c, List<Uri> jpegs, List<Uri> dngs, MergeRecipe r) throws IOException {
        int n = jpegs.size();
        int[] stored = MediaRepo.size(c, jpegs.get(0));
        final int width = stored[0], height = stored[1];
        final int turn = MediaRepo.exifRotation(c, jpegs.get(0));
        // small copies as stored, the width of the RAW small copies
        int sample = 1;
        while( width/(sample*2) >= RAW_SMALL*2 )
            sample *= 2;
        int sw = RAW_SMALL, sh = Math.max(1, RAW_SMALL*(height/2)/(width/2));
        List<int[]> small = new ArrayList<>();
        for(Uri u : jpegs) {
            Bitmap b = MediaRepo.decodeStored(c, u, sample);
            if( b == null )
                throw new IOException("cannot read frame");
            Bitmap s = Bitmap.createScaledBitmap(b, sw, sh, true);
            int[] px = new int[sw*sh];
            s.getPixels(px, 0, sw, 0, 0, sw, sh);
            if( s != b )
                s.recycle();
            b.recycle();
            small.add(px);
        }
        final MergeRecipe plain = r.copy();
        plain.tracked = null; // measured in the viewfinder orientation, not as stored
        HdrMerge.Plan plan = plan(small, sw, sh, plain, MediaRepo.exposures(c, jpegs));
        // tone curve and colour of each RAW to its JPEG, from the small copies
        org.openbracket.core.RawMatch.Curve[] scales = new org.openbracket.core.RawMatch.Curve[n];
        for(int i=0;i<n;i++) {
            if( dngs.get(i) == null )
                continue;
            DngRaw d = dng(c, dngs.get(i));
            if( d.width != width || d.height != height )
                throw new IOException("RAW and JPEG differ in size");
            int[] size = new int[2];
            int[] rawSmall = d.small(RAW_SMALL, size, null);
            if( size[0] != sw || size[1] != sh )
                throw new IOException("RAW and JPEG small copies differ");
            scales[i] = org.openbracket.core.RawMatch.curve(small.get(i), rawSmall, plan.linear());
        }
        Result res = withStore(c, width, height, store -> {
            int threads = threads();
            ExecutorService pool = pool(threads);
            try {
                HdrMerge.Accumulator acc = new HdrMerge.Accumulator(plan, width, height, store);
                byte[] refLuma = null;
                FineAlign.Patches patches = null;
                int range = searchRange(plan, width);
                for(int frame : order(plan)) {
                    final Bitmap b = MediaRepo.decodeStored(c, jpegs.get(frame), 1);
                    if( b == null || b.getWidth() != width || b.getHeight() != height )
                        throw new IOException("cannot read frame");
                    WarpAlign.Warp warp = null;
                    if( frame == plan.reference ) {
                        refLuma = luma(b);
                        patches = FineAlign.choose(refLuma, width, height, range+2);
                        plan.setFine(frame, 0, 0, true);
                    }
                    else {
                        int[] table = FineAlign.exposureTable(plan.gain(frame));
                        byte[] frameLuma = luma(b);
                        int[] f = FineAlign.refine(refLuma, frameLuma, width, height, patches, table,
                                plan.coarseX(frame, width), plan.coarseY(frame, height), range);
                        warp = measureWarp(pool, threads, refLuma, frameLuma, width, height, table, f[0], f[1]);
                        if( !useWarp(warp, width, height) )
                            warp = plain.robust ? WarpAlign.Warp.shift(f[0] + f[3]/16.0, f[1] + f[4]/16.0) : null;
                        if( warp != null )
                            plan.setFine(frame, 0, 0, 0f, 0f, f[2] == 1 || warp.bent());
                        else
                            plan.setFine(frame, f[0], f[1], f[3]/16f, f[4]/16f, f[2] == 1);
                    }
                    final byte[] ref = plain.robust && warp != null ? refLuma : null;
                    final DngRaw d = scales[frame] != null ? dng(c, dngs.get(frame)) : null;
                    if( d != null ) {
                        b.recycle(); // only needed for the alignment
                        final float[] lin = plan.linear();
                        addRaw(pool, threads, acc, plan, frame, d, width, height, warp, scales[frame], ref == null ? null : (y, out) -> {
                            for(int x=0;x<out.length;x++) {
                                int v = ref[y*width+x]&255;
                                out[x] = v >= 250 ? -1f : lin[v];
                            }
                        });
                    }
                    else {
                        addJpeg(pool, threads, acc, plan, frame, b, width, height, warp, ref);
                        b.recycle();
                    }
                }
                return finish(pool, threads, acc, plan, width, height, r, small, sw, sh);
            }
            finally {
                pool.shutdown();
            }
        });
        if( turn != 0 ) {
            android.graphics.Matrix m = new android.graphics.Matrix();
            m.postRotate(turn);
            Bitmap turned = Bitmap.createBitmap(res.bitmap, 0, 0, width, height, m, true);
            if( turned != res.bitmap )
                res.bitmap.recycle();
            res.bitmap = turned;
        }
        return res;
    }

    static File workFile(Context c) {
        return new File(c.getCacheDir(), "merge.jpg");
    }

    static void writeWorkFile(Bitmap b, File f) throws IOException {
        try( OutputStream o = new FileOutputStream(f) ) {
            if( !b.compress(Bitmap.CompressFormat.JPEG, 98, o) )
                throw new IOException("cannot write");
        }
    }
}
