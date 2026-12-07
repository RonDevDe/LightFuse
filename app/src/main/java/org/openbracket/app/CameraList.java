/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.util.Log;
import android.util.Size;
import android.util.SizeF;

import net.sourceforge.opencamera.R;

import org.openbracket.core.LensGroups;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Every camera the phone reports, including lenses behind a logical camera. */
final class CameraList {
    private static final String TAG = "ObCameraList";
    private CameraList() { }
    static final long AUTO_MAX_PIXELS = 22000000L;

    static final class Entry {
        String key; // "index:physical id"
        int index;
        String physicalId; // null for a logical or plain camera
        String cameraId;
        boolean front, logical;
        double focal35; // equivalent focal length in mm, 0 when unknown
        String autoName;
        String zoomLabel;
        boolean duplicate; // same lens as another entry
        long sensorPixels;
        float aperture;
    }

    private static long sensorPixels(CameraCharacteristics c) {
        Size size = null;
        if( Build.VERSION.SDK_INT >= 31 )
            size = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION);
        if( size == null )
            size = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        return size == null ? 0 : (long)size.getWidth()*size.getHeight();
    }

    private static double focal35(CameraCharacteristics c) {
        float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        SizeF sensor = c.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE);
        if( focal == null || focal.length == 0 || sensor == null )
            return 0;
        double diagonal = Math.hypot(sensor.getWidth(), sensor.getHeight());
        return diagonal <= 0 ? 0 : focal[0]*43.27/diagonal;
    }

    private static Entry entry(CameraCharacteristics c, int index, String cameraId, String physical) {
        Entry e = new Entry();
        e.index = index;
        e.cameraId = physical != null ? physical : cameraId;
        e.physicalId = physical;
        e.key = index + ":" + (physical == null ? "" : physical);
        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        e.front = facing != null && facing == CameraMetadata.LENS_FACING_FRONT;
        e.focal35 = focal35(c);
        e.sensorPixels = sensorPixels(c);
        float[] apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
        e.aperture = apertures != null && apertures.length > 0 ? apertures[0] : 0;
        return e;
    }

    static List<Entry> load(Context context) {
        List<Entry> r = new ArrayList<>();
        try {
            CameraManager m = (CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
            String[] ids = m.getCameraIdList();
            Set<String> seen = new HashSet<>(); // one lens can sit behind several logical cameras
            for(int i=0;i<ids.length;i++) {
                CameraCharacteristics c = m.getCameraCharacteristics(ids[i]);
                Set<String> physical = c.getPhysicalCameraIds();
                if( physical.isEmpty() && !seen.add(ids[i]) )
                    continue;
                Entry e = entry(c, i, ids[i], null);
                e.logical = !physical.isEmpty();
                r.add(e);
                for(String p : physical) {
                    if( seen.add(p) )
                        r.add(entry(m.getCameraCharacteristics(p), i, ids[i], p));
                }
            }
        }
        catch(CameraAccessException | RuntimeException e) {
            Log.w(TAG, "cannot list cameras", e);
        }
        markDuplicates(r);
        name(context, r);
        return r;
    }

    /** Hides further entries of the same lens by default. They stay selectable in the camera list. */
    private static void markDuplicates(List<Entry> list) {
        int n = list.size();
        boolean[] front = new boolean[n], logical = new boolean[n];
        double[] focal = new double[n];
        for(int i=0;i<n;i++) {
            Entry e = list.get(i);
            front[i] = e.front;
            logical[i] = e.logical;
            focal[i] = e.focal35;
        }
        boolean[] primary = LensGroups.primary(front, logical, focal);
        for(int i=0;i<n;i++)
            list.get(i).duplicate = !logical[i] && !primary[i];
    }

    private static void name(Context c, List<Entry> list) {
        double main = 0;
        for(Entry e : list) {
            if( !e.front && e.physicalId == null ) {
                main = e.focal35;
                break;
            }
        }
        for(Entry e : list) {
            String mm = e.focal35 > 0 ? String.format(Locale.ROOT, " %.0f mm", e.focal35) : "";
            double ratio = main > 0 && e.focal35 > 0 ? e.focal35/main : 1.0;
            e.zoomLabel = e.front ? c.getString(R.string.ob_front) :
                    String.format(Locale.GERMANY, ratio == Math.rint(ratio) ? "%.0f×" : "%.1f×", ratio);
            if( e.front )
                e.autoName = c.getString(R.string.ob_front) + mm;
            else if( e.logical )
                e.autoName = c.getString(R.string.ob_camera_auto);
            else if( ratio < 0.8 )
                e.autoName = c.getString(R.string.ob_camera_wide) + mm;
            else if( ratio > 1.4 )
                e.autoName = c.getString(R.string.ob_camera_tele) + mm;
            else
                e.autoName = c.getString(R.string.ob_camera_main) + mm;
        }
    }

    static String displayName(Context c, Entry e) {
        String n = ObPrefs.cameraName(c, e.key);
        return n != null ? n : e.autoName;
    }

    /** By default every lens is offered, but a logical camera only when it has no separate lenses to show. */
    static boolean shownByDefault(Entry e) {
        return !e.logical && !e.duplicate;
    }

    static boolean shown(Context c, Entry e) {
        return ObPrefs.cameraShown(c, e.key, shownByDefault(e));
    }

    /** Same entries from the smallest to the largest zoom factor. Unknown focal lengths go last. */
    static List<Entry> byFactor(List<Entry> list) {
        List<Entry> r = new ArrayList<>(list);
        Collections.sort(r, (a, b) -> Double.compare(a.focal35 > 0 ? a.focal35 : Double.MAX_VALUE, b.focal35 > 0 ? b.focal35 : Double.MAX_VALUE));
        return r;
    }

    static Entry find(List<Entry> list, String key) {
        for(Entry e : list) {
            if( e.key.equals(key) )
                return e;
        }
        return list.isEmpty() ? null : list.get(0);
    }

    static List<Size> photoSizes(Context context, Entry e) {
        List<Size> r = new ArrayList<>();
        try {
            CameraManager m = (CameraManager)context.getSystemService(Context.CAMERA_SERVICE);
            CameraCharacteristics characteristics = m.getCameraCharacteristics(e.cameraId);
            StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if( map != null ) {
                Size[] normal = map.getOutputSizes(ImageFormat.JPEG), high = map.getHighResolutionOutputSizes(ImageFormat.JPEG);
                if( normal != null )
                    r.addAll(Arrays.asList(normal));
                if( high != null ) {
                    for(Size s : high) {
                        if( !r.contains(s) )
                            r.add(s);
                    }
                }
            }
            if( Build.VERSION.SDK_INT >= 31 ) {
                StreamConfigurationMap max = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION);
                boolean ultra = false;
                int[] caps = characteristics.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
                if( caps != null ) {
                    for(int cap : caps)
                        ultra = ultra || cap == CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR;
                }
                Size[] full = max == null || !ultra ? null : max.getOutputSizes(ImageFormat.JPEG);
                if( full != null ) {
                    for(Size s : full) {
                        if( !r.contains(s) )
                            r.add(s);
                    }
                }
            }
        }
        catch(CameraAccessException | RuntimeException ex) {
            Log.w(TAG, "cannot read sizes", ex);
        }
        Collections.sort(r, (a, b) -> Long.compare((long)b.getWidth()*b.getHeight(), (long)a.getWidth()*a.getHeight()));
        List<Size> useful = new ArrayList<>();
        for(Size s : r) {
            if( (long)s.getWidth()*s.getHeight() >= 1000000L )
                useful.add(s);
        }
        return useful;
    }

    /** Largest size the automatic setting picks, or null when the list is empty. */
    static Size autoSize(List<Size> sizes) {
        for(Size s : sizes) {
            if( (long)s.getWidth()*s.getHeight() <= AUTO_MAX_PIXELS )
                return s;
        }
        return sizes.isEmpty() ? null : sizes.get(sizes.size()-1);
    }

    static String sizeLabel(int w, int h) {
        return String.format(Locale.GERMANY, "%.1f MP · %d × %d", w*(double)h/1e6, w, h);
    }
}
