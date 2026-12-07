/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Bundle;
import android.util.Size;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import net.sourceforge.opencamera.R;

import java.util.List;

/** All cameras of the phone: show them on the camera screen, name them, choose their size. */
public final class CamerasActivity extends Activity {
    private LinearLayout body;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.addView(Ui.topBar(this, getString(R.string.ob_cameras)));
        ScrollView scroll = new ScrollView(this);
        body = Ui.column(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        Ui.setRoot(this, root);
        build();
    }

    static String resolutionText(Context c, CameraList.Entry e) {
        String saved = ObPrefs.cameraResolution(c, e.key);
        if( saved == null ) {
            Size auto = CameraList.autoSize(CameraList.photoSizes(c, e));
            return auto == null ? c.getString(R.string.ob_resolution_auto) : c.getString(R.string.ob_resolution_auto_is, CameraList.sizeLabel(auto.getWidth(), auto.getHeight()));
        }
        String[] p = saved.split(" ");
        return p.length == 2 ? CameraList.sizeLabel(Integer.parseInt(p[0]), Integer.parseInt(p[1])) : saved;
    }

    static void chooseResolution(Activity a, CameraList.Entry e, Runnable after) {
        List<Size> sizes = CameraList.photoSizes(a, e);
        String[] labels = new String[sizes.size()+1];
        Size auto = CameraList.autoSize(sizes);
        labels[0] = auto == null ? a.getString(R.string.ob_resolution_auto) : a.getString(R.string.ob_resolution_auto_is, CameraList.sizeLabel(auto.getWidth(), auto.getHeight()));
        for(int i=0;i<sizes.size();i++)
            labels[i+1] = CameraList.sizeLabel(sizes.get(i).getWidth(), sizes.get(i).getHeight());
        new AlertDialog.Builder(a).setTitle(R.string.ob_resolution).setItems(labels, (d, w) -> {
            ObPrefs.setCameraResolution(a, e.key, w == 0 ? null : sizes.get(w-1).getWidth() + " " + sizes.get(w-1).getHeight());
            after.run();
        }).show();
    }

    private void rename(CameraList.Entry e) {
        EditText t = new EditText(this);
        t.setSingleLine(true);
        t.setText(ObPrefs.cameraName(this, e.key));
        t.setHint(e.autoName);
        new AlertDialog.Builder(this).setTitle(R.string.ob_camera_name).setView(t).setPositiveButton(android.R.string.ok, (d, w) -> {
            ObPrefs.setCameraName(this, e.key, t.getText().toString());
            build();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void build() {
        body.removeAllViews();
        for(CameraList.Entry e : CameraList.byFactor(CameraList.load(this))) {
            String id = "ID " + e.cameraId + (e.aperture > 0 ? String.format(java.util.Locale.ROOT, " · f/%.1f", e.aperture) : "")
                    + (e.logical ? " · " + getString(R.string.ob_camera_logical) : "") + (e.duplicate ? " · " + getString(R.string.ob_camera_duplicate) : "");
            Ui.section(this, body, CameraList.displayName(this, e) + " · " + id);
            Ui.switchRow(this, body, getString(R.string.ob_camera_show), null, CameraList.shown(this, e), (b, on) -> ObPrefs.setCameraShown(this, e.key, on));
            Ui.valueRow(this, body, getString(R.string.ob_camera_name), CameraList.displayName(this, e), v -> rename(e));
            Ui.valueRow(this, body, getString(R.string.ob_resolution), resolutionText(this, e), v -> chooseResolution(this, e, this::build));
            List<Size> sizes = CameraList.photoSizes(this, e);
            long offered = sizes.isEmpty() ? 0 : (long)sizes.get(0).getWidth()*sizes.get(0).getHeight();
            if( offered > 0 && e.sensorPixels > offered*5/4 ) {
                TextView note = Ui.text(this, getString(R.string.ob_sensor_limit, Math.round(e.sensorPixels/1e6), offered/1e6), 13, Ui.TEXT);
                note.setPadding(Ui.dp(this, 16), Ui.dp(this, 4), Ui.dp(this, 16), Ui.dp(this, 8));
                body.addView(note);
            }
        }
    }
}
