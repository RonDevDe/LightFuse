/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import net.sourceforge.opencamera.R;
import org.openbracket.core.PhotoItem;

import java.util.ArrayList;
import java.util.List;

/** Map of located photos, or a position picker. Only ever opened after the user switched the map on. */
public final class MapActivity extends Activity {
    static final String EXTRA_LAT = "lat", EXTRA_LON = "lon";
    private static final String EXTRA_PICK = "pick";
    private TileMapView map;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<PhotoItem> photos = new ArrayList<>();

    private static void confirmThen(final Activity a, final Runnable go) {
        if( ObPrefs.mapEnabled(a) ) {
            go.run();
            return;
        }
        new AlertDialog.Builder(a).setTitle(R.string.ob_map_consent_title).setMessage(R.string.ob_map_consent)
                .setPositiveButton(R.string.ob_map_enable, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        ObPrefs.setMapEnabled(a, true);
                        go.run();
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    static void open(final Activity a) {
        confirmThen(a, new Runnable() {
            @Override public void run() { a.startActivity(new Intent(a, MapActivity.class)); }
        });
    }

    /** Opens the map at the position of one photo. */
    static void show(final Activity a, final double lat, final double lon) {
        confirmThen(a, new Runnable() {
            @Override public void run() {
                a.startActivity(new Intent(a, MapActivity.class).putExtra(EXTRA_LAT, lat).putExtra(EXTRA_LON, lon));
            }
        });
    }

    static void pick(final Activity a, final int request, final double[] start) {
        confirmThen(a, new Runnable() {
            @Override public void run() {
                Intent i = new Intent(a, MapActivity.class).putExtra(EXTRA_PICK, true);
                if( start != null )
                    i.putExtra(EXTRA_LAT, start[0]).putExtra(EXTRA_LON, start[1]);
                a.startActivityForResult(i, request);
            }
        });
    }

    private String userAgent() {
        String v = "0";
        try {
            v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        }
        catch(Exception ignored) { }
        return "LightFuse/" + v + " (Android; open source camera app)";
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if( !ObPrefs.mapEnabled(this) ) {
            finish();
            return;
        }
        final boolean picking = getIntent().getBooleanExtra(EXTRA_PICK, false);
        LinearLayout root = Ui.column(this);
        root.addView(Ui.topBar(this, getString(picking ? R.string.ob_place_on_map : R.string.ob_map)));
        FrameLayout frame = new FrameLayout(this);
        map = new TileMapView(this, ObPrefs.tileUrl(this), userAgent());
        frame.addView(map, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        // required attribution, always visible
        TextView credit = Ui.text(this, getString(R.string.ob_map_credit), 12, 0xFF17120A);
        credit.setBackgroundColor(0xE6FFFFFF);
        credit.setPadding(Ui.dp(this, 6), Ui.dp(this, 3), Ui.dp(this, 6), Ui.dp(this, 3));
        credit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright")));
                }
                catch(RuntimeException ignored) { }
            }
        });
        frame.addView(credit, new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM|Gravity.END));
        root.addView(frame, new LinearLayout.LayoutParams(Ui.MATCH, 0, 1f));
        stripLabel = Ui.text(this, "", 13, Ui.MUTED);
        stripLabel.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), 0);
        stripLabel.setVisibility(View.GONE);
        root.addView(stripLabel);
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        strip = Ui.row(this);
        strip.setPadding(Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 8));
        scroll.addView(strip);
        root.addView(scroll);
        if( picking ) {
            map.setCrosshair(true);
            if( getIntent().hasExtra(EXTRA_LAT) )
                map.centre(getIntent().getDoubleExtra(EXTRA_LAT, 0), getIntent().getDoubleExtra(EXTRA_LON, 0), 14);
            else
                map.centre(51.0, 10.0, 5);
            LinearLayout actions = Ui.row(this);
            actions.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 10));
            actions.addView(Ui.button(this, getString(R.string.ob_place_use), true, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    setResult(RESULT_OK, new Intent().putExtra(EXTRA_LAT, map.centreLat()).putExtra(EXTRA_LON, map.centreLon()));
                    finish();
                }
            }), new LinearLayout.LayoutParams(0, Ui.WRAP, 1f));
            root.addView(actions);
        }
        else {
            if( getIntent().hasExtra(EXTRA_LAT) )
                map.centre(getIntent().getDoubleExtra(EXTRA_LAT, 0), getIntent().getDoubleExtra(EXTRA_LON, 0), 15);
            else
                map.centre(51.0, 10.0, 5);
            map.setListener(new TileMapView.Listener() {
                @Override public void onMarker(long id) {
                    PhotoItem p = photo(id);
                    if( p != null )
                        PhotoActivity.open(MapActivity.this, p);
                }
                @Override public void onCluster(List<Long> ids) {
                    showStrip(ids);
                }
            });
            loadMarkers();
        }
        Ui.setRoot(this, root);
    }

    private void loadMarkers() {
        final Context app = getApplicationContext();
        final boolean focus = getIntent().hasExtra(EXTRA_LAT);
        new Thread(new Runnable() {
            @Override public void run() {
                List<PhotoItem> all = MediaRepo.query(app, null);
                List<PhotoItem> unscanned = PhotoDb.get(app).merge(all);
                if( MediaRepo.scanLocations(app, unscanned, MapActivity.this::isDestroyed) ) {
                    all = MediaRepo.query(app, null);
                    PhotoDb.get(app).merge(all);
                }
                final List<PhotoItem> located = PhotoItem.forMap(all, ObPrefs.ORIGINALS_FOLDER);
                main.post(new Runnable() {
                    @Override public void run() {
                        if( isDestroyed() )
                            return;
                        List<TileMapView.Marker> m = new ArrayList<>();
                        double minLat = 90, maxLat = -90, minLon = 180, maxLon = -180;
                        photos.clear();
                        for(PhotoItem p : located) {
                            photos.add(p);
                            m.add(new TileMapView.Marker(p.lat, p.lon, p.id, p.manual));
                            minLat = Math.min(minLat, p.lat);
                            maxLat = Math.max(maxLat, p.lat);
                            minLon = Math.min(minLon, p.lon);
                            maxLon = Math.max(maxLon, p.lon);
                        }
                        map.setMarkers(m);
                        if( !focus && !photos.isEmpty() )
                            map.showRange(minLat, maxLat, minLon, maxLon);
                        else if( !focus )
                            Toast.makeText(MapActivity.this, R.string.ob_map_empty, Toast.LENGTH_LONG).show();
                    }
                });
            }
        }, "ob-markers").start();
    }

    private PhotoItem photo(long id) {
        for(PhotoItem p : photos) {
            if( p.id == id )
                return p;
        }
        return null;
    }

    private LinearLayout strip;
    private TextView stripLabel;
    private int stripRun;

    /** Small previews of the photos in the chosen circle, loaded one after the other. */
    private void showStrip(List<Long> ids) {
        final List<PhotoItem> list = new ArrayList<>();
        for(long id : ids) {
            PhotoItem p = photo(id);
            if( p != null )
                list.add(p);
        }
        PhotoItem.sort(list, PhotoItem.Sort.NEWEST);
        strip.removeAllViews();
        stripLabel.setVisibility(View.VISIBLE);
        stripLabel.setText(getString(R.string.ob_map_photos, list.size()));
        final List<Long> order = new ArrayList<>();
        final List<android.widget.ImageView> cells = new ArrayList<>();
        int size = Ui.dp(this, 56);
        for(final PhotoItem p : list) {
            order.add(p.id);
            android.widget.ImageView v = new android.widget.ImageView(this);
            v.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            v.setBackgroundColor(0xFF23272B);
            v.setContentDescription(p.name);
            v.setOnClickListener(x -> {
                PhotoActivity.sequence = order;
                PhotoActivity.open(this, p);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.setMargins(0, 0, Ui.dp(this, 4), 0);
            strip.addView(v, lp);
            cells.add(v);
        }
        final int run = ++stripRun;
        final Context app = getApplicationContext();
        new Thread(() -> {
            for(int i=0;i<list.size() && run == stripRun && !isDestroyed();i++) {
                final Bitmap b = MediaRepo.thumbnail(app, list.get(i), Ui.dp(app, 112));
                final int k = i;
                main.post(() -> {
                    if( run == stripRun && b != null )
                        cells.get(k).setImageBitmap(b);
                });
            }
        }, "ob-strip").start();
    }

    /** Photos at about the same place: choose one from a list. */
    private void chooseFrom(List<Long> ids) {
        final List<PhotoItem> list = new ArrayList<>();
        for(long id : ids) {
            PhotoItem p = photo(id);
            if( p != null )
                list.add(p);
        }
        PhotoItem.sort(list, PhotoItem.Sort.NEWEST);
        String[] names = new String[list.size()];
        for(int i=0;i<names.length;i++)
            names[i] = (list.get(i).place != null ? list.get(i).place + " · " : "") + list.get(i).name;
        new AlertDialog.Builder(this).setItems(names, (d, w) -> PhotoActivity.open(this, list.get(w))).show();
    }

    @Override protected void onDestroy() {
        if( map != null )
            map.close();
        super.onDestroy();
    }
}
