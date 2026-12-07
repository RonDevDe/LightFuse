/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Build;
import android.os.Bundle;
import android.util.Size;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;

import java.util.Locale;
import java.util.Set;

/** Shows what the phone reports for each camera, including lenses behind a logical camera. */
public final class DeviceCheckActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        LinearLayout bar = Ui.topBar(this, getString(R.string.ob_device_check));
        final String report = report();
        bar.addView(Ui.chip(this, getString(R.string.ob_copy), false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                ((ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("LightFuse", report));
                Toast.makeText(DeviceCheckActivity.this, R.string.ob_copied, Toast.LENGTH_SHORT).show();
            }
        }));
        root.addView(bar);
        ScrollView s = new ScrollView(this);
        TextView t = Ui.text(this, report, 13, Ui.TEXT);
        t.setTextIsSelectable(true);
        int p = Ui.dp(this, 16);
        t.setPadding(p, p, p, p);
        s.addView(t);
        root.addView(s, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        Ui.setRoot(this, root);
    }

    private static String mp(Size[] sizes) {
        long best = 0;
        if( sizes != null ) {
            for(Size z : sizes)
                best = Math.max(best, (long)z.getWidth()*z.getHeight());
        }
        return best == 0 ? "-" : String.format(Locale.ROOT, "%.1f MP", best/1e6);
    }

    private static String level(Integer l) {
        if( l == null )
            return "?";
        switch( l ) {
            case CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY: return "LEGACY";
            case CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED: return "LIMITED";
            case CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL: return "FULL";
            case CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_3: return "LEVEL_3";
            case CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL: return "EXTERNAL";
            default: return String.valueOf(l);
        }
    }

    private static boolean has(int[] caps, int cap) {
        if( caps != null ) {
            for(int c : caps) {
                if( c == cap )
                    return true;
            }
        }
        return false;
    }

    private void describe(StringBuilder b, CameraManager m, String id, String indent) throws CameraAccessException {
        CameraCharacteristics c = m.getCameraCharacteristics(id);
        Integer facing = c.get(CameraCharacteristics.LENS_FACING);
        String f = facing == null ? "?" : facing == CameraMetadata.LENS_FACING_FRONT ? getString(R.string.ob_front) :
                facing == CameraMetadata.LENS_FACING_BACK ? getString(R.string.ob_back_camera) : getString(R.string.ob_external);
        int[] caps = c.get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES);
        StreamConfigurationMap map = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        b.append(indent).append("ID ").append(id).append(" · ").append(f).append(" · ").append(level(c.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL))).append('\n');
        if( map != null ) {
            b.append(indent).append("  JPEG ").append(mp(map.getOutputSizes(ImageFormat.JPEG)));
            b.append(" · RAW ").append(has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_RAW) ? mp(map.getOutputSizes(ImageFormat.RAW_SENSOR)) : "-").append('\n');
        }
        android.util.Size array = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE);
        if( array != null )
            b.append(indent).append("  Pixel array ").append(array.getWidth()).append('×').append(array.getHeight());
        float[] apertures = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES);
        if( apertures != null && apertures.length > 0 )
            b.append(" · f/").append(apertures[0]);
        b.append('\n');
        if( Build.VERSION.SDK_INT >= 31 ) {
            android.util.Size fullArray = c.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE_MAXIMUM_RESOLUTION);
            b.append(indent).append("  Ultra High Resolution: ").append(has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_ULTRA_HIGH_RESOLUTION_SENSOR) ? "✓" : "✗");
            if( fullArray != null )
                b.append(" · ").append(fullArray.getWidth()).append('×').append(fullArray.getHeight());
            b.append('\n');
            StreamConfigurationMap max = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP_MAXIMUM_RESOLUTION);
            if( max != null )
                b.append(indent).append("  ").append(getString(R.string.ob_max_res)).append(' ').append(mp(max.getOutputSizes(ImageFormat.JPEG))).append(" JPEG · ").append(mp(max.getOutputSizes(ImageFormat.RAW_SENSOR))).append(" RAW\n");
        }
        b.append(indent).append("  ").append(getString(R.string.ob_manual_exposure)).append(": ").append(has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) ? "✓" : "✗");
        b.append(" · Burst: ").append(has(caps, CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_BURST_CAPTURE) ? "✓" : "✗").append('\n');
        float[] focal = c.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
        if( focal != null && focal.length > 0 )
            b.append(indent).append(String.format(Locale.ROOT, "  %.1f mm\n", focal[0]));
        if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ) {
            Set<String> physical = c.getPhysicalCameraIds();
            if( !physical.isEmpty() ) {
                b.append(indent).append("  ").append(getString(R.string.ob_lenses)).append(":\n");
                for(String p : physical)
                    describe(b, m, p, indent + "    ");
            }
        }
    }

    private String report() {
        StringBuilder b = new StringBuilder();
        b.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n\n");
        try {
            CameraManager m = (CameraManager)getSystemService(Context.CAMERA_SERVICE);
            for(String id : m.getCameraIdList()) {
                describe(b, m, id, "");
                b.append('\n');
            }
        }
        catch(CameraAccessException | RuntimeException e) {
            b.append(e);
        }
        return b.toString();
    }
}
