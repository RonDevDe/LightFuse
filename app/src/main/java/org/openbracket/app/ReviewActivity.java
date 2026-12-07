/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.HDRProcessorException;
import net.sourceforge.opencamera.R;
import org.openbracket.core.AutoPick;
import org.openbracket.core.FrameAnalysis;
import org.openbracket.core.MergeRecipe;
import org.openbracket.core.SuperHdr;
import org.openbracket.core.ToneOps;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Check of a series before merging: all frames, a merge preview, an overlay and a difference view,
 * so frames with movement can be left out. The filters come next, and back leads here again.
 */
public final class ReviewActivity extends Activity {
    private static final String EXTRA_FRAMES = "frames", EXTRA_BASE = "base", EXTRA_SESSION = "session";
    private static final int PREVIEW_EDGE = 1200, ANALYSIS_WIDTH = 320;
    private static final int VIEW_MERGE = 0, VIEW_OVERLAY = 1, VIEW_DIFFERENCE = 2;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Bitmap> frames = new ArrayList<>();
    private final List<int[]> lumas = new ArrayList<>(), smalls = new ArrayList<>();
    private List<FrameAnalysis.Frame> analysis;
    private ArrayList<Uri> uris;
    private boolean[] chosen;
    private double[] known; // exposure time times ISO per frame, or null
    private String autoNote;
    private String base;
    private boolean session;
    private int lumaW, lumaH;
    private int view = VIEW_MERGE;
    private MergeRecipe options;
    private volatile String note;
    private ImageView image;
    private ProgressBar busy;
    private TextView verdict;
    private LinearLayout strip, viewChips, toneChips;
    private android.widget.Button next;
    private volatile int generation;
    private volatile boolean destroyed;

    static void open(Activity a, ArrayList<Uri> frames, String base) {
        a.startActivity(new Intent(a, ReviewActivity.class).putParcelableArrayListExtra(EXTRA_FRAMES, frames).putExtra(EXTRA_BASE, base).putExtra(EXTRA_SESSION, true));
    }

    static void openFromGallery(Activity a, ArrayList<Uri> frames, String base) {
        a.startActivity(new Intent(a, ReviewActivity.class).putParcelableArrayListExtra(EXTRA_FRAMES, frames).putExtra(EXTRA_BASE, base).putExtra(EXTRA_SESSION, false));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        uris = getIntent().getParcelableArrayListExtra(EXTRA_FRAMES);
        base = getIntent().getStringExtra(EXTRA_BASE);
        session = getIntent().getBooleanExtra(EXTRA_SESSION, false);
        if( uris == null || uris.isEmpty() ) {
            finish();
            return;
        }
        LinearLayout root = Ui.column(this);
        LinearLayout bar = Ui.topBar(this, getString(R.string.ob_review));
        options = org.openbracket.core.FileNamer.isNight(getIntent().getStringExtra(EXTRA_BASE)) ? ObPrefs.nightOptions(this) : ObPrefs.options(this);
        bar.addView(Ui.chip(this, getString(R.string.ob_best), false, v -> chooseBest()));
        bar.addView(Ui.chip(this, getString(R.string.ob_auto), false, v -> autoChoose()), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        android.widget.Button gear = Ui.chip(this, "\u2699", false, v -> showOptions());
        gear.setContentDescription(getString(R.string.ob_merge_options));
        bar.addView(gear, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        root.addView(bar);
        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(0xFF000000);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(getString(R.string.ob_review_preview));
        stage.addView(image, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        busy = new ProgressBar(this);
        stage.addView(busy, new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44), Gravity.CENTER));
        root.addView(stage, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        verdict = Ui.text(this, "", 13, Ui.TEXT);
        verdict.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        root.addView(verdict);
        viewChips = Ui.chipRow(this, root);
        toneChips = Ui.chipRow(this, root);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        strip = Ui.row(this);
        strip.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        scroll.addView(strip);
        root.addView(scroll);
        next = Ui.button(this, getString(R.string.ob_to_filters), true, v -> mergeFull());
        next.setEnabled(false);
        root.addView(next, Ui.margins(this, Ui.MATCH, Ui.WRAP, 0, 12, 8, 12, 10));
        Ui.setRoot(this, root);
        renderChips();
        load();
    }

    private void load() {
        final Context app = getApplicationContext();
        worker.execute(() -> {
            try {
                List<Bitmap> loaded = new ArrayList<>();
                List<int[]> luma = new ArrayList<>(), small = new ArrayList<>();
                int w = 0, h = 0;
                for(Uri u : uris) {
                    Bitmap b = MediaRepo.decode(app, u, uris.size() > 9 ? PREVIEW_EDGE/2 : PREVIEW_EDGE);
                    if( b == null )
                        throw new IOException("cannot read frame");
                    if( w == 0 ) {
                        w = ANALYSIS_WIDTH;
                        h = Math.max(1, ANALYSIS_WIDTH*b.getHeight()/b.getWidth());
                    }
                    if( !loaded.isEmpty() && (b.getWidth() != loaded.get(0).getWidth() || b.getHeight() != loaded.get(0).getHeight()) )
                        throw new IOException("different sizes");
                    loaded.add(b);
                    int[] pixels = pixels(b, w, h);
                    small.add(pixels);
                    luma.add(luma(pixels));
                }
                final List<FrameAnalysis.Frame> result = FrameAnalysis.analyze(luma, w, h);
                final double[] exposures = MediaRepo.exposures(app, uris);
                final int fw = w, fh = h;
                main.post(() -> {
                    if( destroyed )
                        return;
                    frames.addAll(loaded);
                    lumas.addAll(luma);
                    smalls.addAll(small);
                    lumaW = fw;
                    lumaH = fh;
                    analysis = result;
                    known = exposures;
                    chosen = recommended();
                    next.setEnabled(true);
                    renderStrip();
                    if( night() && ObPrefs.nightAuto(this) )
                        autoChoose();
                    else
                        refresh();
                });
            }
            catch(IOException | RuntimeException | OutOfMemoryError e) {
                main.post(() -> {
                    if( !destroyed ) {
                        Toast.makeText(this, R.string.ob_review_failed, Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
            }
        });
    }

    private static int[] pixels(Bitmap b, int w, int h) {
        Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
        int[] p = new int[w*h];
        s.getPixels(p, 0, w, 0, 0, w, h);
        if( s != b )
            s.recycle();
        return p;
    }

    private static int[] luma(int[] argb) {
        int[] p = new int[argb.length];
        for(int i=0;i<p.length;i++) {
            int c = argb[i];
            p[i] = (54*((c>>16)&255) + 183*((c>>8)&255) + 19*(c&255))>>8;
        }
        return p;
    }

    private boolean[] recommended() {
        boolean[] on = options.ownMerger ? FrameAnalysis.recommendAll(analysis) : FrameAnalysis.recommend(analysis);
        float[] motion = NightLog.get(this, base);
        if( motion != null && motion.length == on.length ) {
            // frames released while the points were red are left out, as long as others remain
            for(int i=0;i<on.length;i++)
                if( on[i] && org.openbracket.core.NightTracker.stillLevel(motion[i]) == 2 && countOn(on) > 1 )
                    on[i] = false;
        }
        return on;
    }

    private static int countOn(boolean[] on) {
        int n = 0;
        for(boolean b : on)
            n += b ? 1 : 0;
        return n;
    }

    private String baseVerdict() {
        int level = FrameAnalysis.movementLevel(analysis, chosen);
        int[] labels = {R.string.ob_movement_low, R.string.ob_movement_some, R.string.ob_movement_high};
        return getString(R.string.ob_chosen, chosenCount(), frames.size()) + " · " + getString(labels[level]) + (autoNote != null ? "\n" + autoNote : "");
    }

    private String notes(Merger.Result r) {
        StringBuilder b = new StringBuilder();
        if( r.unaligned > 0 )
            b.append(getString(R.string.ob_unaligned, r.unaligned));
        if( r.spots > 0 )
            b.append(b.length() > 0 ? " · " : "").append(getString(R.string.ob_spots_removed, r.spots));
        return b.toString();
    }

    private Merger.Tone tone() {
        Merger.Tone t = Merger.Tone.values()[options.tone];
        return !options.ownMerger && t.ordinal() > Merger.Tone.BRIGHT.ordinal() ? Merger.Tone.NATURAL : t;
    }

    private boolean night() {
        return org.openbracket.core.FileNamer.isNight(base);
    }

    private void changed() {
        if( night() )
            ObPrefs.setNightOptions(this, options);
        else
            ObPrefs.setOptions(this, options);
    }

    private final MergeOptionsUi.Store store = new MergeOptionsUi.Store() {
        @Override public MergeRecipe get() { return options.copy(); }
        @Override public void set(MergeRecipe r) {
            options = r;
            changed();
        }
    };

    /** The optional parts of the merge. All of it is remembered until it is changed. */
    private void showOptions() {
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout body = Ui.column(this);
        scroll.addView(body);
        final AlertDialog[] dialog = new AlertDialog[1];
        MergeOptionsUi.build(this, body, store, !night(), () -> {
            if( dialog[0] != null )
                dialog[0].dismiss();
        });
        dialog[0] = new AlertDialog.Builder(this).setTitle(R.string.ob_merge_options).setView(scroll).setPositiveButton(android.R.string.ok, null).setOnDismissListener(d -> {
            renderChips();
            refresh();
        }).show();
    }

    private void renderChips() {
        viewChips.removeAllViews();
        int[][] views = {{VIEW_MERGE, R.string.ob_view_merge}, {VIEW_OVERLAY, R.string.ob_view_overlay}, {VIEW_DIFFERENCE, R.string.ob_view_difference}};
        for(int[] v : views) {
            viewChips.addView(Ui.chip(this, getString(v[1]), view == v[0], x -> {
                view = v[0];
                renderChips();
                refresh();
            }));
            viewChips.addView(Ui.chipGap(this));
        }
        toneChips.removeAllViews();
        Object[][] all = new Object[MergeOptionsUi.TONE_NAMES.length][];
        for(int i=0;i<all.length;i++)
            all[i] = new Object[]{Merger.Tone.values()[i], MergeOptionsUi.TONE_NAMES[i]};
        Object[][] tones = options.ownMerger ? all : java.util.Arrays.copyOf(all, 3);
        for(Object[] t : tones) {
            toneChips.addView(Ui.chip(this, getString((Integer)t[1]), tone() == t[0], x -> {
                options.tone = ((Merger.Tone)t[0]).ordinal();
                changed();
                renderChips();
                if( view == VIEW_MERGE )
                    refresh();
            }));
            toneChips.addView(Ui.chipGap(this));
        }
    }

    /** The shifts the night control points measured for these frames, as share of the width. */
    private MergeRecipe tracked(MergeRecipe t, List<Integer> picks) {
        t.robust = night(); // HDR stays as it is, its steps are far apart
        NightLog.Entry e = NightLog.entry(this, base);
        if( e == null || picks == null ) {
            t.tracked = null;
            return t;
        }
        float[] r = new float[picks.size()*2];
        boolean any = false;
        for(int k=0;k<picks.size();k++) {
            float[] s = e.shift(picks.get(k), 1);
            r[k*2] = s == null ? Float.NaN : s[0];
            r[k*2+1] = s == null ? Float.NaN : s[1];
            any |= s != null;
        }
        t.tracked = any ? r : null;
        return t;
    }

    private double[] knownOf(List<Integer> picks) {
        if( known == null )
            return null;
        double[] r = new double[picks.size()];
        for(int k=0;k<r.length;k++)
            r[k] = known[picks.get(k)];
        return r;
    }

    private List<Integer> picksOf(boolean[] on) {
        List<Integer> r = new ArrayList<>();
        for(int i=0;i<on.length;i++)
            if( on[i] )
                r.add(i);
        return r;
    }

    /**
     * The automatic choice, held against the normal frame: first which frames (least shake and
     * ghosts, then the most frames), then which tone method (clearly brighter, most detail in the
     * dark, least grain). Needs the own merger; it is switched on for this.
     */
    private void autoChoose() {
        if( analysis == null )
            return;
        if( !options.ownMerger ) {
            options.ownMerger = true;
            changed();
        }
        final MergeRecipe base = options.copy();
        final int normal = normalFrame();
        // frames: from the red difference areas, sharpness and the night movement; no probe merges
        final FrameAnalysis.Selection pick = FrameAnalysis.autoSelect(analysis, NightLog.get(this, this.base));
        final int run = ++generation;
        busy.setVisibility(View.VISIBLE);
        verdict.setText(R.string.ob_auto_running);
        worker.execute(() -> {
            try {
                int[] ref = smalls.get(normal);
                List<Integer> picks = picksOf(pick.on);
                // tone: one merge, four tone methods
                int[] tones = {ToneOps.NATURAL, ToneOps.CLEAR, ToneOps.NIGHT, ToneOps.FILMIC};
                Merger.Result r = mergeOf(picks, base, tones);
                AutoPick.Score[] toneScores = new AutoPick.Score[tones.length];
                for(int k=0;k<tones.length;k++)
                    toneScores[k] = AutoPick.score(ref, pixels(r.variants[k], lumaW, lumaH), lumaW, lumaH);
                int bestTone = AutoPick.chooseTone(toneScores);
                final Bitmap shown = r.variants[bestTone];
                for(int k=0;k<tones.length;k++)
                    if( k != bestTone )
                        r.variants[k].recycle();
                final int tone = tones[bestTone];
                final AutoPick.Score sc = toneScores[bestTone];
                main.post(() -> {
                    if( destroyed || run != generation )
                        return;
                    chosen = pick.on;
                    options.tone = tone;
                    changed();
                    String left = pick.byDifference + pick.byBlur + pick.byMotion == 0 ? getString(R.string.ob_auto_all)
                            : getString(R.string.ob_auto_left_out, pick.byDifference, pick.byBlur, pick.byMotion);
                    // against a nearly black comparison frame the brightness gain says nothing
                    boolean gainKnown = !Double.isNaN(sc.gainEv) && Math.abs(sc.gainEv) <= 8 && comparisonMeasurable();
                    autoNote = getString(R.string.ob_auto_result2, getString(MergeOptionsUi.TONE_NAMES[tone]), picks.size(),
                            gainKnown ? String.format(Locale.GERMANY, "%+.1f", sc.gainEv) : getString(R.string.ob_not_measurable), left);
                    busy.setVisibility(View.GONE);
                    image.setImageBitmap(shown);
                    renderStrip();
                    renderChips();
                    verdict.setText(baseVerdict());
                });
            }
            catch(IOException | RuntimeException | OutOfMemoryError e) {
                main.post(() -> {
                    if( destroyed )
                        return;
                    busy.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.ob_auto_failed, Toast.LENGTH_LONG).show();
                    refresh();
                });
            }
        });
    }

    private Merger.Result mergeOf(List<Integer> picks, MergeRecipe t, int[] tones) throws IOException {
        List<Bitmap> chosenFrames = new ArrayList<>();
        List<int[]> small = new ArrayList<>();
        for(int i : picks) {
            chosenFrames.add(frames.get(i));
            small.add(smalls.get(i));
        }
        return Merger.ownPreview(chosenFrames, small, lumaW, lumaH, tracked(t, picks), knownOf(picks), tones);
    }

    /**
     * The frame the result is compared with: the sharpest of the middle exposure; in the dark,
     * when that is nearly black, the brightest frame that is not washed out.
     */
    private int normalFrame() {
        int bright = -1;
        for(FrameAnalysis.Frame f : analysis)
            if( f.brightness < 170 && (bright < 0 || f.brightness > analysis.get(bright).brightness) )
                bright = f.index;
        int mid = middleFrame();
        return mid >= 0 && analysis.get(mid).brightness >= 25 || bright < 0 ? Math.max(0, mid) : bright;
    }

    private boolean comparisonMeasurable() {
        return !analysis.isEmpty() && analysis.get(normalFrame()).brightness >= org.openbracket.core.FrameAnalysis.MEASURABLE;
    }

    private int middleFrame() {
        int groups = 0;
        for(FrameAnalysis.Frame f : analysis)
            groups = Math.max(groups, f.group+1);
        int middle = groups/2, best = -1;
        for(FrameAnalysis.Frame f : analysis)
            if( f.group == middle && (best < 0 || f.sharpness > analysis.get(best).sharpness) )
                best = f.index;
        return best < 0 ? 0 : best;
    }

    private void chooseBest() {
        if( analysis == null )
            return;
        autoNote = null;
        chosen = recommended();
        renderStrip();
        refresh();
    }

    private int chosenCount() {
        int n = 0;
        for(boolean b : chosen)
            n += b ? 1 : 0;
        return n;
    }

    private String exposureName(int group, int groups) {
        if( groups > 3 )
            return getString(R.string.ob_exposure_step, group+1, groups);
        if( groups < 2 )
            return getString(R.string.ob_exposure_normal);
        if( group == 0 )
            return getString(R.string.ob_exposure_dark);
        if( group == groups-1 )
            return getString(R.string.ob_exposure_bright);
        return getString(R.string.ob_exposure_normal);
    }

    private void renderStrip() {
        strip.removeAllViews();
        int groups = 0;
        for(FrameAnalysis.Frame f : analysis)
            groups = Math.max(groups, f.group+1);
        for(FrameAnalysis.Frame f : analysis) {
            final int i = f.index;
            LinearLayout cell = Ui.column(this);
            int pad = Ui.dp(this, 3);
            cell.setPadding(pad, pad, pad, pad);
            cell.setBackgroundColor(chosen[i] ? Ui.ACCENT : 0xFF23272B);
            ImageView t = new ImageView(this);
            t.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.setImageBitmap(frames.get(i));
            t.setImageAlpha(chosen[i] ? 255 : 110);
            if( f.brightness < 40 ) {
                // dark frames are shown brighter, so their content can be judged
                float gain = (float)Math.min(12.0, 70.0/Math.max(2.0, f.brightness));
                t.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{gain,0,0,0,0, 0,gain,0,0,0, 0,0,gain,0,0, 0,0,0,1,0})));
            }
            cell.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.dp(this, 72)));
            float[] motion = NightLog.get(this, base);
            String text = exposureName(f.group, groups) + "\n" +
                    (f.brightness < org.openbracket.core.FrameAnalysis.MEASURABLE ? getString(R.string.ob_frame_dark)
                            : !f.measurable ? String.format(Locale.GERMANY, getString(R.string.ob_frame_values_noshift), f.sharpness)
                            : String.format(Locale.GERMANY, getString(R.string.ob_frame_values), f.sharpness, f.shiftPercent)) +
                    (motion != null && motion.length == analysis.size() ? "\n" + (Float.isNaN(motion[i]) ? getString(R.string.ob_frame_motion_unknown) : String.format(Locale.GERMANY, getString(R.string.ob_frame_motion), motion[i])) : "");
            TextView label = Ui.text(this, text, 11, chosen[i] ? 0xFF17120A : Ui.TEXT);
            label.setPadding(pad, pad, pad, pad);
            cell.addView(label, new LinearLayout.LayoutParams(Ui.dp(this, 96), Ui.WRAP));
            cell.setContentDescription(text);
            cell.setOnClickListener(v -> toggle(i));
            cell.setOnLongClickListener(v -> {
                showFrame(i);
                return true;
            });
            strip.addView(cell);
            strip.addView(Ui.chipGap(this));
        }
    }

    private void showFrame(int i) {
        ImageView v = new ImageView(this);
        v.setAdjustViewBounds(true);
        v.setImageBitmap(frames.get(i));
        new AlertDialog.Builder(this).setView(v).setPositiveButton(android.R.string.ok, null).show();
    }

    private void toggle(int i) {
        if( chosen[i] && chosenCount() == 1 ) {
            Toast.makeText(this, R.string.ob_need_one, Toast.LENGTH_SHORT).show();
            return;
        }
        chosen[i] = !chosen[i];
        autoNote = null;
        renderStrip();
        refresh();
    }

    private void refresh() {
        if( chosen == null )
            return;
        verdict.setText(baseVerdict());
        final int run = ++generation;
        final int mode = view;
        final MergeRecipe t = options.copy();
        final List<Integer> picks = new ArrayList<>();
        for(int i=0;i<chosen.length;i++) {
            if( chosen[i] )
                picks.add(i);
        }
        final Context app = getApplicationContext();
        busy.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            if( run != generation )
                return;
            Bitmap result = null;
            try {
                result = mode == VIEW_MERGE ? previewMerge(app, picks, t) : mode == VIEW_OVERLAY ? overlay(picks) : difference(picks);
            }
            catch(IOException | HDRProcessorException | RuntimeException | OutOfMemoryError ignored) { }
            final Bitmap shown = result;
            main.post(() -> {
                if( destroyed || run != generation )
                    return;
                busy.setVisibility(View.GONE);
                if( shown != null )
                    image.setImageBitmap(shown);
                String n = note;
                verdict.setText(baseVerdict() + (n != null ? "\n" + n : ""));
            });
        });
    }

    private Bitmap previewMerge(Context app, List<Integer> picks, MergeRecipe t) throws HDRProcessorException, IOException {
        if( t.ownMerger ) {
            List<Bitmap> chosenFrames = new ArrayList<>();
            List<int[]> small = new ArrayList<>();
            for(int i : picks) {
                chosenFrames.add(frames.get(i));
                small.add(smalls.get(i));
            }
            Merger.Result res = Merger.ownPreview(chosenFrames, small, lumaW, lumaH, tracked(t, picks), knownOf(picks));
            note = res.unaligned > 0 || res.spots > 0 ? notes(res) : null;
            return res.bitmap;
        }
        List<Bitmap> copies = new ArrayList<>();
        for(int i : picks)
            copies.add(frames.get(i).copy(Bitmap.Config.ARGB_8888, true));
        note = null;
        return Merger.withSuper(Merger.merge(app, copies, Merger.Tone.values()[t.tone > ToneOps.BRIGHT ? ToneOps.NATURAL : t.tone]), t);
    }

    private double brightness(int frame) {
        return Math.max(analysis.get(frame).brightness, 1.0);
    }

    private int reference(List<Integer> picks) {
        for(FrameAnalysis.Frame f : analysis) {
            if( f.shiftX == 0 && f.shiftY == 0 && f.difference == 0 && picks.contains(f.index) )
                return f.index;
        }
        return picks.get(0);
    }

    /** Frames laid on top of each other as they were taken, brightness matched. Shake shows as double edges. */
    private Bitmap overlay(List<Integer> picks) {
        Bitmap first = frames.get(picks.get(0));
        Bitmap out = Bitmap.createBitmap(first.getWidth(), first.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        double target = brightness(reference(picks));
        for(int k=0;k<picks.size();k++) {
            int i = picks.get(k);
            float gain = (float)Math.min(4.0, target/brightness(i));
            ColorMatrix m = new ColorMatrix(new float[]{gain,0,0,0,0, 0,gain,0,0,0, 0,0,gain,0,0, 0,0,0,1,0});
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new ColorMatrixColorFilter(m));
            p.setAlpha(Math.round(255f/(k+1)));
            canvas.drawBitmap(frames.get(i), 0, 0, p);
        }
        return out;
    }

    /** Grey picture with red where the chosen frames still differ after alignment. */
    private Bitmap difference(List<Integer> picks) {
        int ref = reference(picks);
        int[] heat = new int[lumaW*lumaH];
        for(int i : picks) {
            if( i == ref )
                continue;
            FrameAnalysis.Frame f = analysis.get(i);
            int dx = f.shiftX-analysis.get(ref).shiftX, dy = f.shiftY-analysis.get(ref).shiftY;
            int[] h = FrameAnalysis.heat(lumas.get(ref), lumas.get(i), lumaW, lumaH, dx, dy);
            for(int k=0;k<heat.length;k++)
                heat[k] = Math.max(heat[k], h[k]);
        }
        int[] rgb = new int[lumaW*lumaH];
        int[] grey = lumas.get(ref);
        for(int k=0;k<rgb.length;k++) {
            int g = grey[k]/2, a = heat[k];
            int r = Math.min(255, g+a), other = Math.max(0, g-a/2);
            rgb[k] = 0xFF000000|(r<<16)|(other<<8)|other;
        }
        return Bitmap.createBitmap(rgb, lumaW, lumaH, Bitmap.Config.ARGB_8888);
    }

    /** Text for the picture's description: version, frames, steps, tone and SuperHDR. */
    private String describe(Context c, int frames, float[] evs, MergeRecipe t, boolean raw) {
        String sup = t.superTone == 0 ? c.getString(R.string.ob_off) : MergeOptionsUi.superName(this, t) + " " + t.superAmount + " %";
        String mode = night() ? c.getString(R.string.ob_exif_night) : "HDR";
        return c.getString(R.string.ob_exif_desc, Ui.appName(c), mode, frames, org.openbracket.core.MergeInfo.steps(evs),
                c.getString(MergeOptionsUi.TONE_NAMES[t.tone]), t.toneAmount, sup) + (raw ? c.getString(R.string.ob_exif_raw) : "");
    }

    private void mergeFull() {
        final List<Uri> picks = new ArrayList<>();
        final List<int[]> small = new ArrayList<>();
        final List<Integer> pickIndex = new ArrayList<>();
        for(int i=0;i<chosen.length;i++) {
            if( chosen[i] ) {
                picks.add(uris.get(i));
                small.add(smalls.get(i));
                pickIndex.add(i);
            }
        }
        final Context app = getApplicationContext();
        final MergeRecipe t = options.copy();
        final int smallW = lumaW, smallH = lumaH;
        final Uri meta = picks.get(picks.size()/2);
        next.setEnabled(false);
        busy.setVisibility(View.VISIBLE);
        generation++;
        final String[] info = new String[1];
        final int frameCount = picks.size();
        worker.execute(() -> {
            File out = null;
            try {
                Bitmap merged;
                if( t.ownMerger ) {
                    // in bright light the camera JPEGs are better than our RAW development
                    NightLog.Entry light = NightLog.entry(app, base);
                    boolean useRaw = t.raw && (light == null || !light.bright());
                    // RAW for every frame: all from RAW; RAW+JPEG: the frames with a DNG from RAW, the rest from JPEG
                    List<Uri> found = useRaw ? MediaRepo.siblingsPartial(app, picks, "dng") : null;
                    int rawCount = 0;
                    if( found != null )
                        for(Uri u : found)
                            if( u != null )
                                rawCount++;
                    if( t.raw && useRaw && rawCount == 0 )
                        main.post(() -> Toast.makeText(this, R.string.ob_raw_missing, Toast.LENGTH_LONG).show());
                    Merger.Result res = null;
                    int fromRaw = 0;
                    if( rawCount > 0 && rawCount == picks.size() ) {
                        res = Merger.rawFull(app, found, tracked(t, pickIndex));
                        fromRaw = rawCount;
                    }
                    else if( rawCount > 0 ) {
                        try {
                            res = Merger.mixedFull(app, picks, found, tracked(t, pickIndex));
                            fromRaw = rawCount;
                        }
                        catch(IOException e) { // for example RAW and JPEG of different size: JPEG only
                            res = null;
                        }
                    }
                    if( res == null )
                        res = Merger.ownFull(app, picks, small, smallW, smallH, tracked(t, pickIndex));
                    merged = res.bitmap;
                    info[0] = describe(app, frameCount, res.evs, t, fromRaw > 0)
                            + (fromRaw > 0 && fromRaw < frameCount ? " (" + fromRaw + "/" + frameCount + ")" : "");
                    if( res.unaligned > 0 || res.spots > 0 ) {
                        final String n = notes(res);
                        main.post(() -> Toast.makeText(this, n, Toast.LENGTH_LONG).show());
                    }
                }
                else
                    merged = Merger.withSuper(Merger.mergeFull(app, picks, tone()), t);
                out = Merger.workFile(app);
                Merger.writeWorkFile(merged, out);
                merged.recycle();
            }
            catch(IOException | HDRProcessorException | RuntimeException | OutOfMemoryError e) {
                out = null;
            }
            final File file = out;
            main.post(() -> {
                if( destroyed )
                    return;
                busy.setVisibility(View.GONE);
                next.setEnabled(true);
                if( file == null )
                    Toast.makeText(this, R.string.ob_merge_failed, Toast.LENGTH_LONG).show();
                else
                    EditActivity.openMerged(this, Uri.fromFile(file), meta, base, session, info[0]);
            });
        });
    }

    @Override protected void onDestroy() {
        destroyed = true;
        generation++;
        worker.shutdown();
        super.onDestroy();
    }
}
