/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.openbracket.core.PhotoItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Local-only gallery data. Tags and favourites never leave the device and are not written into files. */
final class PhotoDb extends SQLiteOpenHelper {
    static final String SOURCE_EXIF = "exif", SOURCE_MANUAL = "manual", SOURCE_NONE = "none";
    private static PhotoDb instance;

    static synchronized PhotoDb get(Context c) {
        if( instance == null )
            instance = new PhotoDb(c.getApplicationContext());
        return instance;
    }

    private PhotoDb(Context c) {
        super(c, "gallery.db", null, 1);
    }

    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE photo(id INTEGER PRIMARY KEY, favorite INTEGER NOT NULL DEFAULT 0, lat REAL, lon REAL, source TEXT, place TEXT)");
        d.execSQL("CREATE TABLE tag(id INTEGER NOT NULL, tag TEXT NOT NULL, PRIMARY KEY(id, tag))");
        d.execSQL("CREATE INDEX tag_name ON tag(tag)");
    }

    @Override public void onUpgrade(SQLiteDatabase d, int oldV, int newV) { }

    private void ensure(SQLiteDatabase d, long id) {
        ContentValues v = new ContentValues();
        v.put("id", id);
        d.insertWithOnConflict("photo", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    private void update(long id, ContentValues v) {
        SQLiteDatabase d = getWritableDatabase();
        ensure(d, id);
        d.update("photo", v, "id=?", new String[]{String.valueOf(id)});
    }

    /** Fills in favourites, tags and locations. Returns the ids without a recorded location scan. */
    synchronized List<PhotoItem> merge(List<PhotoItem> items) {
        SQLiteDatabase d = getReadableDatabase();
        Map<Long,PhotoItem> m = new HashMap<>();
        for(PhotoItem p : items)
            m.put(p.id, p);
        java.util.Set<Long> scanned = new java.util.HashSet<>();
        try( Cursor c = d.query("photo", new String[]{"id","favorite","lat","lon","source","place"}, null, null, null, null, null) ) {
            while( c.moveToNext() ) {
                PhotoItem p = m.get(c.getLong(0));
                if( p == null )
                    continue;
                p.favorite = c.getInt(1) != 0;
                String source = c.getString(4);
                if( source != null ) {
                    scanned.add(p.id);
                    if( !c.isNull(2) && !c.isNull(3) ) {
                        p.lat = c.getDouble(2);
                        p.lon = c.getDouble(3);
                    }
                    p.manual = SOURCE_MANUAL.equals(source);
                }
                p.place = c.getString(5);
            }
        }
        try( Cursor c = d.query("tag", new String[]{"id","tag"}, null, null, null, null, "tag") ) {
            while( c.moveToNext() ) {
                PhotoItem p = m.get(c.getLong(0));
                if( p != null )
                    p.tags.add(c.getString(1));
            }
        }
        List<PhotoItem> unscanned = new ArrayList<>();
        for(PhotoItem p : items) {
            if( !scanned.contains(p.id) )
                unscanned.add(p);
        }
        return unscanned;
    }

    synchronized void setFavorite(long id, boolean on) {
        ContentValues v = new ContentValues();
        v.put("favorite", on ? 1 : 0);
        update(id, v);
    }

    synchronized void setLocation(long id, Double lat, Double lon, String source) {
        ContentValues v = new ContentValues();
        v.put("lat", lat);
        v.put("lon", lon);
        v.put("source", source);
        update(id, v);
    }

    synchronized void setPlace(long id, String place) {
        ContentValues v = new ContentValues();
        v.put("place", place == null || place.trim().isEmpty() ? null : place.trim());
        update(id, v);
    }

    synchronized void addTag(long id, String tag) {
        String t = PhotoItem.normalizeTag(tag);
        if( t.isEmpty() )
            return;
        ContentValues v = new ContentValues();
        v.put("id", id);
        v.put("tag", t);
        getWritableDatabase().insertWithOnConflict("tag", null, v, SQLiteDatabase.CONFLICT_IGNORE);
    }

    synchronized void removeTag(long id, String tag) {
        getWritableDatabase().delete("tag", "id=? AND tag=?", new String[]{String.valueOf(id), tag});
    }

    synchronized List<String> allTags() {
        List<String> r = new ArrayList<>();
        try( Cursor c = getReadableDatabase().rawQuery("SELECT DISTINCT tag FROM tag ORDER BY tag COLLATE NOCASE", null) ) {
            while( c.moveToNext() )
                r.add(c.getString(0));
        }
        return r;
    }

    synchronized void delete(long id) {
        String[] a = {String.valueOf(id)};
        SQLiteDatabase d = getWritableDatabase();
        d.delete("photo", "id=?", a);
        d.delete("tag", "id=?", a);
    }
}
