/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import net.sourceforge.opencamera.R;

import org.openbracket.core.FileNamer;
import org.openbracket.core.MergeRecipe;

import java.util.ArrayList;
import java.util.List;

/** Settings of the design mockup. Everything here is a function of OpenBracket itself. */
public final class SettingsActivity extends Activity {
    private LinearLayout body;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = Ui.column(this);
        root.addView(Ui.topBar(this, getString(R.string.ob_settings)));
        ScrollView scroll = new ScrollView(this);
        body = Ui.column(this);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        Ui.setRoot(this, root);
    }

    @Override protected void onResume() {
        super.onResume();
        build();
    }

    private void flagRow(String key, boolean def, int label, Integer hint) {
        Ui.switchRow(this, body, getString(label), hint == null ? null : getString(hint), ObPrefs.flag(this, key, def),
                (b, on) -> ObPrefs.setFlag(this, key, on));
    }

    private void build() {
        body.removeAllViews();
        Ui.section(this, body, getString(R.string.ob_section_capture));
        flagRow(ObPrefs.ZONES, true, R.string.ob_zones, R.string.ob_zones_hint);
        flagRow(ObPrefs.RAW, false, R.string.ob_pref_raw, R.string.ob_pref_raw_hint);
        flagRow(ObPrefs.KEEP_ORIGINALS, true, R.string.ob_pref_keep, R.string.ob_pref_keep_hint);
        flagRow(ObPrefs.SAVE_BASE, true, R.string.ob_pref_base, R.string.ob_pref_base_hint);
        flagRow(ObPrefs.EDIT_AFTER, true, R.string.ob_pref_edit_after, R.string.ob_pref_edit_after_hint);
        flagRow(ObPrefs.SHUTTER_SOUND, true, R.string.ob_pref_sound, null);

        Ui.section(this, body, getString(R.string.ob_merge_options));
        MergeOptionsUi.build(this, body, new MergeOptionsUi.Store() {
            @Override public MergeRecipe get() { return ObPrefs.options(SettingsActivity.this); }
            @Override public void set(MergeRecipe r) { ObPrefs.setOptions(SettingsActivity.this, r); }
        }, true, this::build);

        if( ObPrefs.twilight(this) ) {
            Ui.section(this, body, getString(R.string.ob_section_night));
            intRow("ob_night_stages", R.string.ob_night_stages, ObPrefs.nightStages(this), new int[]{3, 5, 7}, "%d");
            intRow("ob_night_per_stage", R.string.ob_night_per_stage, ObPrefs.nightPerStage(this), new int[]{1, 2, 3, 4, 5}, "%d");
            rawModeRow();
            flagRow("ob_keep_raw", false, R.string.ob_keep_raw, R.string.ob_keep_raw_hint);
            flagRow("ob_night_auto", true, R.string.ob_night_auto, R.string.ob_night_auto_hint);
            intRow("ob_night_hand", R.string.ob_night_hand, ObPrefs.nightHandMs(this), new int[]{125, 250, 500}, "%d ms");
            intRow("ob_night_still", R.string.ob_night_still, ObPrefs.nightStillMs(this), new int[]{500, 1000, 2000, 4000}, "%d ms");
            flagRow("ob_night_wait", true, R.string.ob_night_wait, R.string.ob_night_wait_hint);
            flagRow("ob_night_keep", false, R.string.ob_night_keep, R.string.ob_night_keep_hint);
            Ui.valueRow(this, body, getString(R.string.ob_night_merge), "", v -> {
                android.widget.ScrollView scroll = new android.widget.ScrollView(this);
                LinearLayout inner = Ui.column(this);
                scroll.addView(inner);
                final AlertDialog[] d = new AlertDialog[1];
                MergeOptionsUi.build(this, inner, new MergeOptionsUi.Store() {
                    @Override public MergeRecipe get() { return ObPrefs.nightOptions(SettingsActivity.this); }
                    @Override public void set(MergeRecipe r) { ObPrefs.setNightOptions(SettingsActivity.this, r); }
                }, false, () -> { if( d[0] != null ) d[0].dismiss(); });
                d[0] = new AlertDialog.Builder(this).setTitle(R.string.ob_night_merge).setView(scroll).setPositiveButton(android.R.string.ok, null).show();
            });
        }

        Ui.section(this, body, getString(R.string.ob_section_cameras));
        List<CameraList.Entry> cameras = CameraList.load(this);
        CameraList.Entry current = CameraList.find(cameras, ObPrefs.camera(this));
        Ui.valueRow(this, body, getString(R.string.ob_cameras), getString(R.string.ob_cameras_found, cameras.size()),
                v -> startActivity(new Intent(this, CamerasActivity.class)));
        if( current != null ) {
            Ui.valueRow(this, body, getString(R.string.ob_resolution), CamerasActivity.resolutionText(this, current),
                    v -> CamerasActivity.chooseResolution(this, current, this::build));
        }

        Ui.section(this, body, getString(R.string.ob_section_storage));
        Ui.valueRow(this, body, getString(R.string.ob_storage), volumeName(ObPrefs.volume(this)), v -> chooseVolume());
        Ui.valueRow(this, body, getString(R.string.ob_folder), ObPrefs.relativeMain(this), v -> editFolder());
        Ui.valueRow(this, body, getString(R.string.ob_quality), ObPrefs.quality(this) + " %", v -> chooseQuality());
        Ui.valueRow(this, body, getString(R.string.ob_names), FileNamer.name(ObPrefs.namePattern(this), new java.util.Date(), "HDR", "1x") + "_HDR.jpg", v -> editPattern());

        Ui.section(this, body, getString(R.string.ob_section_privacy));
        Ui.switchRow(this, body, getString(R.string.ob_pref_metadata), getString(R.string.ob_pref_metadata_summary), ObPrefs.metadataOff(this), (b, on) -> {
            ObPrefs.setFlag(this, ObPrefs.METADATA_OFF, on);
            if( on )
                ObPrefs.setFlag(this, ObPrefs.LOCATION, false);
        });
        Ui.switchRow(this, body, getString(R.string.ob_pref_map), getString(R.string.ob_pref_map_summary), ObPrefs.mapEnabled(this), (b, on) -> ObPrefs.setMapEnabled(this, on));
        Ui.valueRow(this, body, getString(R.string.ob_pref_tile), ObPrefs.tileUrl(this), v -> editTileUrl());

        Ui.section(this, body, getString(R.string.ob_section_dev));
        Ui.switchRow(this, body, getString(R.string.ob_dev_twilight), getString(R.string.ob_dev_twilight_hint), ObPrefs.twilight(this), (b, on) -> {
            ObPrefs.setTwilight(this, on);
            body.post(this::build); // shows or hides the twilight settings
        });

        Ui.section(this, body, getString(R.string.ob_section_info));
        Ui.valueRow(this, body, getString(R.string.ob_device_check), "", v -> startActivity(new Intent(this, DeviceCheckActivity.class)));
        Ui.valueRow(this, body, getString(R.string.ob_licences), "GPL-3.0-or-later", v ->
                new AlertDialog.Builder(this).setTitle(R.string.ob_licences).setMessage(R.string.ob_licence_text)
                        .setNeutralButton(R.string.ob_licence_read, (d, w) -> showLicence()).setPositiveButton(android.R.string.ok, null).show());
    }

    /** The full licence text ships with the app, as GPL section 4 asks. */
    private void showLicence() {
        StringBuilder b = new StringBuilder();
        try( java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(getAssets().open("gpl-3.0.txt"), java.nio.charset.StandardCharsets.UTF_8)) ) {
            String line;
            while( (line = r.readLine()) != null )
                b.append(line).append('\n');
        }
        catch(java.io.IOException e) {
            b.append("https://www.gnu.org/licenses/gpl-3.0.html");
        }
        new AlertDialog.Builder(this).setTitle("GNU GPL").setMessage(b).setPositiveButton(android.R.string.ok, null).show();
    }

    private String volumeName(String volume) {
        return ObPrefs.VOLUME_PRIMARY.equals(volume) ? getString(R.string.ob_storage_internal) : getString(R.string.ob_storage_sd, volume);
    }

    private void chooseVolume() {
        List<String> volumes = new ArrayList<>(MediaStore.getExternalVolumeNames(this));
        String[] labels = new String[volumes.size()];
        for(int i=0;i<labels.length;i++)
            labels[i] = volumeName(volumes.get(i));
        new AlertDialog.Builder(this).setTitle(R.string.ob_storage).setItems(labels, (d, w) -> {
            ObPrefs.sp(this).edit().putString(ObPrefs.VOLUME, volumes.get(w)).apply();
            build();
        }).show();
    }

    private EditText field(String value, int type) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setText(value);
        return e;
    }

    private void editFolder() {
        EditText e = field(ObPrefs.folder(this), InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle(R.string.ob_folder).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            ObPrefs.sp(this).edit().putString(ObPrefs.FOLDER, e.getText().toString()).apply();
            build();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    /** RAW of night series: RAW+JPEG (3 RAW), JPEG only or RAW only (at most 5 frames). */
    private void rawModeRow() {
        final String[] modes = {org.openbracket.core.RawPlan.MIX, org.openbracket.core.RawPlan.JPEG, org.openbracket.core.RawPlan.RAW};
        final String[] names = {getString(R.string.ob_raw_mix), getString(R.string.ob_raw_jpeg), getString(R.string.ob_raw_only)};
        String now = ObPrefs.nightRawMode(this);
        int at = java.util.Arrays.asList(modes).indexOf(now);
        Ui.valueRow(this, body, getString(R.string.ob_night_raw), names[Math.max(0, at)], v ->
            new AlertDialog.Builder(this).setTitle(R.string.ob_night_raw).setMessage(R.string.ob_night_raw_hint).setItems(names, (d, w) -> {
                ObPrefs.setNightRawMode(this, modes[w]);
                build();
            }).show());
    }

    private void intRow(String key, int label, int value, int[] choices, String format) {
        Ui.valueRow(this, body, getString(label), String.format(java.util.Locale.GERMANY, format, value), v -> {
            String[] names = new String[choices.length];
            for(int i=0;i<names.length;i++)
                names[i] = String.format(java.util.Locale.GERMANY, format, choices[i]);
            new AlertDialog.Builder(this).setTitle(label).setItems(names, (d, w) -> {
                ObPrefs.setInt(this, key, choices[w]);
                build();
            }).show();
        });
    }

    private void editPattern() {
        EditText e = field(ObPrefs.namePattern(this), InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle(R.string.ob_names).setMessage(R.string.ob_names_hint).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            ObPrefs.setNamePattern(this, e.getText().toString().trim());
            build();
        }).setNeutralButton(R.string.ob_names_reset, (d, w) -> {
            ObPrefs.setNamePattern(this, FileNamer.DEFAULT);
            build();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void editTileUrl() {
        EditText e = field(ObPrefs.tileUrl(this), InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(this).setTitle(R.string.ob_pref_tile).setMessage(R.string.ob_pref_tile_summary).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            ObPrefs.sp(this).edit().putString(ObPrefs.TILE_URL, e.getText().toString().trim()).apply();
            build();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void chooseQuality() {
        int[] values = {85, 90, 95, 100};
        String[] labels = {"85 %", "90 %", "95 %", "100 %"};
        new AlertDialog.Builder(this).setTitle(R.string.ob_quality).setItems(labels, (d, w) -> {
            ObPrefs.sp(this).edit().putInt(ObPrefs.QUALITY, values[w]).apply();
            build();
        }).show();
    }
}
