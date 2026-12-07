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
    private Button selectionLabel, deleteButton, renameButton, moveButton, scopeChip;
    private TextView folderTitle, selectionCount;
    private static final int REQ_MOVE = 5;
    private String moveTo;
    private List<android.net.Uri> pendingWrite;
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
            // slim icons, so the bar fits on narrow phones; it scrolls sideways if it still does not
            LinearLayout icons = Ui.row(this);
            scopeChip = Ui.chip(this, "📁▾", false, v -> chooseFolder());
            scopeChip.setContentDescription(getString(R.string.ob_scope));
            icons.addView(scopeChip);
            icons.addView(Ui.chipGap(this));
            Button sortChip = Ui.chip(this, "⇅", false, v -> chooseSort());
            sortChip.setContentDescription(getString(R.string.ob_sort));
            icons.addView(sortChip);
            icons.addView(Ui.chipGap(this));
            Button mapChip = Ui.chip(this, "🗺", false, v -> MapActivity.open(GalleryActivity.this));
            mapChip.setContentDescription(getString(R.string.ob_map));
            icons.addView(mapChip);
            icons.addView(Ui.chipGap(this));
            Button moreChip = Ui.chip(this, "⋮", false, null);
            moreChip.setContentDescription(getString(R.string.ob_more));
            moreChip.setOnClickListener(this::showMore);
            icons.addView(moreChip);
            android.widget.HorizontalScrollView iconScroll = new android.widget.HorizontalScrollView(this);
            iconScroll.setHorizontalScrollBarEnabled(false);
            iconScroll.addView(icons);
            bar.addView(iconScroll, new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
            folderTitle = (TextView)bar.getChildAt(1);
            folderTitle.setText(titleText());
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
        selectionBar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        selectionCount = Ui.text(this, "", 14, Ui.TEXT);
        selectionBar.addView(selectionCount, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 0, 0, 8, 0));
        selectionLabel = Ui.button(this, getString(R.string.ob_sel_hdr), true, v -> reviewSelection());
        selectionBar.addView(selectionLabel);
        deleteButton = Ui.button(this, getString(R.string.ob_delete), false, v -> deleteSelected());
        selectionBar.addView(deleteButton, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        moveButton = Ui.button(this, getString(R.string.ob_move), false, v -> moveSelected());
        selectionBar.addView(moveButton, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        renameButton = Ui.button(this, getString(R.string.ob_rename), false, v -> renameSelected());
        selectionBar.addView(renameButton, Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        selectionBar.addView(Ui.button(this, getString(R.string.ob_select_all), false, v -> {
            for(PhotoItem p : shown)
                selected.add(p.id);
            updateSelection();
        }), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        selectionBar.addView(Ui.button(this, getString(R.string.ob_properties), false, v -> showProperties()), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        selectionBar.addView(Ui.button(this, "✕", false, new View.OnClickListener() {
            @Override public void onClick(View v) {
                selected.clear();
                selecting = false;
                updateSelection();
            }
        }), Ui.margins(this, Ui.WRAP, Ui.WRAP, 0, 6, 0, 0, 0));
        selectionScroll = new android.widget.HorizontalScrollView(this);
        selectionScroll.setHorizontalScrollBarEnabled(false);
        selectionScroll.addView(selectionBar);
        selectionScroll.setVisibility(View.GONE);
        root.addView(selectionScroll);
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
                if( selecting || !selected.isEmpty() )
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

    private android.widget.HorizontalScrollView selectionScroll;
    /** Selection mode from the menu: taps select even while nothing is selected yet. */
    private boolean selecting;

    private void updateSelection() {
        boolean on = selecting || !selected.isEmpty();
        selectionScroll.setVisibility(on ? View.VISIBLE : View.GONE);
        selectionCount.setText(getString(R.string.ob_selected_count, selected.size()));
        boolean any = !selected.isEmpty();
        selectionLabel.setEnabled(selected.size() > 1);
        deleteButton.setEnabled(any);
        moveButton.setEnabled(any);
        renameButton.setEnabled(any);
        adapter.notifyDataSetChanged();
    }

    private String titleText() {
        int[] names = {0, R.string.ob_scope_dcim, R.string.ob_scope_pictures, R.string.ob_scope_all};
        int s = allFolders ? 3 : ObPrefs.galleryScope(this);
        return s == 0 ? ObPrefs.folder(this) : getString(names[s]);
    }

    /** The menu behind ⋮: selection, scope, originals and properties. */
    private void showMore(View anchor) {
        android.widget.PopupMenu m = new android.widget.PopupMenu(this, anchor);
        m.getMenu().add(0, 1, 0, R.string.ob_select);
        m.getMenu().add(0, 2, 1, R.string.ob_select_all);
        m.getMenu().add(0, 3, 2, R.string.ob_scope_all_folders).setCheckable(true).setChecked(allFolders);
        m.getMenu().add(0, 4, 3, R.string.ob_scope_originals).setCheckable(true).setChecked(showOriginals);
        m.getMenu().add(0, 5, 4, R.string.ob_properties);
        m.setOnMenuItemClickListener(i -> {
            switch( i.getItemId() ) {
                case 1: selecting = true; updateSelection(); break;
                case 2:
                    selecting = true;
                    for(PhotoItem p : shown)
                        selected.add(p.id);
                    updateSelection();
                    break;
                case 3: allFolders = !allFolders; folderTitle.setText(titleText()); reload(); break;
                case 4: showOriginals = !showOriginals; reload(); break;
                case 5: showProperties(); break;
                default: break;
            }
            return true;
        });
        m.show();
    }

    /** Numbers of the selection, or of everything shown when nothing is selected. */
    private void showProperties() {
        List<PhotoItem> items = selected.isEmpty() ? new ArrayList<>(shown) : selectedItems();
        long bytes = 0, first = Long.MAX_VALUE, last = 0;
        int hdr = 0, filtered = 0, raw = 0, located = 0;
        for(PhotoItem p : items) {
            bytes += p.size;
            if( p.date > 0 ) {
                first = Math.min(first, p.date);
                last = Math.max(last, p.date);
            }
            if( "image/x-adobe-dng".equals(p.mime) )
                raw++;
            else if( p.kind() == SeriesName.Kind.RESULT )
                hdr++;
            else if( p.kind() == SeriesName.Kind.VARIANT )
                filtered++;
            if( p.hasLocation() )
                located++;
        }
        java.text.DateFormat f = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
        String span = items.isEmpty() || last == 0 ? "–" : f.format(new java.util.Date(first)) + (first == last ? "" : " – " + f.format(new java.util.Date(last)));
        String where = series != null ? series : selected.isEmpty() ? titleText() : getString(R.string.ob_selected_count, items.size());
        String text = getString(R.string.ob_properties_text, where, items.size(), hdr, filtered, raw, located,
                android.text.format.Formatter.formatFileSize(this, bytes), span);
        new AlertDialog.Builder(this).setTitle(R.string.ob_properties).setMessage(text).setPositiveButton(android.R.string.ok, null).show();
    }

    /** Runs op; if Android asks for permission to change files of other apps, asks once for all of them. */
    private void withWriteAccess(List<android.net.Uri> uris, int request, Runnable op) {
        try {
            op.run();
        }
        catch(SecurityException e) {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ) {
                pendingWrite = uris;
                try {
                    startIntentSenderForResult(android.provider.MediaStore.createWriteRequest(getContentResolver(), uris).getIntentSender(), request, null, 0, 0, 0);
                    return;
                }
                catch(android.content.IntentSender.SendIntentException ignored) { }
            }
            android.widget.Toast.makeText(this, R.string.ob_write_failed, android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private void moveSelected() {
        final java.util.TreeSet<String> found = MediaRepo.folders(this);
        found.add(ObPrefs.relativeMain(this));
        found.add("Pictures/");
        found.add("DCIM/Camera/");
        final List<String> targets = new ArrayList<>(found);
        final List<String> labels = new ArrayList<>();
        for(String t : targets)
            labels.add("📁 " + t.substring(0, t.length()-1));
        labels.add(getString(R.string.ob_new_folder_pictures));
        labels.add(getString(R.string.ob_new_folder_dcim));
        new AlertDialog.Builder(this).setTitle(getString(R.string.ob_move_to, selected.size())).setItems(labels.toArray(new String[0]), (d, w) -> {
            if( w < targets.size() )
                moveTo(targets.get(w));
            else
                askNewFolder(w == targets.size() ? "Pictures/" : "DCIM/");
        }).show();
    }

    private void askNewFolder(final String parent) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        e.setHint(R.string.ob_folder_name);
        new AlertDialog.Builder(this).setTitle(parent).setView(e).setPositiveButton(android.R.string.ok, (d, w) -> {
            String n = e.getText().toString().trim().replaceAll("[^\\p{L}\\p{N} ._-]", "");
            if( !n.isEmpty() )
                moveTo(parent + n + "/");
        }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private void moveTo(String relative) {
        moveTo = relative;
        final List<android.net.Uri> uris = new ArrayList<>();
        for(PhotoItem p : selectedItems())
            uris.add(MediaRepo.uri(p.id));
        withWriteAccess(uris, REQ_MOVE, () -> doMove(uris, relative));
    }

    private void doMove(List<android.net.Uri> uris, String relative) {
        int failed = 0;
        for(android.net.Uri u : uris) {
            try {
                MediaRepo.move(this, u, relative);
            }
            catch(SecurityException e) {
                if( failed == 0 && uris.indexOf(u) == 0 )
                    throw e; // nothing moved yet: ask for permission
                failed++;
            }
            catch(RuntimeException e) {
                failed++;
            }
        }
        android.widget.Toast.makeText(this, failed == 0 ? getString(R.string.ob_moved, uris.size(), relative) : getString(R.string.ob_move_partly, failed), android.widget.Toast.LENGTH_LONG).show();
        selected.clear();
        selecting = false;
        updateSelection();
        reload();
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



    /** Own folder, all of DCIM, all of Pictures or everything. */
    private void chooseFolder() {
        String[] labels = {ObPrefs.folder(this), getString(R.string.ob_scope_dcim), getString(R.string.ob_scope_pictures), getString(R.string.ob_scope_all)};
        new AlertDialog.Builder(this).setTitle(R.string.ob_scope).setItems(labels, (d, w) -> {
            ObPrefs.setInt(this, "ob_gallery_scope", w);
            allFolders = false;
            folderTitle.setText(titleText());
            reload();
        }).show();
    }

    private void doMoveSafely(List<android.net.Uri> uris, String relative) {
        try {
            doMove(uris, relative);
        }
        catch(SecurityException e) {
            android.widget.Toast.makeText(this, R.string.ob_write_failed, android.widget.Toast.LENGTH_LONG).show();
        }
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
        selecting = false;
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
        if( items.size() > 1 ) {
            renameMany(items);
            return;
        }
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

    /** Several pictures get one name with a running number, in the order shown. */
    private void renameMany(final List<PhotoItem> items) {
        android.widget.EditText e = new android.widget.EditText(this);
        e.setSingleLine(true);
        String first = items.get(0).name;
        int dot = first.lastIndexOf('.');
        e.setText(dot > 0 ? first.substring(0, dot) : first);
        new AlertDialog.Builder(this).setTitle(getString(R.string.ob_rename_many, items.size())).setMessage(R.string.ob_rename_many_hint).setView(e)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String n = e.getText().toString().trim().replaceAll("[/\\\\:*?\"<>|]", "-");
                    if( n.isEmpty() )
                        return;
                    final List<android.net.Uri> uris = new ArrayList<>();
                    final List<String> names = new ArrayList<>();
                    int digits = String.valueOf(items.size()).length() < 2 ? 2 : String.valueOf(items.size()).length();
                    for(int i=0;i<items.size();i++) {
                        PhotoItem p = items.get(i);
                        int at = p.name.lastIndexOf('.');
                        uris.add(MediaRepo.uri(p.id));
                        names.add(n + "_" + String.format(java.util.Locale.ROOT, "%0" + digits + "d", i+1) + (at > 0 ? p.name.substring(at) : ""));
                    }
                    renameAll = names;
                    withWriteAccess(uris, REQ_RENAME_MANY, () -> doRenameAll(uris, names));
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private static final int REQ_RENAME_MANY = 6;
    private List<String> renameAll;

    private void doRenameAll(List<android.net.Uri> uris, List<String> names) {
        int failed = 0;
        for(int i=0;i<uris.size();i++) {
            try {
                MediaRepo.rename(this, uris.get(i), names.get(i));
            }
            catch(SecurityException e) {
                if( i == 0 )
                    throw e;
                failed++;
            }
            catch(RuntimeException e) {
                failed++;
            }
        }
        if( failed > 0 )
            android.widget.Toast.makeText(this, getString(R.string.ob_rename_partly, failed), android.widget.Toast.LENGTH_LONG).show();
        selected.clear();
        selecting = false;
        updateSelection();
        reload();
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
        else if( code == REQ_MOVE && result == RESULT_OK && pendingWrite != null )
            doMoveSafely(pendingWrite, moveTo);
        else if( code == REQ_RENAME_MANY && result == RESULT_OK && pendingWrite != null && renameAll != null ) {
            try {
                doRenameAll(pendingWrite, renameAll);
            }
            catch(SecurityException e) {
                android.widget.Toast.makeText(this, R.string.ob_write_failed, android.widget.Toast.LENGTH_LONG).show();
            }
        }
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
            boolean marked = selected.contains(p.id);
            image.setAlpha(marked ? 0.45f : 1f);
            if( marked )
                b.append("✓ ");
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
