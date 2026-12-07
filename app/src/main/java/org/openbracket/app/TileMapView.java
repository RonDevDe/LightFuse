/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import org.openbracket.core.MapClusters;
import org.openbracket.core.TileMath;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal slippy map. Follows the OpenStreetMap tile usage policy: fetches only visible tiles on
 * two connections, identifies the app, keeps tiles at least seven days, revalidates with ETag.
 * Nothing is requested unless this view is on screen.
 */
final class TileMapView extends View {
    private static final String TAG = "ObTileMap";
    private static final int TILE = 256;
    private static final long CACHE_LIMIT = 100L*1024*1024;

    static final class Marker {
        final double x, y;
        final long id;
        final boolean manual;
        Marker(double lat, double lon, long id, boolean manual) {
            this.x = TileMath.lonToX(lon);
            this.y = TileMath.latToY(lat);
            this.id = id;
            this.manual = manual;
        }
    }

    interface Listener {
        void onMarker(long id);
        void onCluster(List<Long> ids);
    }

    private final ExecutorService net = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String,Bitmap> memory = new LruCache<String,Bitmap>(32*1024*1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final Set<String> wanted = new HashSet<>();
    private final Set<String> loading = new HashSet<>();
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint empty = new Paint();
    private final Paint count = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<MapClusters.Cluster> cached;
    private double cachedZoom = -1;
    private final List<Marker> markers = new ArrayList<>();
    private final GestureDetector gestures;
    private final ScaleGestureDetector scaler;
    private final File cacheDir;
    private final String template, userAgent;
    private Listener listener;
    private boolean crosshair;
    private double cx = 0.5, cy = 0.33; // centre in world units 0..1
    private double zoom = 3;
    private final java.util.Set<Long> selected = new java.util.HashSet<>();
    private final Paint chosen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile boolean closed;

    TileMapView(Context c, String template, String userAgent) {
        super(c);
        this.template = template;
        this.userAgent = userAgent;
        cacheDir = new File(c.getCacheDir(), "tiles");
        dot.setColor(Ui.ACCENT);
        ring.setColor(0xFFFFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(c, 2));
        empty.setColor(0xFF23272B);
        chosen.setColor(0xFFFFFFFF);
        chosen.setStyle(Paint.Style.STROKE);
        chosen.setStrokeWidth(Ui.dp(c, 4));
        count.setColor(0xFF17120A);
        count.setTextAlign(Paint.Align.CENTER);
        count.setTextSize(Ui.dp(c, 13));
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                double world = TILE*Math.pow(2, zoom);
                cx = Math.max(0, Math.min(1, cx+dx/world));
                cy = Math.max(0, Math.min(1, cy+dy/world));
                invalidate();
                return true;
            }
            @Override public boolean onDoubleTap(MotionEvent e) {
                setZoom(Math.round(zoom)+1);
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) {
                return tap(e.getX(), e.getY()); // at once, not after the double tap delay
            }
        });
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                setZoom(zoom+Math.log(d.getScaleFactor())/Math.log(2));
                return true;
            }
        });
        net.execute(new Runnable() {
            @Override public void run() { trimCache(); }
        });
    }

    void setListener(Listener l) { listener = l; }
    void setCrosshair(boolean on) { crosshair = on; invalidate(); }

    void setMarkers(List<Marker> m) {
        markers.clear();
        markers.addAll(m);
        cached = null;
        invalidate();
    }

    void centre(double lat, double lon, double z) {
        cx = TileMath.lonToX(lon);
        cy = TileMath.latToY(lat);
        setZoom(z);
    }

    /** Shows all positions of the range at once. */
    void showRange(double minLat, double maxLat, double minLon, double maxLon) {
        double x0 = TileMath.lonToX(minLon), x1 = TileMath.lonToX(maxLon);
        double y0 = TileMath.latToY(maxLat), y1 = TileMath.latToY(minLat);
        cx = (x0+x1)/2;
        cy = (y0+y1)/2;
        double w = Math.max(getWidth(), 1)*0.7, h = Math.max(getHeight(), 1)*0.7;
        double zx = x1 > x0 ? Math.log(w/(TILE*(x1-x0)))/Math.log(2) : 12;
        double zy = y1 > y0 ? Math.log(h/(TILE*(y1-y0)))/Math.log(2) : 12;
        setZoom(Math.min(12, Math.min(zx, zy)));
    }

    double centreLat() { return TileMath.yToLat(cy); }
    double centreLon() { return TileMath.xToLon(cx); }

    void setZoom(double z) {
        zoom = Math.max(1, Math.min(TileMath.MAX_ZOOM, z));
        invalidate();
    }

    void close() {
        closed = true;
        net.shutdownNow();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);
        if( !scaler.isInProgress() )
            gestures.onTouchEvent(e);
        if( e.getAction() == MotionEvent.ACTION_UP )
            performClick();
        return true;
    }

    private List<MapClusters.Cluster> clusters() {
        double world = TILE*Math.pow(2, zoom);
        if( cached == null || cachedZoom != zoom ) {
            double[] xs = new double[markers.size()], ys = new double[markers.size()];
            for(int i=0;i<xs.length;i++) {
                xs[i] = markers.get(i).x;
                ys[i] = markers.get(i).y;
            }
            cached = MapClusters.build(xs, ys, world, Ui.dp(getContext(), 64));
            cachedZoom = zoom;
        }
        return cached;
    }

    private boolean tap(float x, float y) {
        if( listener == null )
            return false;
        double world = TILE*Math.pow(2, zoom);
        float limit = Ui.dp(getContext(), 40);
        MapClusters.Cluster best = null;
        double bestD = limit*limit;
        for(MapClusters.Cluster c : clusters()) {
            double px = (c.x-cx)*world+getWidth()/2.0, py = (c.y-cy)*world+getHeight()/2.0;
            double d = (px-x)*(px-x)+(py-y)*(py-y);
            if( d < bestD ) {
                bestD = d;
                best = c;
            }
        }
        if( best == null )
            return false;
        // the photos of the circle show at once in the strip below, zooming stays with the fingers
        List<Long> ids = new ArrayList<>();
        selected.clear();
        for(int i : best.members) {
            ids.add(markers.get(i).id);
            selected.add(markers.get(i).id);
        }
        invalidate();
        listener.onCluster(ids);
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        canvas.drawColor(0xFF181B1F);
        int z = (int)Math.floor(zoom+0.3);
        z = Math.max(1, Math.min(TileMath.MAX_ZOOM, z));
        double scale = Math.pow(2, zoom-z);
        double size = TILE*scale;
        int n = 1<<z;
        double left = cx*n*size-getWidth()/2.0, top = cy*n*size-getHeight()/2.0;
        int x0 = (int)Math.floor(left/size), x1 = (int)Math.floor((left+getWidth())/size);
        int y0 = Math.max(0, (int)Math.floor(top/size)), y1 = Math.min(n-1, (int)Math.floor((top+getHeight())/size));
        Set<String> visible = new HashSet<>();
        RectF dst = new RectF();
        for(int y=y0;y<=y1;y++) {
            for(int x=x0;x<=x1;x++) {
                int wx = TileMath.wrap(x, z);
                String key = z + "/" + wx + "/" + y;
                visible.add(key);
                dst.set((float)(x*size-left), (float)(y*size-top), (float)((x+1)*size-left), (float)((y+1)*size-top));
                Bitmap b = memory.get(key);
                if( b != null )
                    canvas.drawBitmap(b, (Rect)null, dst, paint);
                else {
                    canvas.drawRect(dst.left+1, dst.top+1, dst.right-1, dst.bottom-1, empty);
                    request(key, z, wx, y);
                }
            }
        }
        synchronized(wanted) {
            wanted.clear();
            wanted.addAll(visible);
        }
        double world = TILE*Math.pow(2, zoom);
        float r = Ui.dp(getContext(), 12);
        for(MapClusters.Cluster c : clusters()) {
            float px = (float)((c.x-cx)*world+getWidth()/2.0), py = (float)((c.y-cy)*world+getHeight()/2.0);
            float dotSize = c.members.size() == 1 ? r : r*(1.35f+0.12f*(float)Math.min(5.0, Math.log(c.members.size())));
            if( px < -dotSize || py < -dotSize || px > getWidth()+dotSize || py > getHeight()+dotSize )
                continue;
            boolean manual = c.members.size() == 1 && markers.get(c.members.get(0)).manual;
            dot.setColor(manual ? 0xFF3FA7F5 : Ui.ACCENT);
            canvas.drawCircle(px, py, dotSize, dot);
            canvas.drawCircle(px, py, dotSize, ring);
            canvas.drawText(String.valueOf(c.members.size()), px, py+count.getTextSize()*0.36f, count);
            if( !selected.isEmpty() && selected.contains(markers.get(c.members.get(0)).id) )
                canvas.drawCircle(px, py, dotSize+Ui.dp(getContext(), 4), chosen);
        }
        if( crosshair ) {
            float cxp = getWidth()/2f, cyp = getHeight()/2f, a = Ui.dp(getContext(), 18);
            canvas.drawLine(cxp-a, cyp, cxp+a, cyp, ring);
            canvas.drawLine(cxp, cyp-a, cxp, cyp+a, ring);
        }
    }

    private void request(final String key, final int z, final int x, final int y) {
        synchronized(loading) {
            if( !loading.add(key) )
                return;
        }
        if( closed )
            return;
        net.execute(new Runnable() {
            @Override public void run() {
                Bitmap b = null;
                try {
                    boolean stillWanted;
                    synchronized(wanted) {
                        stillWanted = wanted.isEmpty() || wanted.contains(key);
                    }
                    if( stillWanted )
                        b = load(z, x, y);
                }
                catch(IOException | RuntimeException e) {
                    Log.w(TAG, "tile " + key + ": " + e);
                }
                final Bitmap result = b;
                main.post(new Runnable() {
                    @Override public void run() {
                        synchronized(loading) {
                            loading.remove(key);
                        }
                        if( result != null && !closed ) {
                            memory.put(key, result);
                            invalidate();
                        }
                    }
                });
            }
        });
    }

    private Bitmap load(int z, int x, int y) throws IOException {
        File file = new File(cacheDir, z + "_" + x + "_" + y + ".png");
        File meta = new File(cacheDir, z + "_" + x + "_" + y + ".meta");
        long now = System.currentTimeMillis();
        long expires = 0;
        String etag = null;
        if( file.isFile() && meta.isFile() ) {
            String[] m = new String(readAll(meta), "UTF-8").split("\n", 2);
            try {
                expires = Long.parseLong(m[0]);
            }
            catch(NumberFormatException ignored) { }
            if( m.length > 1 && !m[1].isEmpty() )
                etag = m[1];
        }
        if( expires > now ) {
            Bitmap cached = BitmapFactory.decodeFile(file.getPath());
            if( cached != null )
                return cached;
        }
        HttpURLConnection c = (HttpURLConnection)new URL(TileMath.tileUrl(template, z, x, y)).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", userAgent);
            if( etag != null )
                c.setRequestProperty("If-None-Match", etag);
            int code = c.getResponseCode();
            long until = TileMath.expiry(c.getHeaderField("Cache-Control"), c.getExpiration(), now);
            if( code == HttpURLConnection.HTTP_NOT_MODIFIED && file.isFile() ) {
                writeMeta(meta, until, etag);
                return BitmapFactory.decodeFile(file.getPath());
            }
            if( code != HttpURLConnection.HTTP_OK ) {
                // offline or refused: an expired tile is better than nothing
                return file.isFile() ? BitmapFactory.decodeFile(file.getPath()) : null;
            }
            if( !cacheDir.isDirectory() && !cacheDir.mkdirs() )
                throw new IOException("no cache folder");
            File temp = new File(cacheDir, z + "_" + x + "_" + y + ".tmp");
            try( InputStream in = c.getInputStream(); OutputStream o = new FileOutputStream(temp) ) {
                byte[] buf = new byte[8192];
                int r;
                while( (r = in.read(buf)) > 0 )
                    o.write(buf, 0, r);
            }
            if( !temp.renameTo(file) )
                throw new IOException("cannot store tile");
            writeMeta(meta, until, c.getHeaderField("ETag"));
            return BitmapFactory.decodeFile(file.getPath());
        }
        catch(IOException e) {
            if( file.isFile() )
                return BitmapFactory.decodeFile(file.getPath());
            throw e;
        }
        finally {
            c.disconnect();
        }
    }

    private static void writeMeta(File meta, long until, String etag) throws IOException {
        try( OutputStream o = new FileOutputStream(meta) ) {
            o.write((until + "\n" + (etag == null ? "" : etag)).getBytes("UTF-8"));
        }
    }

    private static byte[] readAll(File f) throws IOException {
        byte[] b = new byte[(int)f.length()];
        try( InputStream in = new FileInputStream(f) ) {
            int off = 0, r;
            while( off < b.length && (r = in.read(b, off, b.length-off)) > 0 )
                off += r;
        }
        return b;
    }

    private void trimCache() {
        File[] f = cacheDir.listFiles();
        if( f == null )
            return;
        long total = 0;
        for(File x : f)
            total += x.length();
        if( total <= CACHE_LIMIT )
            return;
        final java.util.Map<File,Long> stamps = new java.util.HashMap<>();
        for(File x : f)
            stamps.put(x, x.lastModified());
        Arrays.sort(f, new Comparator<File>() {
            @Override public int compare(File a, File b) { return Long.compare(stamps.get(a), stamps.get(b)); }
        });
        for(File x : f) {
            if( total <= CACHE_LIMIT*3/4 )
                break;
            long l = x.length();
            if( x.delete() )
                total -= l;
        }
    }
}
