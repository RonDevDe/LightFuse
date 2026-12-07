/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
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
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;
import org.openbracket.core.ColorAdjust;
import org.openbracket.core.LookCatalog;
import org.openbracket.core.MergeRecipe;
import org.openbracket.core.PhotoItem;
import org.openbracket.core.SeriesName;
import org.openbracket.core.SuperHdr;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Four sliders plus looks. Every save writes a new variant; the source is never changed. */
public final class EditActivity extends Activity {
    private static final String EXTRA_URI = "uri", EXTRA_NAME = "name", EXTRA_META = "meta", EXTRA_NEW = "new", EXTRA_RECIPE = "recipe", EXTRA_SESSION = "session", EXTRA_INFO = "info";
    private static final int[] CATEGORY_NAMES = {R.string.ob_cat_natural, R.string.ob_cat_colour, R.string.ob_cat_landscape,
            R.string.ob_cat_mono, R.string.ob_cat_night, R.string.ob_cat_creative, R.string.ob_cat_film, R.string.ob_cat_super};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Uri source, metadataSource;
    private String name;
    private boolean newPicture, session, savedOnce, baseSaved;
    private ImageView image;
    private LinearLayout categories, looks;
    private Bitmap preview, small;
    private final SeekBar[] sliders = new SeekBar[4];
    private SeekBar strength;
    private int category;
    private LookCatalog.Look look;
    private Button save, done;
    private boolean saving;
    private String[] savedRecipe;
    private volatile boolean destroyed;
    // SuperHDR looks need the pixels, so the preview is rendered on the worker
    private SuperHdr.Base previewBase, smallBase;
    private final java.util.Map<String, Bitmap> thumbs = new java.util.HashMap<>();
    private Bitmap rendered;
    private int renderedTone;
    private float renderedAmount;
    private volatile int wantedTone;
    private volatile float wantedAmount;
    private volatile boolean renderQueued;
    private boolean styledShown, comparing;

    static void open(Activity a, PhotoItem p) {
        Uri u = MediaRepo.uri(p.id);
        a.startActivity(new Intent(a, EditActivity.class).putExtra(EXTRA_URI, u).putExtra(EXTRA_META, u).putExtra(EXTRA_NAME, p.name));
    }

    /** Fresh picture from the camera or the merge. Nothing is written before it is saved here. */
    static void openCapture(Activity a, Uri picture, String base, boolean merged) {
        a.startActivity(new Intent(a, EditActivity.class).putExtra(EXTRA_URI, picture).putExtra(EXTRA_META, picture)
                .putExtra(EXTRA_NAME, base + (merged ? "_HDR.jpg" : ".jpg")).putExtra(EXTRA_NEW, true).putExtra(EXTRA_SESSION, true));
    }

    /** Merged picture from the review. session is false for a series opened from the gallery. */
    static void openMerged(Activity a, Uri picture, Uri metadata, String base, boolean session, String info) {
        String name = base + "_HDR.jpg";
        if( !session )
            name = SeriesName.variantName(name, System.currentTimeMillis()/1000);
        a.startActivity(new Intent(a, EditActivity.class).putExtra(EXTRA_URI, picture).putExtra(EXTRA_META, metadata)
                .putExtra(EXTRA_NAME, name).putExtra(EXTRA_NEW, true).putExtra(EXTRA_SESSION, session).putExtra(EXTRA_RECIPE, true).putExtra(EXTRA_INFO, info));
    }

    private final SeekBar.OnSeekBarChangeListener change = new SeekBar.OnSeekBarChangeListener() {
        @Override public void onProgressChanged(SeekBar s, int p, boolean u) { apply(); }
        @Override public void onStartTrackingTouch(SeekBar s) { }
        @Override public void onStopTrackingTouch(SeekBar s) { }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        source = getIntent().getParcelableExtra(EXTRA_URI);
        metadataSource = getIntent().getParcelableExtra(EXTRA_META);
        name = getIntent().getStringExtra(EXTRA_NAME);
        newPicture = getIntent().getBooleanExtra(EXTRA_NEW, false);
        session = getIntent().getBooleanExtra(EXTRA_SESSION, false);
        LinearLayout root = Ui.column(this);
        LinearLayout bar = Ui.topBar(this, getString(R.string.ob_edit));
        save = Ui.button(this, getString(R.string.ob_save_variant), false, new View.OnClickListener() {
            @Override public void onClick(View v) { saveVariant(false); }
        });
        bar.addView(save);
        if( newPicture ) {
            done = Ui.button(this, getString(R.string.ob_done), true, new View.OnClickListener() {
                @Override public void onClick(View v) { saveVariant(true); }
            });
            LinearLayout.LayoutParams p = Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0);
            bar.addView(done, p);
        }
        root.addView(bar);
        image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setBackgroundColor(0xFF000000);
        image.setContentDescription(getString(R.string.ob_edit_preview));
        image.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                // hold to compare with the unedited photo
                if( e.getAction() == MotionEvent.ACTION_DOWN ) {
                    comparing = true;
                    image.setColorFilter(null);
                    if( styledShown && preview != null ) {
                        image.setImageBitmap(preview);
                        styledShown = false;
                    }
                }
                else if( e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL ) {
                    comparing = false;
                    v.performClick();
                    apply();
                }
                return true;
            }
        });
        root.addView(image, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        ScrollView scroll = new ScrollView(this);
        LinearLayout controls = Ui.column(this);
        categories = Ui.chipRow(this, controls);
        looks = Ui.chipRow(this, controls);
        int[] labels = {R.string.ob_warmth, R.string.ob_contrast, R.string.ob_saturation, R.string.ob_brightness};
        for(int i=0;i<4;i++)
            sliders[i] = addSlider(controls, labels[i], 100, 200);
        strength = addSlider(controls, R.string.ob_strength, MergeRecipe.DEFAULT_AMOUNT, 100);
        scroll.addView(controls);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 300)));
        Ui.setRoot(this, root);
        if( getIntent().getBooleanExtra(EXTRA_RECIPE, false) ) {
            MergeRecipe r = ObPrefs.options(this);
            LookCatalog.Look l = LookCatalog.byId(r.look);
            if( l != null ) {
                look = l;
                category = l.category;
                strength.setProgress(r.lookAmount);
            }
            for(int i=0;i<4;i++)
                sliders[i].setProgress(r.sliders[i]);
        }
        buildCategories();
        load();
    }

    private SeekBar addSlider(LinearLayout parent, int label, int value, int max) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 8), 0);
        TextView t = Ui.text(this, getString(label), 13, Ui.TEXT);
        r.addView(t, new LinearLayout.LayoutParams(Ui.dp(this, 92), Ui.WRAP));
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(value);
        s.setContentDescription(getString(label));
        s.setOnSeekBarChangeListener(change);
        r.addView(s, new LinearLayout.LayoutParams(0, Ui.dp(this, 44), 1f));
        parent.addView(r);
        return s;
    }

    private static final int FAV = -1;

    private void buildCategories() {
        categories.removeAllViews();
        categories.addView(Ui.chip(this, "★ " + getString(R.string.ob_cat_fav), category == FAV, v -> {
            category = FAV;
            buildCategories();
        }));
        categories.addView(Ui.chipGap(this));
        for(int i=0;i<CATEGORY_NAMES.length;i++) {
            final int c = i;
            categories.addView(Ui.chip(this, getString(CATEGORY_NAMES[i]), i == category, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    category = c;
                    buildCategories();
                }
            }));
            categories.addView(Ui.chipGap(this));
        }
        buildLooks();
    }

    /** The merge settings plus what is set here now. */
    private void saveRecipe() {
        android.widget.EditText t = new android.widget.EditText(this);
        t.setSingleLine(true);
        t.setHint(R.string.ob_recipe_name);
        if( look != null )
            t.setText(lookName(look));
        new android.app.AlertDialog.Builder(this).setTitle(R.string.ob_recipe_save).setView(t).setPositiveButton(android.R.string.ok, (d, w) -> {
            String n = t.getText().toString().trim();
            if( n.isEmpty() )
                return;
            MergeRecipe r = ObPrefs.options(this);
            r.look = look == null ? "" : look.id;
            r.lookAmount = strength.getProgress();
            for(int i=0;i<4;i++)
                r.sliders[i] = sliders[i].getProgress();
            ObPrefs.saveRecipe(this, n, r);
            Toast.makeText(this, R.string.ob_recipe_saved, Toast.LENGTH_SHORT).show();
            category = FAV;
            buildCategories();
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private String lookName(LookCatalog.Look l) {
        int r = getResources().getIdentifier("ob_look_" + l.id, "string", getPackageName());
        return r != 0 ? getString(r) : l.id;
    }

    /** Own favourites: filter, its strength and the four sliders, plus the merge settings of the moment. */
    private void buildFavourites() {
        looks.removeAllViews();
        TextView add = Ui.text(this, "＋\n" + getString(R.string.ob_recipe_save), 13, Ui.TEXT);
        add.setGravity(android.view.Gravity.CENTER);
        add.setBackgroundColor(0xFF23272B);
        add.setOnClickListener(v -> saveRecipe());
        looks.addView(add, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 104)));
        looks.addView(Ui.chipGap(this));
        for(java.util.Map.Entry<String, String> e : ObPrefs.recipes(this).entrySet()) {
            final String favName = e.getKey();
            final MergeRecipe r = MergeRecipe.parse(e.getValue());
            LookCatalog.Look l = LookCatalog.byId(r.look);
            LinearLayout cell = Ui.column(this);
            cell.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
            ImageView i = new ImageView(this);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if( small != null )
                i.setImageBitmap(l != null && l.tone != 0 ? superThumb(l) : small);
            if( l != null && l.tone == 0 )
                i.setColorFilter(new ColorMatrixColorFilter(LookCatalog.matrix(l)));
            cell.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));
            TextView t = Ui.text(this, favName, 12, Ui.TEXT);
            t.setMaxWidth(Ui.dp(this, 84));
            t.setSingleLine(true);
            cell.addView(t);
            cell.setContentDescription(favName);
            cell.setOnClickListener(v -> {
                look = l;
                strength.setProgress(r.lookAmount);
                for(int k=0;k<4;k++)
                    sliders[k].setProgress(r.sliders[k]);
                apply();
            });
            cell.setOnLongClickListener(v -> {
                new android.app.AlertDialog.Builder(this).setMessage(getString(R.string.ob_fav_delete, favName)).setPositiveButton(R.string.ob_delete, (d, w) -> {
                    ObPrefs.deleteRecipe(this, favName);
                    buildFavourites();
                }).setNegativeButton(android.R.string.cancel, null).show();
                return true;
            });
            looks.addView(cell);
            looks.addView(Ui.chipGap(this));
        }
    }

    private void buildLooks() {
        if( category == FAV ) {
            buildFavourites();
            return;
        }
        looks.removeAllViews();
        looks.addView(lookCell(null));
        looks.addView(Ui.chipGap(this));
        for(LookCatalog.Look l : LookCatalog.inCategory(category)) {
            looks.addView(lookCell(l));
            looks.addView(Ui.chipGap(this));
        }
    }

    private View lookCell(final LookCatalog.Look l) {
        LinearLayout cell = Ui.column(this);
        cell.setPadding(Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2), Ui.dp(this, 2));
        boolean on = l == look;
        cell.setBackgroundColor(on ? Ui.ACCENT : 0);
        ImageView i = new ImageView(this);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if( small != null )
            i.setImageBitmap(l != null && l.tone != 0 ? superThumb(l) : small);
        if( l != null && l.tone == 0 )
            i.setColorFilter(new ColorMatrixColorFilter(LookCatalog.matrix(l)));
        cell.addView(i, new LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)));
        TextView t = Ui.text(this, l == null ? getString(R.string.ob_look_none) : lookName(l), 12, on ? 0xFF17120A : Ui.TEXT);
        t.setMaxWidth(Ui.dp(this, 84));
        t.setSingleLine(true);
        cell.addView(t);
        cell.setContentDescription(t.getText());
        cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                look = l;
                buildLooks();
                apply();
            }
        });
        return cell;
    }

    private Bitmap superThumb(LookCatalog.Look l) {
        Bitmap b = thumbs.get(l.id);
        if( b == null ) {
            if( smallBase == null )
                smallBase = superBase(small);
            b = styled(small, smallBase, l.tone, 1f, null);
            thumbs.put(l.id, b);
        }
        return b;
    }

    static SuperHdr.Base superBase(Bitmap b) {
        int[] g = SuperHdr.gridSize(b.getWidth(), b.getHeight());
        Bitmap s = Bitmap.createScaledBitmap(b, g[0], g[1], true);
        int[] px = new int[g[0]*g[1]];
        s.getPixels(px, 0, g[0], 0, 0, g[0], g[1]);
        if( s != b )
            s.recycle();
        return SuperHdr.prepare(px, g[0], g[1]);
    }

    /** Row by row, so a large picture needs no extra pixel array. after is an optional colour matrix. */
    static Bitmap styled(Bitmap in, SuperHdr.Base base, int tone, float amount, float[] after) {
        int w = in.getWidth(), h = in.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        SuperHdr.Mapper m = new SuperHdr.Mapper(base, tone, amount, w, h);
        int[] row = new int[w];
        for(int y=0;y<h;y++) {
            in.getPixels(row, 0, w, 0, y, w, 1);
            m.row(row, y);
            if( after != null )
                ColorAdjust.applyRow(after, row, w);
            out.setPixels(row, 0, w, 0, y, w, 1);
        }
        return out;
    }

    private void queueRender() {
        if( preview == null || renderQueued )
            return;
        renderQueued = true;
        final Bitmap source = preview;
        worker.execute(new Runnable() {
            @Override public void run() {
                renderQueued = false; // a later change queues the next round
                final int tone = wantedTone;
                final float amount = wantedAmount;
                Bitmap b = null;
                try {
                    if( previewBase == null )
                        previewBase = superBase(source);
                    b = styled(source, previewBase, tone, amount, null);
                }
                catch(RuntimeException | OutOfMemoryError ignored) { }
                final Bitmap result = b;
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed || result == null || look == null || look.tone != tone )
                            return;
                        rendered = result;
                        renderedTone = tone;
                        renderedAmount = amount;
                        if( !comparing ) {
                            image.setImageBitmap(result);
                            styledShown = true;
                        }
                    }
                });
            }
        });
    }

    private void load() {
        final Context app = getApplicationContext();
        worker.execute(new Runnable() {
            @Override public void run() {
                Bitmap b = null;
                try {
                    b = MediaRepo.decode(app, source, 1600);
                }
                catch(IOException | RuntimeException | OutOfMemoryError ignored) { }
                final Bitmap decoded = b;
                final Bitmap thumb = b == null ? null : Bitmap.createScaledBitmap(b, 168, Math.max(1, 168*b.getHeight()/b.getWidth()), true);
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed )
                            return;
                        if( decoded == null ) {
                            Toast.makeText(EditActivity.this, R.string.ob_edit_failed, Toast.LENGTH_LONG).show();
                            finish();
                            return;
                        }
                        preview = decoded;
                        small = thumb;
                        image.setImageBitmap(preview);
                        buildLooks();
                        apply();
                    }
                });
            }
        });
    }

    private float[] matrix() {
        float[] m = ColorAdjust.identity();
        if( look != null )
            m = ColorAdjust.lerp(m, LookCatalog.matrix(look), strength.getProgress()/100f);
        return ColorAdjust.concat(m, ColorAdjust.sliders((sliders[0].getProgress()-100)/100f, (sliders[1].getProgress()-100)/100f,
                (sliders[2].getProgress()-100)/100f, (sliders[3].getProgress()-100)/100f));
    }

    private void apply() {
        if( image == null )
            return;
        image.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(matrix())));
        if( look == null || look.tone == 0 ) {
            wantedTone = 0;
            if( styledShown || comparing ) {
                image.setImageBitmap(preview);
                styledShown = false;
            }
            return;
        }
        float amount = strength.getProgress()/100f;
        if( rendered != null && renderedTone == look.tone && renderedAmount == amount ) {
            image.setImageBitmap(rendered);
            styledShown = true;
            return;
        }
        wantedTone = look.tone;
        wantedAmount = amount;
        queueRender();
    }

    private static Bitmap fullSize(Context c, Uri u) throws IOException {
        try {
            return MediaRepo.decode(c, u, 0);
        }
        catch(OutOfMemoryError e) {
            System.gc();
            return MediaRepo.decode(c, u, 3000);
        }
    }

    private boolean neutral() {
        if( look != null && strength.getProgress() > 0 )
            return false;
        for(SeekBar b : sliders) {
            if( b.getProgress() != 100 )
                return false;
        }
        return true;
    }

    /** Back to the screen the work was started from. */
    private void leave() {
        if( session ) {
            final Context app = getApplicationContext();
            worker.execute(new Runnable() {
                @Override public void run() { Session.finish(app); }
            });
            startActivity(new Intent(this, CameraActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        else
            startActivity(new Intent(this, GalleryActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    /**
     * A fresh picture is stored as plain HDR base, the look as a separate picture with filter, so
     * both can be told apart in the gallery. Nothing is written twice.
     */
    private void saveVariant(final boolean finishAfter) {
        if( saving )
            return;
        final boolean isNeutral = neutral();
        final boolean writeBase = newPicture && !baseSaved && (isNeutral || ObPrefs.saveBase(this));
        final boolean writeFiltered = !isNeutral && !(savedOnce && unchangedSinceSave());
        if( !writeBase && !writeFiltered ) {
            if( finishAfter )
                leave();
            else
                Toast.makeText(this, R.string.ob_nothing_new, Toast.LENGTH_SHORT).show();
            return;
        }
        saving = true;
        save.setEnabled(false);
        if( done != null )
            done.setEnabled(false);
        final float[] m = matrix();
        final int tone = look == null ? 0 : look.tone;
        final float amount = strength.getProgress()/100f;
        final String[] state = recipe();
        final Context app = getApplicationContext();
        final boolean keep = !ObPrefs.metadataOff(this);
        final String baseName = name;
        final String filteredName = SeriesName.variantName(name, System.currentTimeMillis()/1000);
        final String info = getIntent().getStringExtra(EXTRA_INFO);
        final String filteredInfo = (info == null ? Ui.appName(this) : info) + (look == null ? "" : getString(R.string.ob_exif_filter, lookName(look), strength.getProgress()));
        final Uri beside = newPicture ? null : source;
        worker.execute(new Runnable() {
            @Override public void run() {
                boolean ok = false;
                Bitmap in = null, out = null;
                try {
                    in = fullSize(app, source);
                    if( in != null ) {
                        if( writeBase )
                            MediaRepo.saveFinished(app, in, baseName, beside, metadataSource, keep, info);
                        if( writeFiltered ) {
                            if( tone != 0 )
                                out = styled(in, superBase(in), tone, amount, m);
                            else {
                                out = Bitmap.createBitmap(in.getWidth(), in.getHeight(), Bitmap.Config.ARGB_8888);
                                Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
                                p.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(m)));
                                new Canvas(out).drawBitmap(in, 0, 0, p);
                            }
                            MediaRepo.saveFinished(app, out, filteredName, beside, metadataSource, keep, filteredInfo);
                        }
                        if( session )
                            Session.markSaved(app);
                        ok = true;
                    }
                }
                catch(IOException | RuntimeException | OutOfMemoryError ignored) { }
                finally {
                    if( in != null )
                        in.recycle();
                    if( out != null )
                        out.recycle();
                }
                final boolean saved = ok;
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed )
                            return;
                        saving = false;
                        save.setEnabled(true);
                        if( done != null )
                            done.setEnabled(true);
                        if( saved ) {
                            savedOnce = true;
                            baseSaved = baseSaved || writeBase;
                            savedRecipe = state;
                        }
                        Toast.makeText(EditActivity.this, saved ? R.string.ob_variant_saved : R.string.ob_variant_failed, Toast.LENGTH_LONG).show();
                        if( saved && finishAfter )
                            leave();
                    }
                });
            }
        });
    }

    private String[] recipe() {
        return new String[]{look == null ? "" : look.id, String.valueOf(strength.getProgress()), String.valueOf(sliders[0].getProgress()),
                String.valueOf(sliders[1].getProgress()), String.valueOf(sliders[2].getProgress()), String.valueOf(sliders[3].getProgress())};
    }

    private boolean unchangedSinceSave() {
        return java.util.Arrays.equals(savedRecipe, recipe());
    }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdown();
        super.onDestroy();
    }
}
