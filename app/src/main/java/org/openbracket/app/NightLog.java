/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * What the control points measured when each night frame was released: the stillness (movement
 * since the analysis before, in preview pixels) and the shift of the picture against the
 * reference (x and y in preview pixels of the given width). Stored as coordinates in the app's
 * own folder, one small text file per series, never shown in the picture. The review leaves out
 * restless frames, the merger uses the shifts as starting point for aligning the frames.
 */
final class NightLog {
    private static final String TAG = "NightLog";
    private NightLog() { }

    static final class Entry {
        float[] motion = new float[0], shift = new float[0];
        int width = 192;
        /** Light of the scene as metered ISO times exposure time in seconds; 0 if unknown. */
        float light;

        /** Bright enough that RAW brings nothing by night standards: daylight or a lit room. */
        boolean bright() {
            return light > 0f && light < NightLog.BRIGHT;
        }

        /** Shift of frame i in pixels of a picture fullWidth wide, or null if not measured. */
        float[] shift(int i, int fullWidth) {
            if( i*2+1 >= shift.length || Float.isNaN(shift[i*2]) )
                return null;
            float k = fullWidth/(float)width;
            return new float[]{shift[i*2]*k, shift[i*2+1]*k};
        }
    }

    private static final Map<String, Entry> CACHE = new HashMap<>();
    /** ISO times seconds below which a scene counts as bright: daylight about 0.2, a lit room about 3, night 50 and more. */
    static final float BRIGHT = 1.0f;

    private static File file(Context c, String series) {
        return new File(new File(c.getFilesDir(), "nightlog"), series.replaceAll("[^A-Za-z0-9_.-]", "_") + ".txt");
    }

    static synchronized void put(Context c, String series, float[] motion, float[] shift, int width, float light) {
        Entry e = new Entry();
        e.motion = motion;
        e.shift = shift;
        e.width = width;
        e.light = light;
        CACHE.put(series, e);
        StringBuilder b = new StringBuilder("width=").append(width).append('\n')
                .append("light=").append(String.format(Locale.ROOT, "%.4f", light)).append('\n').append("motion=");
        for(int i=0;i<motion.length;i++)
            b.append(i == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.3f", motion[i]));
        b.append('\n').append("shift=");
        for(int i=0;i<shift.length;i++)
            b.append(i == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.3f", shift[i]));
        b.append('\n');
        File f = file(c, series);
        //noinspection ResultOfMethodCallIgnored
        f.getParentFile().mkdirs();
        try( FileOutputStream out = new FileOutputStream(f) ) {
            out.write(b.toString().getBytes(StandardCharsets.UTF_8));
        }
        catch(IOException ex) {
            Log.w(TAG, "not saved", ex);
        }
    }

    static synchronized Entry entry(Context c, String series) {
        if( series == null )
            return null;
        Entry e = CACHE.get(series);
        if( e != null )
            return e;
        File f = file(c, series);
        if( !f.isFile() )
            return null;
        try( FileInputStream in = new FileInputStream(f) ) {
            byte[] all = new byte[(int)f.length()];
            int n = in.read(all);
            e = new Entry();
            for(String line : new String(all, 0, Math.max(0, n), StandardCharsets.UTF_8).split("\n")) {
                int eq = line.indexOf('=');
                if( eq < 0 )
                    continue;
                String k = line.substring(0, eq), v = line.substring(eq+1).trim();
                if( k.equals("width") )
                    e.width = Integer.parseInt(v);
                else if( k.equals("light") )
                    e.light = Float.parseFloat(v);
                else if( k.equals("motion") )
                    e.motion = numbers(v);
                else if( k.equals("shift") )
                    e.shift = numbers(v);
            }
            CACHE.put(series, e);
            return e;
        }
        catch(IOException | RuntimeException ex) {
            return null;
        }
    }

    private static float[] numbers(String v) {
        if( v.isEmpty() )
            return new float[0];
        String[] p = v.split(",");
        float[] r = new float[p.length];
        for(int i=0;i<p.length;i++)
            r[i] = p[i].equals("NaN") ? Float.NaN : Float.parseFloat(p[i]);
        return r;
    }

    static float[] get(Context c, String series) {
        Entry e = entry(c, series);
        return e == null ? null : e.motion;
    }
}
