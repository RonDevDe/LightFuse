/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Hands the cleaned copies to other apps. Only serves plain file names of the private share folder. */
public final class ShareProvider extends ContentProvider {
    static File dir(Context c) {
        File d = new File(c.getCacheDir(), "share");
        if( !d.isDirectory() )
            d.mkdirs();
        return d;
    }

    static void clear(Context c) {
        File[] f = dir(c).listFiles();
        if( f != null ) {
            for(File x : f)
                x.delete();
        }
    }

    static Uri uriFor(Context c, File f) {
        return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".share").appendPath(f.getName()).build();
    }

    private File file(Uri u) throws FileNotFoundException {
        String n = u.getLastPathSegment();
        if( n == null || n.contains("/") || n.contains("..") )
            throw new FileNotFoundException();
        File f = new File(dir(getContext()), n);
        if( !f.isFile() )
            throw new FileNotFoundException();
        return f;
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri u) { return "image/jpeg"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if( !"r".equals(mode) )
            throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        try {
            File f = file(u);
            MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[]{f.getName(), f.length()});
            return c;
        }
        catch(FileNotFoundException e) {
            return null;
        }
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
