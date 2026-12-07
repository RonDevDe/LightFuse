/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentSender;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;
import org.openbracket.core.GeoCoord;
import org.openbracket.core.PhotoItem;
import org.openbracket.core.SeriesName;

import java.io.File;
import java.io.IOException;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single photo: details, tags, favourite, location, sharing. */
public final class PhotoActivity extends Activity {
    private static final String EXTRA_ID = "id";
    private static final int REQ_MAP = 1, REQ_DELETE = 2, REQ_RENAME = 3;
    private static final String EXTRA_FULL = "full";
    private static final String EXTRA_TAB = "tab"; // the open tab stays when swiping to the next photo
    private static final String EXTRA_SCROLL = "scroll"; // and so does the scroll position
    /** Last chosen tab while the app runs, so a photo opened from the gallery or map shows it too. */
    private static int lastTab;
    /** Order of the gallery the photo was opened from, for swiping. */
    static List<Long> sequence = new ArrayList<>();
    private FrameLayout full;
    private ZoomImageView fullImage;
    private String renameTo;
    private LinearLayout bar;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private PhotoItem item;
    private ZoomImageView image;
    private TextView details, place;
    private LinearLayout tagRow;
    private Button favorite;
    private EditText coordField; // open place dialog
    private volatile boolean destroyed;

    static void open(Activity a, PhotoItem p) {
        a.startActivity(new Intent(a, PhotoActivity.class).putExtra(EXTRA_ID, p.id).putExtra(EXTRA_TAB, lastTab).putExtra(EXTRA_SEQ, ids()));
    }

    private static final String EXTRA_SEQ = "seq";

    /** The order for swiping travels with the intent, so it survives when Android ends the app in between. */
    private static long[] ids() {
        long[] r = new long[sequence.size()];
        for(int i=0;i<r.length;i++)
            r[i] = sequence.get(i);
        return r;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        long id = getIntent().getLongExtra(EXTRA_ID, -1);
        long[] seq = getIntent().getLongArrayExtra(EXTRA_SEQ);
        if( seq != null && seq.length > 0 ) {
            sequence = new ArrayList<>();
            for(long one : seq)
                sequence.add(one);
        }
        final PhotoItem found = find(id);
        if( found == null ) {
            finish();
            return;
        }
        item = found;
        LinearLayout root = Ui.column(this);
        bar = Ui.topBar(this, item.name);
        bar.addView(Ui.chip(this, "✎", false, v -> askRename()));
        bar.addView(Ui.chipGap(this));
        favorite = Ui.chip(this, "", item.favorite, new View.OnClickListener() {
            @Override public void onClick(View v) {
                item.favorite = !item.favorite;
                PhotoDb.get(PhotoActivity.this).setFavorite(item.id, item.favorite);
                renderFavorite();
            }
        });
        bar.addView(favorite);
        root.addView(bar);
        scroll = new ScrollView(this);
        LinearLayout body = Ui.column(this);
        image = new ZoomImageView(this);
        image.setBackgroundColor(0xFF000000);
        image.setContentDescription(item.name);
        image.setTap(() -> setFull(full.getVisibility() != View.VISIBLE));
        image.setListener(v -> follow(v));
        body.addView(image, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 340)));
        // tabs below the picture
        LinearLayout tabRow = Ui.row(this);
        tabRow.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), 0);
        int[] tabNames = {R.string.ob_tab_general, R.string.ob_tab_meta, R.string.ob_tab_quality, R.string.ob_tab_compare};
        tabs = new Button[tabNames.length];
        for(int t=0;t<tabNames.length;t++) {
            final int which = t;
            tabs[t] = Ui.chip(this, getString(tabNames[t]), t == 0, v -> showTab(which));
            tabRow.addView(tabs[t]);
            tabRow.addView(Ui.chipGap(this));
        }
        android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        body.addView(tabScroll);
        general = Ui.column(this);
        body.addView(general);
        meta = Ui.text(this, "", 12, Ui.MUTED);
        meta.setTextIsSelectable(true);
        meta.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 16));
        meta.setVisibility(View.GONE);
        body.addView(meta);
        quality = Ui.column(this);
        quality.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 16));
        qualityChart = new QualityView(this);
        quality.addView(qualityChart);
        qualityText = Ui.text(this, getString(R.string.ob_q_working), 13, Ui.MUTED);
        quality.addView(qualityText, Ui.margins(this, Ui.MATCH, Ui.WRAP, 0, 4, 8, 4, 0));
        quality.setVisibility(View.GONE);
        body.addView(quality);
        compare = buildCompare();
        compare.setVisibility(View.GONE);
        body.addView(compare);
        LinearLayout info = Ui.column(this);
        int p = Ui.dp(this, 16);
        info.setPadding(p, Ui.dp(this, 12), p, p);
        details = Ui.text(this, "", 13, Ui.MUTED);
        info.addView(details);
        info.addView(Ui.text(this, getString(R.string.ob_tags), 13, Ui.MUTED), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 0, 14, 0, 0));
        general.addView(info);
        tagRow = Ui.chipRow(this, general);
        LinearLayout loc = Ui.column(this);
        loc.setPadding(p, Ui.dp(this, 6), p, 0);
        place = Ui.text(this, "", 14, Ui.TEXT);
        loc.addView(place);
        LinearLayout locButtons = Ui.row(this);
        locButtons.addView(Ui.button(this, getString(R.string.ob_place_edit), false, new View.OnClickListener() {
            @Override public void onClick(View v) { editPlace(); }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 0, 8, 4, 0));
        locButtons.addView(Ui.button(this, getString(R.string.ob_place_remove), false, new View.OnClickListener() {
            @Override public void onClick(View v) { removeLocation(); }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 4, 8, 0, 0));
        loc.addView(locButtons);
        loc.addView(Ui.button(this, getString(R.string.ob_show_on_map), false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if( item.hasLocation() )
                    MapActivity.show(PhotoActivity.this, item.lat, item.lon);
                else
                    Toast.makeText(PhotoActivity.this, R.string.ob_place_none, Toast.LENGTH_SHORT).show();
            }
        }), Ui.margins(this, Ui.MATCH, Ui.WRAP, 0, 0, 6, 0, 0));
        general.addView(loc);
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        LinearLayout actions = Ui.row(this);
        actions.setPadding(Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 6));
        actions.addView(Ui.smallButton(this, getString(R.string.ob_edit), true, new View.OnClickListener() {
            @Override public void onClick(View v) { EditActivity.open(PhotoActivity.this, item); }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 0, 0, 4, 0));
        actions.addView(Ui.smallButton(this, getString(R.string.ob_originals), false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(new Intent(PhotoActivity.this, GalleryActivity.class).putExtra(GalleryActivity.EXTRA_SERIES, SeriesName.parse(item.name).base));
            }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 2, 0, 2, 0));
        actions.addView(Ui.smallButton(this, getString(R.string.ob_share), false, new View.OnClickListener() {
            @Override public void onClick(View v) { chooseShare(); }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 2, 0, 2, 0));
        actions.addView(Ui.smallButton(this, getString(R.string.ob_delete), false, new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(); }
        }), Ui.margins(this, 0, Ui.WRAP, 1, 4, 0, 0, 0));
        root.addView(actions);
        FrameLayout container = new FrameLayout(this);
        container.addView(root, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        full = new FrameLayout(this);
        full.setBackgroundColor(0xFF000000);
        fullImage = new ZoomImageView(this);
        fullImage.setContentDescription(item.name);
        fullImage.setTap(() -> setFull(false));
        full.addView(fullImage, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Button back = Ui.chip(this, "‹ " + getString(R.string.ob_back), false, v -> setFull(false));
        full.addView(back, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, android.view.Gravity.TOP|android.view.Gravity.START));
        full.setVisibility(View.GONE);
        container.addView(full, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        Ui.setRoot(this, container);
        if( getIntent().getBooleanExtra(EXTRA_FULL, false) )
            setFull(true);
        renderFavorite();
        renderTags();
        renderPlace();
        int startTab = getIntent().getIntExtra(EXTRA_TAB, 0);
        if( startTab > 0 && startTab < tabs.length )
            showTab(startTab);
        final int startScroll = getIntent().getIntExtra(EXTRA_SCROLL, 0);
        if( startScroll > 0 )
            scroll.post(() -> scroll.scrollTo(0, startScroll));
        loadImage();
    }

    /**
     * Swipes are seen before any view gets the touch. Before, the scroll view took over as soon as
     * the finger moved a little up or down, so most swipes never arrived.
     */
    private android.view.GestureDetector pager;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        if( pager == null ) {
            pager = new android.view.GestureDetector(this, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onFling(android.view.MotionEvent a, android.view.MotionEvent b, float vx, float vy) {
                    if( a == null || Math.abs(vx) < Math.abs(vy)*1.2f || Math.abs(b.getX()-a.getX()) < Ui.dp(PhotoActivity.this, 50) )
                        return false;
                    return neighbour(vx < 0 ? 1 : -1);
                }
            });
        }
        boolean zoomed = image.isZoomed() || fullImage.isZoomed() || (imageB != null && imageB.isZoomed());
        if( zoomed || e.getPointerCount() > 1 || tab == 3 ) // zoom, pinch and the comparison strip keep their touches
            return super.dispatchTouchEvent(e);
        if( pager.onTouchEvent(e) ) {
            android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
            cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.dispatchTouchEvent(e);
    }

    private void setFull(boolean on) {
        full.setVisibility(on ? View.VISIBLE : View.GONE);
        if( on ) {
            fullImage.setImageDrawable(image.getDrawable());
            fullImage.setViewport(image.centreX(), image.centreY(), image.zoom());
        }
    }

    /** Next or previous photo of the gallery. */
    private boolean neighbour(int step) {
        int i = sequence.indexOf(item.id);
        if( i < 0 || i+step < 0 || i+step >= sequence.size() ) {
            Toast.makeText(this, i < 0 ? R.string.ob_swipe_none : step > 0 ? R.string.ob_swipe_last : R.string.ob_swipe_first, Toast.LENGTH_SHORT).show();
            return true;
        }
        startActivity(new Intent(this, PhotoActivity.class).putExtra(EXTRA_ID, (long)sequence.get(i+step)).putExtra(EXTRA_FULL, full.getVisibility() == View.VISIBLE).putExtra(EXTRA_TAB, tab).putExtra(EXTRA_SCROLL, scroll.getScrollY()).putExtra(EXTRA_SEQ, ids()));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
        return true;
    }

    private void askRename() {
        int dot = item.name.lastIndexOf('.');
        final String extension = dot > 0 ? item.name.substring(dot) : "";
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(dot > 0 ? item.name.substring(0, dot) : item.name);
        new AlertDialog.Builder(this).setTitle(R.string.ob_rename).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            String n = e.getText().toString().trim().replaceAll("[/\\\\:*?\"<>|]", "-");
            if( !n.isEmpty() )
                rename(n + extension);
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void rename(String name) {
        Uri u = MediaRepo.uri(item.id);
        try {
            MediaRepo.rename(this, u, name);
            item.name = name;
            ((TextView)bar.getChildAt(1)).setText(name);
        }
        catch(SecurityException e) {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                renameTo = name;
                try {
                    startIntentSenderForResult(MediaStore.createWriteRequest(getContentResolver(), Collections.singletonList(u)).getIntentSender(), REQ_RENAME, null, 0, 0, 0);
                    return;
                }
                catch(IntentSender.SendIntentException ignored) { }
            }
            Toast.makeText(this, R.string.ob_rename_failed, Toast.LENGTH_LONG).show();
        }
        catch(RuntimeException e) {
            Toast.makeText(this, R.string.ob_rename_failed, Toast.LENGTH_LONG).show();
        }
    }

    private PhotoItem find(long id) {
        PhotoItem p = MediaRepo.queryOne(this, id);
        if( p != null ) {
            List<PhotoItem> one = new ArrayList<>();
            one.add(p);
            PhotoDb.get(this).merge(one);
        }
        return p;
    }

    private void loadImage() {
        final Context app = getApplicationContext();
        final long id = item.id;
        final String size = android.text.format.Formatter.formatShortFileSize(this, item.size);
        final String date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(item.date));
        final PhotoItem photo = item;
        worker.execute(new Runnable() {
            @Override public void run() {
                Bitmap decoded = null;
                try {
                    decoded = MediaRepo.decode(app, MediaRepo.uri(id), 1600);
                }
                catch(IOException | RuntimeException | OutOfMemoryError ignored) { }
                final Bitmap b = decoded;
                final MediaRepo.Info i = MediaRepo.readInfo(app, MediaRepo.uri(id));
                String dims = null;
                try {
                    int[] wh = MediaRepo.size(app, MediaRepo.uri(id));
                    int turn = MediaRepo.exifRotation(app, MediaRepo.uri(id));
                    int w = turn % 180 == 0 ? wh[0] : wh[1], h = turn % 180 == 0 ? wh[1] : wh[0];
                    if( w > 0 && h > 0 )
                        dims = String.format(java.util.Locale.GERMANY, "%d × %d Pixel · %.1f MP", w, h, w*(double)h/1e6);
                }
                catch(IOException | RuntimeException ignored) { }
                final String pixels = dims;
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed )
                            return;
                        if( b != null ) {
                            shownBitmap = b;
                            image.setImageBitmap(b);
                            if( tab == 2 && !qualityDone )
                                loadQuality(); // quality tab kept from the previous photo
                            if( full.getVisibility() == View.VISIBLE )
                                fullImage.setImageBitmap(b);
                        }
                        StringBuilder s = new StringBuilder(date).append(" · ").append(size);
                        if( pixels != null )
                            s.append('\n').append(pixels);
                        if( i.model != null )
                            s.append('\n').append(i.make == null ? "" : i.make + " ").append(i.model);
                        if( i.exposure != null || i.iso != null )
                            s.append('\n').append(exposure(i));
                        details.setText(s);
                        if( !photo.hasLocation() && !Double.isNaN(i.lat) ) {
                            photo.lat = i.lat;
                            photo.lon = i.lon;
                            photo.manual = i.manual;
                            renderPlace();
                        }
                    }
                });
            }
        });
    }

    // tabs
    private Button[] tabs;
    private int tab;
    private ScrollView scroll;
    private LinearLayout general, quality, compare, strip;
    private TextView meta, qualityText, compareInfo;
    private QualityView qualityChart;
    private ZoomImageView imageB;
    private Bitmap shownBitmap;
    private boolean qualityDone, metaDone, sync = true;
    private final List<PhotoItem> candidates = new ArrayList<>();
    private final ExecutorService thumbs = Executors.newSingleThreadExecutor();

    private void showTab(int which) {
        tab = which;
        lastTab = which;
        for(int t=0;t<tabs.length;t++) {
            tabs[t].setTextColor(t == which ? Ui.ACCENT_TEXT : Ui.TEXT);
            tabs[t].setBackground(Ui.shape(this, t == which ? Ui.ACCENT_DARK : Ui.SURFACE, t == which ? Ui.ACCENT : Ui.LINE, 22));
        }
        general.setVisibility(which == 0 ? View.VISIBLE : View.GONE);
        meta.setVisibility(which == 1 ? View.VISIBLE : View.GONE);
        quality.setVisibility(which == 2 ? View.VISIBLE : View.GONE);
        compare.setVisibility(which == 3 ? View.VISIBLE : View.GONE);
        if( which == 1 && !metaDone )
            loadMeta();
        if( which == 2 && !qualityDone )
            loadQuality();
        if( which == 3 && candidates.isEmpty() )
            loadSeriesCandidates();
    }

    /** All readable EXIF fields, one per line. */
    private void loadMeta() {
        metaDone = true;
        final Context app = getApplicationContext();
        final Uri u = MediaRepo.uri(item.id);
        meta.setText(R.string.ob_q_working);
        worker.execute(() -> {
            final String text = MediaRepo.allExif(app, u);
            main.post(() -> {
                if( !destroyed )
                    meta.setText(text.isEmpty() ? getString(R.string.ob_meta_none) : text);
            });
        });
    }

    private void loadQuality() {
        final Bitmap b = shownBitmap;
        if( b == null )
            return;
        qualityDone = true;
        worker.execute(() -> {
            int w = b.getWidth(), h = b.getHeight();
            int[] px = new int[w*h];
            b.getPixels(px, 0, w, 0, 0, w, h);
            final org.openbracket.core.QualityStats q = org.openbracket.core.QualityStats.of(px, w, h);
            main.post(() -> {
                if( destroyed )
                    return;
                qualityChart.show(q);
                qualityText.setText(getString(R.string.ob_q_text, Math.round(q.mean), q.contrast, q.rmsContrast, q.range,
                        q.shadowClip, q.highlightClip, Math.round(q.centreToEdge*100), q.noise));
            });
        });
    }

    /** Comparison: a second picture below, chosen from the series originals or any folder. */
    private LinearLayout buildCompare() {
        LinearLayout c = Ui.column(this);
        c.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 12));
        imageB = new ZoomImageView(this);
        imageB.setBackgroundColor(0xFF000000);
        imageB.setContentDescription(getString(R.string.ob_compare_b));
        imageB.setListener(v -> follow(v));
        c.addView(imageB, new LinearLayout.LayoutParams(Ui.MATCH, Ui.dp(this, 340)));
        compareInfo = Ui.text(this, getString(R.string.ob_compare_pick), 12, Ui.MUTED);
        compareInfo.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 4));
        c.addView(compareInfo);
        LinearLayout controls = Ui.row(this);
        controls.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        final Button syncChip = Ui.chip(this, "", sync, null);
        syncChip.setOnClickListener(v -> {
            sync = !sync;
            renderSync(syncChip);
            if( sync )
                follow(image);
        });
        renderSync(syncChip);
        controls.addView(syncChip);
        controls.addView(Ui.chipGap(this));
        controls.addView(Ui.chip(this, getString(R.string.ob_compare_series), false, v -> loadSeriesCandidates()));
        controls.addView(Ui.chipGap(this));
        controls.addView(Ui.chip(this, getString(R.string.ob_compare_folder), false, v -> chooseCompareFolder()));
        android.widget.HorizontalScrollView cs = new android.widget.HorizontalScrollView(this);
        cs.setHorizontalScrollBarEnabled(false);
        cs.addView(controls);
        c.addView(cs);
        strip = Ui.row(this);
        strip.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), 0);
        android.widget.HorizontalScrollView ss = new android.widget.HorizontalScrollView(this);
        ss.setHorizontalScrollBarEnabled(false);
        ss.addView(strip);
        c.addView(ss);
        return c;
    }

    private void renderSync(Button b) {
        b.setText(getString(sync ? R.string.ob_compare_sync_on : R.string.ob_compare_sync_off));
        b.setTextColor(sync ? Ui.ACCENT_TEXT : Ui.TEXT);
        b.setBackground(Ui.shape(this, sync ? Ui.ACCENT_DARK : Ui.SURFACE, sync ? Ui.ACCENT : Ui.LINE, 22));
    }

    /** Same position: the other picture shows the same spot at the same zoom. */
    private void follow(ZoomImageView from) {
        if( !sync || imageB == null || tab != 3 )
            return;
        ZoomImageView to = from == image ? imageB : image;
        to.setViewport(from.centreX(), from.centreY(), from.zoom());
    }

    private void loadSeriesCandidates() {
        final Context app = getApplicationContext();
        final String series = SeriesName.parse(item.name).base;
        compareInfo.setText(R.string.ob_q_working);
        worker.execute(() -> {
            List<PhotoItem> found = new ArrayList<>();
            for(PhotoItem p : MediaRepo.query(app, null))
                if( p.id != item.id && series.equals(SeriesName.parse(p.name).base) && !p.mime.contains("dng") )
                    found.add(p);
            PhotoItem.sort(found, PhotoItem.Sort.NAME);
            main.post(() -> showCandidates(found, R.string.ob_compare_none_series));
        });
    }

    private void chooseCompareFolder() {
        final Context app = getApplicationContext();
        worker.execute(() -> {
            final List<String> folders = new ArrayList<>(MediaRepo.folders(app));
            main.post(() -> {
                if( destroyed )
                    return;
                String[] labels = new String[folders.size()];
                for(int i=0;i<labels.length;i++)
                    labels[i] = "📁 " + folders.get(i);
                new AlertDialog.Builder(this).setTitle(R.string.ob_compare_folder).setItems(labels, (d, w) -> {
                    final String rel = folders.get(w);
                    worker.execute(() -> {
                        List<PhotoItem> found = new ArrayList<>();
                        for(PhotoItem p : MediaRepo.queryPath(app, rel))
                            if( p.id != item.id && !p.mime.contains("dng") )
                                found.add(p);
                        PhotoItem.sort(found, PhotoItem.Sort.NEWEST);
                        if( found.size() > 80 )
                            found = new ArrayList<>(found.subList(0, 80));
                        final List<PhotoItem> list = found;
                        main.post(() -> showCandidates(list, R.string.ob_compare_none_folder));
                    });
                }).show();
            });
        });
    }

    private void showCandidates(List<PhotoItem> list, int none) {
        if( destroyed )
            return;
        candidates.clear();
        candidates.addAll(list);
        strip.removeAllViews();
        compareInfo.setText(list.isEmpty() ? getString(none) : getString(R.string.ob_compare_pick));
        final Context app = getApplicationContext();
        int edge = Ui.dp(this, 64);
        for(final PhotoItem p : list) {
            final ImageView t = new ImageView(this);
            t.setScaleType(ImageView.ScaleType.CENTER_CROP);
            t.setBackgroundColor(0xFF23272B);
            t.setContentDescription(p.name);
            t.setOnClickListener(v -> pickB(p));
            strip.addView(t, Ui.margins(this, edge, edge, 0, 0, 0, 6, 0));
            thumbs.execute(() -> {
                final Bitmap b = MediaRepo.thumbnail(app, p, 160);
                main.post(() -> {
                    if( !destroyed && b != null )
                        t.setImageBitmap(b);
                });
            });
        }
    }

    private void pickB(final PhotoItem p) {
        final Context app = getApplicationContext();
        compareInfo.setText(p.name);
        worker.execute(() -> {
            Bitmap b = null;
            try {
                b = MediaRepo.decode(app, MediaRepo.uri(p.id), 1600);
            }
            catch(IOException | RuntimeException | OutOfMemoryError ignored) { }
            final Bitmap shown = b;
            final MediaRepo.Info i = MediaRepo.readInfo(app, MediaRepo.uri(p.id));
            main.post(() -> {
                if( destroyed || shown == null )
                    return;
                imageB.setImageBitmap(shown);
                if( sync )
                    imageB.setViewport(image.centreX(), image.centreY(), image.zoom());
                compareInfo.setText(p.name + (i.exposure != null || i.iso != null ? " · " + exposure(i) : ""));
            });
        });
    }

    private static String exposure(MediaRepo.Info i) {
        StringBuilder s = new StringBuilder();
        if( i.exposure != null ) {
            try {
                double t = Double.parseDouble(i.exposure);
                s.append(t > 0 && t < 1 ? "1/" + Math.round(1.0/t) + " s" : t + " s");
            }
            catch(NumberFormatException e) {
                s.append(i.exposure);
            }
        }
        if( i.iso != null )
            s.append(s.length() > 0 ? " · " : "").append("ISO ").append(i.iso);
        if( i.fNumber != null )
            s.append(s.length() > 0 ? " · " : "").append("f/").append(i.fNumber);
        return s.toString();
    }

    private void renderFavorite() {
        favorite.setText(item.favorite ? "♥" : "♡");
        favorite.setTextColor(item.favorite ? Ui.ACCENT : Ui.TEXT);
        favorite.setContentDescription(getString(R.string.ob_filter_favorites));
    }

    private void renderTags() {
        tagRow.removeAllViews();
        List<String> names = new ArrayList<>(PhotoDb.get(this).allTags());
        for(String t : item.tags) {
            if( !names.contains(t) )
                names.add(t);
        }
        Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
        for(final String t : names) {
            final boolean on = item.tags.contains(t);
            tagRow.addView(Ui.chip(this, t, on, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    PhotoDb db = PhotoDb.get(PhotoActivity.this);
                    if( on ) {
                        db.removeTag(item.id, t);
                        item.tags.remove(t);
                    }
                    else {
                        db.addTag(item.id, t);
                        item.tags.add(t);
                    }
                    renderTags();
                }
            }));
            tagRow.addView(Ui.chipGap(this));
        }
        tagRow.addView(Ui.chip(this, "+ " + getString(R.string.ob_tag_add), false, new View.OnClickListener() {
            @Override public void onClick(View v) { addTag(); }
        }));
    }

    private void addTag() {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle(R.string.ob_tag_add).setView(e)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String t = PhotoItem.normalizeTag(e.getText().toString());
                        if( !t.isEmpty() && !item.tags.contains(t) ) {
                            PhotoDb.get(PhotoActivity.this).addTag(item.id, t);
                            item.tags.add(t);
                            renderTags();
                        }
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void renderPlace() {
        String label;
        if( item.hasLocation() ) {
            label = (item.place != null ? item.place + "\n" : "") + GeoCoord.format(item.lat, item.lon) + "\n" +
                    getString(item.manual ? R.string.ob_place_manual : R.string.ob_place_gps);
        }
        else
            label = (item.place != null ? item.place + "\n" : "") + getString(R.string.ob_place_none);
        place.setText(label);
    }

    private void editPlace() {
        LinearLayout f = Ui.column(this);
        int p = Ui.dp(this, 20);
        f.setPadding(p, Ui.dp(this, 8), p, 0);
        final EditText name = new EditText(this);
        name.setHint(R.string.ob_place_name);
        name.setSingleLine(true);
        name.setText(item.place);
        f.addView(name);
        final EditText coords = new EditText(this);
        coords.setHint(R.string.ob_place_coords);
        coords.setSingleLine(true);
        coords.setInputType(InputType.TYPE_CLASS_TEXT);
        if( item.hasLocation() )
            coords.setText(GeoCoord.format(item.lat, item.lon));
        coordField = coords;
        f.addView(coords);
        f.addView(Ui.button(this, getString(R.string.ob_place_on_map), false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                MapActivity.pick(PhotoActivity.this, REQ_MAP, GeoCoord.parse(coords.getText().toString()));
            }
        }), Ui.margins(this, Ui.MATCH, Ui.WRAP, 0, 0, 8, 0, 0));
        new AlertDialog.Builder(this).setTitle(R.string.ob_place_edit).setView(f)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        savePlace(name.getText().toString(), coords.getText().toString());
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void savePlace(String name, String coords) {
        PhotoDb db = PhotoDb.get(this);
        db.setPlace(item.id, name);
        item.place = name.trim().isEmpty() ? null : name.trim();
        String c = coords.trim();
        if( !c.isEmpty() ) {
            double[] ll = GeoCoord.parse(c);
            if( ll == null ) {
                Toast.makeText(this, R.string.ob_place_invalid, Toast.LENGTH_LONG).show();
            }
            else if( !item.hasLocation() || Math.abs(ll[0]-item.lat) > 1e-5 || Math.abs(ll[1]-item.lon) > 1e-5 ) {
                item.lat = ll[0];
                item.lon = ll[1];
                item.manual = true;
                db.setLocation(item.id, ll[0], ll[1], PhotoDb.SOURCE_MANUAL);
                writeManual(ll[0], ll[1]);
            }
        }
        renderPlace();
    }

    /** With metadata switched off the position stays in the local gallery only. */
    private void writeManual(final double lat, final double lon) {
        if( ObPrefs.metadataOff(this) ) {
            Toast.makeText(this, R.string.ob_place_db_only, Toast.LENGTH_LONG).show();
            return;
        }
        final Context app = getApplicationContext();
        final Uri u = MediaRepo.uri(item.id);
        worker.execute(new Runnable() {
            @Override public void run() {
                final boolean ok = "image/jpeg".equals(item.mime) && MediaRepo.writeManualLocation(app, u, lat, lon);
                main.post(new Runnable() {
                    @Override public void run() {
                        if( !destroyed && !ok )
                            Toast.makeText(PhotoActivity.this, R.string.ob_place_db_only, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void removeLocation() {
        item.lat = Double.NaN;
        item.lon = Double.NaN;
        item.manual = false;
        PhotoDb.get(this).setLocation(item.id, null, null, PhotoDb.SOURCE_NONE);
        renderPlace();
        final Context app = getApplicationContext();
        final Uri u = MediaRepo.uri(item.id);
        worker.execute(new Runnable() {
            @Override public void run() {
                final boolean ok = "image/jpeg".equals(item.mime) && MediaRepo.removeLocation(app, u);
                main.post(new Runnable() {
                    @Override public void run() {
                        if( !destroyed )
                            Toast.makeText(PhotoActivity.this, ok ? R.string.ob_place_removed : R.string.ob_place_remove_failed, Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void chooseShare() {
        if( !"image/jpeg".equals(item.mime) ) {
            shareOriginal();
            return;
        }
        if( ObPrefs.metadataOff(this) ) {
            shareClean();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.ob_share).setItems(
                new String[]{getString(R.string.ob_share_clean), getString(R.string.ob_share_original)},
                new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if( w == 0 )
                            shareClean();
                        else
                            shareOriginal();
                    }
                }).show();
    }

    private void send(Uri u, String mime) {
        Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, getString(R.string.ob_share)));
    }

    private void shareOriginal() {
        send(MediaRepo.uri(item.id), item.mime);
    }

    private void shareClean() {
        final Context app = getApplicationContext();
        final PhotoItem p = item;
        worker.execute(new Runnable() {
            @Override public void run() {
                File f = null;
                try {
                    ShareProvider.clear(app);
                    f = MediaRepo.strippedCopy(app, p);
                }
                catch(IOException | RuntimeException ignored) { }
                final File out = f;
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed )
                            return;
                        if( out == null )
                            Toast.makeText(PhotoActivity.this, R.string.ob_share_failed, Toast.LENGTH_LONG).show();
                        else
                            send(ShareProvider.uriFor(app, out), "image/jpeg");
                    }
                });
            }
        });
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this).setMessage(R.string.ob_delete_confirm)
                .setPositiveButton(R.string.ob_delete, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { delete(); }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void delete() {
        Uri u = MediaRepo.uri(item.id);
        try {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                startIntentSenderForResult(MediaStore.createDeleteRequest(getContentResolver(), Collections.singletonList(u)).getIntentSender(), REQ_DELETE, null, 0, 0, 0);
                return;
            }
            getContentResolver().delete(u, null, null);
            deleted();
        }
        catch(IntentSender.SendIntentException | RuntimeException e) {
            Toast.makeText(this, R.string.ob_delete_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void deleted() {
        PhotoDb.get(this).delete(item.id);
        finish();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if( code == REQ_DELETE && result == RESULT_OK )
            deleted();
        else if( code == REQ_RENAME && result == RESULT_OK && renameTo != null )
            rename(renameTo);
        else if( code == REQ_MAP && result == RESULT_OK && data != null && coordField != null ) {
            coordField.setText(GeoCoord.format(data.getDoubleExtra(MapActivity.EXTRA_LAT, 0), data.getDoubleExtra(MapActivity.EXTRA_LON, 0)));
        }
    }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdown();
        thumbs.shutdownNow();
        super.onDestroy();
    }
}
