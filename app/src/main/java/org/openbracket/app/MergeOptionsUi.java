/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;

import org.openbracket.core.MergeRecipe;
import org.openbracket.core.SuperHdr;
import org.openbracket.core.ToneOps;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The merge options, the same in the gear of the review and in the settings. */
final class MergeOptionsUi {
    private MergeOptionsUi() { }

    interface Store {
        MergeRecipe get();
        void set(MergeRecipe r);
    }

    static final int[] TONE_NAMES = {R.string.ob_tone_natural, R.string.ob_tone_filmic, R.string.ob_tone_bright, R.string.ob_tone_detail,
            R.string.ob_tone_shadows, R.string.ob_tone_clear, R.string.ob_tone_night};
    /** Series as exposures and frames per exposure; 0 exposures is Auto. */
    static final int[][] SERIES = {{3, 1}, {3, 2}, {5, 1}, {5, 2}, {7, 1}, {0, 1}};

    static String seriesLabel(Activity a, int count, boolean twice) {
        return (count == 0 ? a.getString(R.string.ob_series_auto) : String.valueOf(count)) + (twice ? "×2" : "×1");
    }

    static void chooseSeries(Activity a, Runnable after) {
        String[] names = new String[SERIES.length];
        for(int i=0;i<names.length;i++)
            names[i] = seriesLabel(a, SERIES[i][0], SERIES[i][1] == 2);
        new AlertDialog.Builder(a).setTitle(R.string.ob_series_length).setItems(names, (d, w) -> {
            ObPrefs.setSeries(a, SERIES[w][0]);
            ObPrefs.setFlag(a, ObPrefs.DOUBLE_SHOT, SERIES[w][1] == 2);
            if( after != null )
                after.run();
        }).show();
    }

    static String superName(Activity a, MergeRecipe r) {
        return a.getString(r.superTone == SuperHdr.OPEN ? R.string.ob_look_s1 : r.superTone == SuperHdr.DEEP ? R.string.ob_look_s2 : R.string.ob_off);
    }

    /** Fills body. withSeries adds the series length, which works from the next picture on. */
    static void build(Activity a, LinearLayout body, Store store, boolean withSeries, Runnable rebuild) {
        MergeRecipe o = store.get();
        final Switch[] needOwn = new Switch[6];
        Ui.switchRow(a, body, a.getString(R.string.ob_own_merger), a.getString(R.string.ob_own_merger_hint), o.ownMerger, (b, on) -> {
            MergeRecipe r = store.get();
            r.ownMerger = on;
            store.set(r);
            for(Switch s : needOwn)
                s.setEnabled(on);
        });
        needOwn[0] = Ui.switchRow(a, body, a.getString(R.string.ob_ghosts), a.getString(R.string.ob_ghosts_hint), o.reduceGhosts, (b, on) -> {
            MergeRecipe r = store.get();
            r.reduceGhosts = on;
            store.set(r);
        });
        needOwn[1] = Ui.switchRow(a, body, a.getString(R.string.ob_raw_merge), a.getString(R.string.ob_raw_merge_hint), o.raw, (b, on) -> {
            MergeRecipe r = store.get();
            r.raw = on;
            store.set(r);
        });
        needOwn[2] = Ui.switchRow(a, body, a.getString(R.string.ob_calm_lights), a.getString(R.string.ob_calm_lights_hint), o.calmLights, (b, on) -> {
            MergeRecipe r = store.get();
            r.calmLights = on;
            store.set(r);
        });
        needOwn[3] = Ui.switchRow(a, body, a.getString(R.string.ob_spots), a.getString(R.string.ob_spots_hint), o.removeSpots, (b, on) -> {
            MergeRecipe r = store.get();
            r.removeSpots = on;
            store.set(r);
        });
        needOwn[4] = Ui.switchRow(a, body, a.getString(R.string.ob_denoise), a.getString(R.string.ob_denoise_hint), o.denoise, (b, on) -> {
            MergeRecipe r = store.get();
            r.denoise = on;
            store.set(r);
        });
        needOwn[5] = Ui.switchRow(a, body, a.getString(R.string.ob_use_tracking), a.getString(R.string.ob_use_tracking_hint), o.useTracking, (b, on) -> {
            MergeRecipe r = store.get();
            r.useTracking = on;
            store.set(r);
        });
        for(Switch s : needOwn)
            s.setEnabled(o.ownMerger);
        final TextView[] tone = new TextView[1], sup = new TextView[1];
        tone[0] = Ui.valueRow(a, body, a.getString(R.string.ob_tone), a.getString(TONE_NAMES[o.tone]), v -> {
            String[] names = new String[TONE_NAMES.length];
            for(int i=0;i<names.length;i++)
                names[i] = a.getString(TONE_NAMES[i]) + (i > ToneOps.BRIGHT ? " · " + a.getString(R.string.ob_needs_own) : "");
            new AlertDialog.Builder(a).setTitle(R.string.ob_tone).setItems(names, (d, w) -> {
                MergeRecipe r = store.get();
                r.tone = w;
                store.set(r);
                tone[0].setText(names[w]);
            }).show();
        });
        sup[0] = Ui.valueRow(a, body, a.getString(R.string.ob_cat_super), superName(a, o), v -> {
            String[] names = {a.getString(R.string.ob_off), a.getString(R.string.ob_look_s1), a.getString(R.string.ob_look_s2)};
            new AlertDialog.Builder(a).setItems(names, (d, w) -> {
                MergeRecipe r = store.get();
                r.superTone = w;
                store.set(r);
                sup[0].setText(superName(a, r));
            }).show();
        });
        percentSlider(a, body, a.getString(R.string.ob_tone_strength), o.toneAmount, p -> {
            MergeRecipe r = store.get();
            r.toneAmount = p;
            store.set(r);
        });
        percentSlider(a, body, a.getString(R.string.ob_super_strength), o.superAmount, p -> {
            MergeRecipe r = store.get();
            r.superAmount = p;
            store.set(r);
        });
        if( withSeries ) {
            final TextView[] series = new TextView[1];
            series[0] = Ui.valueRow(a, body, a.getString(R.string.ob_series_length), seriesLabel(a, ObPrefs.series(a), ObPrefs.doubleShot(a)),
                    v -> chooseSeries(a, () -> series[0].setText(seriesLabel(a, ObPrefs.series(a), ObPrefs.doubleShot(a)))));
        }
        Ui.valueRow(a, body, a.getString(R.string.ob_recipe), a.getString(R.string.ob_recipe_choose), v -> chooseRecipe(a, store, rebuild));
    }

    interface Percent { void set(int p); }

    /** A labelled slider from 0 to 100 % that shows its value. */
    static void percentSlider(Activity a, LinearLayout body, String label, int value, Percent change) {
        TextView t = Ui.text(a, label + ": " + value + " %", 14, 0xFFB8B8C0);
        body.addView(t, Ui.margins(a, Ui.MATCH, Ui.WRAP, 0, 16, 8, 16, 0));
        SeekBar amount = new SeekBar(a);
        amount.setMax(100);
        amount.setProgress(value);
        amount.setContentDescription(label);
        amount.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean u) {
                t.setText(label + ": " + p + " %");
                if( u )
                    change.set(p);
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        body.addView(amount, Ui.margins(a, Ui.MATCH, Ui.dp(a, 44), 0, 12, 0, 12, 0));
    }

    static String[] builtInNames(Activity a) {
        int[] labels = {R.string.ob_recipe_natural, R.string.ob_recipe_detail, R.string.ob_recipe_open, R.string.ob_recipe_deep,
                R.string.ob_recipe_shadows, R.string.ob_recipe_night};
        String[] r = new String[labels.length];
        for(int i=0;i<r.length;i++)
            r[i] = a.getString(labels[i]);
        return r;
    }

    /** Built-in recipes and the favourites saved in the filters. */
    static void chooseRecipe(Activity a, Store store, Runnable rebuild) {
        MergeRecipe[] builtIn = MergeRecipe.builtIn();
        String[] builtNames = builtInNames(a);
        final List<String> names = new ArrayList<>();
        final List<MergeRecipe> recipes = new ArrayList<>();
        for(int i=0;i<builtIn.length;i++) {
            names.add(builtNames[i]);
            recipes.add(builtIn[i]);
        }
        for(Map.Entry<String, String> e : ObPrefs.recipes(a).entrySet()) {
            names.add("★ " + e.getKey());
            recipes.add(MergeRecipe.parse(e.getValue()));
        }
        new AlertDialog.Builder(a).setTitle(R.string.ob_recipe).setItems(names.toArray(new String[0]), (d, w) -> {
            store.set(recipes.get(w).copy());
            Toast.makeText(a, names.get(w), Toast.LENGTH_SHORT).show();
            if( rebuild != null )
                rebuild.run();
        }).show();
    }
}
