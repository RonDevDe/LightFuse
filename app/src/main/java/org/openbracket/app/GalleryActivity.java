/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import net.sourceforge.opencamera.R;
import org.openbracket.core.PhotoItem;
import org.openbracket.core.SeriesName;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Own gallery: albums by tag, favourites, filters and sorting. */
public final class GalleryActivity extends Activity {
    static final String EXTRA_SERIES = "series";
    private static final int FILTER_ALL = 0, FILTER_FAVORITES = 1, FILTER_LOCATED = 2, FILTER_UNLOCATED = 3, FILTER_MANUAL = 4, FILTER_ORIGINALS = 5, FILTER_FILTERED = 6, FILTER_HDR_BASE = 7, FILTER_PHOTOS = 8;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService thumbs = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<Long,Bitmap> cache = new LruCache<Long,Bitmap>((int)(Runtime.getRuntime().maxMemory()/8)) {
        @Override protected int sizeOf(Long k, Bitmap b) { return b.getByteCount(); }
    };
    private final List<PhotoItem> all = new ArrayList<>();
    private final List<PhotoItem> shown = new ArrayList<>();
    private final Adapter adapter = new Adapter();
    private static final int REQ_DELETE = 3, REQ_RENAME = 4;
    private LinearLayout chips, selectionBar;
    private Button selectionLabel, deleteButton, renameButton, scopeChip;
    private android.net.Uri renaming;
    private String renameTo;
    private List<Long> deleting = new ArrayList<>();
    private final java.util.Set<Long> selected = new java.util.HashSet<>();
    private TextView empty;
    private GridView grid;
    private int filter = FILTER_ALL;
    private String tagFilter;
    private PhotoItem.Sort sort = PhotoItem.Sort.NEWEST;
    private boolean allFolders;
    private boolean showOriginals;
    private String series;
    private volatile boolean destroyed;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        series = getIntent().getStringExtra(EXTRA_SERIES);
        LinearLayout root = Ui.column(this);
        LinearLayout bar = Ui.topBar(this, getString(series != null ? R.string.ob_series : R.string.ob_gallery));
        if( series == null ) {
            scopeChip = Ui.chip(this, scopeName(), false, v -> chooseFolder());
            bar.addView(scopeChip);
            bar.addView(Ui.chipGap(this));
            bar.addView(Ui.chip(this, getString(R.string.ob_sort), false, new View.OnClickListener() {
                @Override public void onClick(View v) { chooseSort(); }
            }));
            bar.addView(Ui.chipGap(this));
            bar.addView(Ui.chip(this, getString(R.string.ob_map), false, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    MapActivity.open(GalleryActivity.this);
                }
            }));
            bar.addView(Ui.chipGap(this));
            bar.addView(Ui.chip(this, getString(R.string.ob_more), false, new View.OnClickListener() {
                @Override public void onClick(View v) { chooseScope(); }
            }));
        }
        else {
            if( org.openbracket.core.FileNamer.isNight(series) ) {
                bar.addView(Ui.button(this, getString(R.string.ob_night_delete_frames), false, v -> deleteNightFrames()));
                bar.addView(Ui.chipGap(this));
            }
            bar.addView(Ui.button(this, getString(R.string.ob_make_hdr), true, new View.OnClickListener() {
                @Override public void onClick(View v) { reviewSeries(); }
            }));
        }
        root.addView(bar);
        chips = Ui.chipRow(this, root);
        selectionBar = Ui.row(this);
        selectionBar.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), Ui.dp(this, 8));
        selectionBar.setVisibility(View.GONE);
        selectionLabel = Ui.button(this, "", true, new View.OnClickListener() {
            @Override public void onClick(View v) { reviewSelection(); }
        });
        selectionBar.addView(selectionLabel, new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
        deleteButton = Ui.button(this, "", false, v -> deleteSelected());
        selectionBar.addView(deleteButton, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        renameButton = Ui.button(this, getString(R.string.ob_rename), false, v -> renameSelected());
        selectionBar.addView(renameButton, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        selectionBar.addView(Ui.button(this, "✕", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                selected.clear();
                updateSelection();
            }
        }), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        root.addView(selectionBar);
        empty = Ui.text(this, getString(R.string.ob_empty), 15, Ui.MUTED);
        empty.setPadding(Ui.dp(this, 20), Ui.dp(this, 24), Ui.dp(this, 20), 0);
        empty.setVisibility(View.GONE);
        root.addView(empty);
        grid = new GridView(this);
        grid.setNumColumns(3);
        grid.setVerticalSpacing(Ui.dp(this, 3));
        grid.setHorizontalSpacing(Ui.dp(this, 3));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                PhotoItem item = shown.get(pos);
                if( !selected.isEmpty() )
                    toggleSelected(item);
                else if( filter == FILTER_ORIGINALS && series == null )
                    openSeries(item);
                else {
                    List<Long> ids = new ArrayList<>();
                    for(PhotoItem one : shown)
                        ids.add(one.id);
                    PhotoActivity.sequence = ids;
                    PhotoActivity.open(GalleryActivity.this, item);
                }
            }
        });
        grid.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> p, View v, int pos, long id) {
                if( filter == FILTER_ORIGINALS && series == null )
                    return false;
                toggleSelected(shown.get(pos));
                return true;
            }
        });
        root.addView(grid, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        Ui.setRoot(this, root);
        requestAccess();
    }

    private void openSeries(PhotoItem item) {
        startActivity(new Intent(this, GalleryActivity.class).putExtra(EXTRA_SERIES, SeriesName.parse(item.name).base));
    }

    private void toggleSelected(PhotoItem item) {
        if( !selected.remove(item.id) )
            selected.add(item.id);
        updateSelection();
    }

    private void updateSelection() {
        selectionBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        selectionLabel.setText(getString(R.string.ob_make_hdr_from, selected.size()));
        deleteButton.setText(getString(R.string.ob_delete_selected, selected.size()));
        renameButton.setEnabled(selected.size() == 1);
        adapter.notifyDataSetChanged();
    }

    private void review(List<PhotoItem> items) {
        ArrayList<android.net.Uri> frames = new ArrayList<>();
        PhotoItem.sort(items, PhotoItem.Sort.NAME);
        for(PhotoItem p : items) {
            if( "image/jpeg".equals(p.mime) )
                frames.add(MediaRepo.uri(p.id));
        }
        if( frames.isEmpty() )
            return;
        ReviewActivity.openFromGallery(this, frames, SeriesName.parse(items.get(0).name).base);
    }

    /** All frames of the open series, without results and variants. */
    private void reviewSeries() {
        List<PhotoItem> frames = new ArrayList<>();
        for(PhotoItem p : shown) {
            if( SeriesName.parse(p.name).kind == SeriesName.Kind.ORIGINAL || SeriesName.parse(p.name).kind == SeriesName.Kind.SINGLE )
                frames.add(p);
        }
        review(frames);
    }

    private String scopeName() {
        int[] names = {0, R.string.ob_scope_dcim, R.string.ob_scope_pictures, R.string.ob_scope_all};
        int s = ObPrefs.galleryScope(this);
        return "▾ " + (s == 0 ? ObPrefs.folder(this) : getString(names[s]));
    }

    /** Own folder, all of DCIM, all of Pictures or everything. */
    private void chooseFolder() {
        String[] labels = {ObPrefs.folder(this), getString(R.string.ob_scope_dcim), getString(R.string.ob_scope_pictures), getString(R.string.ob_scope_all)};
        new AlertDialog.Builder(this).setTitle(R.string.ob_scope).setItems(labels, (d, w) -> {
            ObPrefs.setInt(this, "ob_gallery_scope", w);
            allFolders = false;
            scopeChip.setText(scopeName());
            reload();
        }).show();
    }

    private void deleteItems(List<PhotoItem> items) {
        if( items.isEmpty() )
            return;
        List<android.net.Uri> uris = new ArrayList<>();
        deleting = new ArrayList<>();
        for(PhotoItem p : items) {
            uris.add(MediaRepo.uri(p.id));
            deleting.add(p.id);
        }
        try {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                startIntentSenderForResult(android.provider.MediaStore.createDeleteRequest(getContentResolver(), uris).getIntentSender(), REQ_DELETE, null, 0, 0, 0);
                return;
            }
            for(android.net.Uri u : uris)
                getContentResolver().delete(u, null, null);
            deleted();
        }
        catch(android.content.IntentSender.SendIntentException | RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.ob_delete_failed, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void deleted() {
        for(long id : deleting)
            PhotoDb.get(this).delete(id);
        deleting.clear();
        selected.clear();
        updateSelection();
        reload();
    }

    private List<PhotoItem> selectedItems() {
        List<PhotoItem> r = new ArrayList<>();
        for(PhotoItem p : shown) {
            if( selected.contains(p.id) )
                r.add(p);
        }
        return r;
    }

    private void deleteSelected() {
        final List<PhotoItem> items = selectedItems();
        new AlertDialog.Builder(this).setMessage(R.string.ob_delete_confirm).setPositiveButton(R.string.ob_delete, (d, w) -> deleteItems(items))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    /** Single frames of a night series. The finished picture stays. */
    private void deleteNightFrames() {
        final List<PhotoItem> frames = new ArrayList<>();
        for(PhotoItem p : all) {
            if( series.equals(SeriesName.parse(p.name).base) && SeriesName.parse(p.name).kind == SeriesName.Kind.ORIGINAL )
                frames.add(p);
        }
        new AlertDialog.Builder(this).setMessage(getString(R.string.ob_night_delete_confirm, frames.size()))
                .setPositiveButton(R.string.ob_delete, (d, w) -> deleteItems(frames)).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void renameSelected() {
        List<PhotoItem> items = selectedItems();
        if( items.size() != 1 )
            return;
        final PhotoItem p = items.get(0);
        int dot = p.name.lastIndexOf('.');
        final String extension = dot > 0 ? p.name.substring(dot) : "";
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setText(dot > 0 ? p.name.substring(0, dot) : p.name);
        new AlertDialog.Builder(this).setTitle(R.string.ob_rename).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            String n = e.getText().toString().trim().replaceAll("[/\\\\:*?\"<>|]", "-");
            if( !n.isEmpty() )
                rename(MediaRepo.uri(p.id), n + extension);
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void rename(android.net.Uri u, String name) {
        try {
            MediaRepo.rename(this, u, name);
            selected.clear();
            updateSelection();
            reload();
        }
        catch(SecurityException e) {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                renaming = u;
                renameTo = name;
                try {
                    startIntentSenderForResult(android.provider.MediaStore.createWriteRequest(getContentResolver(), java.util.Collections.singletonList(u)).getIntentSender(), REQ_RENAME, null, 0, 0, 0);
                    return;
                }
                catch(android.content.IntentSender.SendIntentException ignored) { }
            }
            android.widget.Toast.makeText(this, R.string.ob_rename_failed, android.widget.Toast.LENGTH_LONG).show();
        }
        catch(RuntimeException e) {
            android.widget.Toast.makeText(this, R.string.ob_rename_failed, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if( code == REQ_DELETE && result == RESULT_OK )
            deleted();
        else if( code == REQ_RENAME && result == RESULT_OK && renaming != null )
            rename(renaming, renameTo);
    }

    private void reviewSelection() {
        List<PhotoItem> frames = new ArrayList<>();
        for(PhotoItem p : shown) {
            if( selected.contains(p.id) )
                frames.add(p);
        }
        selected.clear();
        updateSelection();
        review(frames);
    }

    private void requestAccess() {
        List<String> need = new ArrayList<>();
        String read = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
        if( checkSelfPermission(read) != PackageManager.PERMISSION_GRANTED )
            need.add(read);
        if( checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED )
            need.add(Manifest.permission.ACCESS_MEDIA_LOCATION);
        if( !need.isEmpty() )
            requestPermissions(need.toArray(new String[0]), 1);
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        reload();
    }

    @Override protected void onResume() {
        super.onResume();
        reload();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
        thumbs.shutdownNow();
        super.onDestroy();
    }

    private void reload() {
        final Context app = getApplicationContext();
        final boolean originals = filter == FILTER_ORIGINALS && series == null;
        final int scope = allFolders ? 3 : ObPrefs.galleryScope(this);
        final String bucket = originals ? ObPrefs.ORIGINALS_FOLDER : scope != 0 || series != null ? null : ObPrefs.folder(this);
        final String path = originals || series != null ? null : scope == 1 ? "DCIM/" : scope == 2 ? "Pictures/" : null;
        worker.execute(new Runnable() {
            @Override public void run() {
                final List<PhotoItem> loaded = path != null ? MediaRepo.queryPath(app, path) : MediaRepo.query(app, bucket);
                final List<PhotoItem> unscanned = PhotoDb.get(app).merge(loaded);
                main.post(new Runnable() {
                    @Override public void run() {
                        if( destroyed )
                            return;
                        all.clear();
                        all.addAll(loaded);
                        rebuild();
                    }
                });
                if( MediaRepo.scanLocations(app, unscanned, () -> destroyed) ) {
                    main.post(new Runnable() {
                        @Override public void run() {
                            if( !destroyed )
                                reload();
                        }
                    });
                }
            }
        });
    }

    private boolean matches(PhotoItem p) {
        if( series != null )
            return series.equals(SeriesName.parse(p.name).base);
        if( tagFilter != null && !p.tags.contains(tagFilter) )
            return false;
        switch( filter ) {
            case FILTER_FAVORITES: return p.favorite;
            case FILTER_LOCATED: return p.hasLocation();
            case FILTER_UNLOCATED: return !p.hasLocation();
            case FILTER_MANUAL: return p.hasLocation() && p.manual;
            case FILTER_ORIGINALS: return true;
            case FILTER_FILTERED: return p.kind() == SeriesName.Kind.VARIANT;
            case FILTER_HDR_BASE: return p.kind() == SeriesName.Kind.RESULT;
            case FILTER_PHOTOS: return p.kind() == SeriesName.Kind.SINGLE;
            default: return true;
        }
    }

    private void rebuild() {
        shown.clear();
        List<PhotoItem> base = series != null || showOriginals ? all : filter == FILTER_ORIGINALS ? PhotoItem.onePerSeries(all) : PhotoItem.hideSeriesOriginals(all);
        for(PhotoItem p : base) {
            if( matches(p) )
                shown.add(p);
        }
        PhotoItem.sort(shown, series != null ? PhotoItem.Sort.NAME : sort);
        adapter.notifyDataSetChanged();
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        buildChips();
    }

    private void addFilterChip(int label, final int value) {
        chips.addView(Ui.chip(this, getString(label), filter == value && tagFilter == null, new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean reload = (filter == FILTER_ORIGINALS) != (value == FILTER_ORIGINALS);
                filter = value;
                tagFilter = null;
                selected.clear();
                updateSelection();
                if( reload )
                    reload();
                else
                    rebuild();
            }
        }));
        chips.addView(Ui.chipGap(this));
    }

    private void buildChips() {
        chips.removeAllViews();
        if( series != null ) {
            ((View)chips.getParent()).setVisibility(View.GONE);
            return;
        }
        addFilterChip(R.string.ob_filter_all, FILTER_ALL);
        addFilterChip(R.string.ob_filter_filtered, FILTER_FILTERED);
        addFilterChip(R.string.ob_filter_hdr_base, FILTER_HDR_BASE);
        addFilterChip(R.string.ob_filter_originals, FILTER_ORIGINALS);
        addFilterChip(R.string.ob_filter_photos, FILTER_PHOTOS);
        addFilterChip(R.string.ob_filter_favorites, FILTER_FAVORITES);
        addFilterChip(R.string.ob_filter_located, FILTER_LOCATED);
        addFilterChip(R.string.ob_filter_unlocated, FILTER_UNLOCATED);
        addFilterChip(R.string.ob_filter_manual, FILTER_MANUAL);
        for(final String t : PhotoDb.get(this).allTags()) {
            chips.addView(Ui.chip(this, t, t.equals(tagFilter), new View.OnClickListener() {
                @Override public void onClick(View v) {
                    tagFilter = t.equals(tagFilter) ? null : t;
                    filter = FILTER_ALL;
                    rebuild();
                }
            }));
            chips.addView(Ui.chipGap(this));
        }
    }

    private void chooseSort() {
        final PhotoItem.Sort[] v = {PhotoItem.Sort.NEWEST, PhotoItem.Sort.OLDEST, PhotoItem.Sort.NAME, PhotoItem.Sort.PLACE};
        String[] labels = {getString(R.string.ob_sort_newest), getString(R.string.ob_sort_oldest), getString(R.string.ob_sort_name), getString(R.string.ob_sort_place)};
        new AlertDialog.Builder(this).setTitle(R.string.ob_sort).setItems(labels, new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int which) {
                sort = v[which];
                rebuild();
            }
        }).show();
    }

    private void chooseScope() {
        String[] labels = {getString(R.string.ob_scope_all_folders), getString(R.string.ob_scope_originals)};
        boolean[] checked = {allFolders, showOriginals};
        new AlertDialog.Builder(this).setTitle(R.string.ob_more).setMultiChoiceItems(labels, checked, new android.content.DialogInterface.OnMultiChoiceClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int which, boolean on) {
                if( which == 0 )
                    allFolders = on;
                else
                    showOriginals = on;
            }
        }).setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
            @Override public void onClick(android.content.DialogInterface d, int which) { reload(); }
        }).show();
    }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return shown.get(i).id; }

        @Override public View getView(int pos, View old, ViewGroup parent) {
            final android.widget.FrameLayout cell;
            final ImageView image;
            final TextView badge;
            if( old == null ) {
                cell = new android.widget.FrameLayout(GalleryActivity.this);
                int w = Math.max(parent.getWidth()/3, Ui.dp(GalleryActivity.this, 100));
                cell.setLayoutParams(new AbsListView.LayoutParams(Ui.MATCH, w));
                image = new ImageView(GalleryActivity.this);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackgroundColor(Ui.SURFACE);
                cell.addView(image, new android.widget.FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                badge = Ui.text(GalleryActivity.this, "", 12, Ui.ACCENT_TEXT);
                badge.setPadding(Ui.dp(GalleryActivity.this, 6), Ui.dp(GalleryActivity.this, 4), Ui.dp(GalleryActivity.this, 6), Ui.dp(GalleryActivity.this, 4));
                cell.addView(badge);
            }
            else {
                cell = (android.widget.FrameLayout)old;
                image = (ImageView)cell.getChildAt(0);
                badge = (TextView)cell.getChildAt(1);
            }
            final PhotoItem p = shown.get(pos);
            image.setContentDescription(p.name);
            StringBuilder b = new StringBuilder();
            if( p.favorite )
                b.append('♥');
            if( "image/x-adobe-dng".equals(p.mime) )
                b.append(" RAW");
            else if( p.kind() == SeriesName.Kind.VARIANT )
                b.append(" Filter");
            else if( p.kind() == SeriesName.Kind.RESULT )
                b.append(" HDR");
            badge.setText(b);
            image.setTag(p.id);
            Bitmap c = cache.get(p.id);
            image.setImageBitmap(c);
            if( c == null ) {
                final Context app = getApplicationContext();
                final int edge = Ui.dp(GalleryActivity.this, 140);
                thumbs.execute(new Runnable() {
                    @Override public void run() {
                        if( destroyed || !Long.valueOf(p.id).equals(image.getTag()) )
                            return;
                        final Bitmap t = MediaRepo.thumbnail(app, p, edge);
                        main.post(new Runnable() {
                            @Override public void run() {
                                if( t != null && !destroyed ) {
                                    cache.put(p.id, t);
                                    if( Long.valueOf(p.id).equals(image.getTag()) )
                                        image.setImageBitmap(t);
                                }
                            }
                        });
                    }
                });
            }
            return cell;
        }
    }
}
