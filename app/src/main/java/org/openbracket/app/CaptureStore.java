/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;

import androidx.exifinterface.media.ExifInterface;

import net.sourceforge.opencamera.cameracontroller.RawImage;
import org.openbracket.core.JpegMetadataStripper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Writes captured files. Originals go to a subfolder; finished pictures to the main folder. */
final class CaptureStore {
    private static final String TAG = "ObCaptureStore";
    private CaptureStore() { }

    /** Creates a hidden entry that becomes visible through {@link #publish}. */
    static Uri create(Context c, Uri collection, String relative, String name, String mime) throws IOException {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, relative);
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri u = c.getContentResolver().insert(collection, v);
        if( u == null )
            throw new IOException("cannot create " + name);
        return u;
    }

    static void publish(Context c, Uri u) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.IS_PENDING, 0);
        c.getContentResolver().update(u, v, null, null);
    }

    static Uri images(Context c) {
        return MediaStore.Images.Media.getContentUri(ObPrefs.volume(c));
    }

    static Uri videos(Context c) {
        return MediaStore.Video.Media.getContentUri(ObPrefs.volume(c));
    }

    private static int orientation(byte[] jpeg) {
        try {
            return new ExifInterface(new ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
        }
        catch(IOException | RuntimeException e) {
            return ExifInterface.ORIENTATION_NORMAL;
        }
    }

    /** With metadata off only the orientation stays, so the picture is not turned sideways. */
    static Uri saveJpeg(Context c, byte[] jpeg, String relative, String name) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Uri u = create(c, images(c), relative, name, "image/jpeg");
        boolean done = false;
        try {
            boolean clean = ObPrefs.metadataOff(c);
            byte[] data = clean ? JpegMetadataStripper.strip(jpeg) : jpeg;
            try( OutputStream o = cr.openOutputStream(u) ) {
                if( o == null )
                    throw new IOException("cannot open " + name);
                o.write(data);
            }
            int orientation = orientation(jpeg);
            if( clean && orientation != ExifInterface.ORIENTATION_NORMAL ) {
                try( ParcelFileDescriptor f = cr.openFileDescriptor(u, "rw") ) {
                    if( f != null ) {
                        ExifInterface e = new ExifInterface(f.getFileDescriptor());
                        e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(orientation));
                        e.saveAttributes();
                    }
                }
            }
            publish(c, u);
            done = true;
            return u;
        }
        finally {
            if( !done )
                cr.delete(u, null, null);
        }
    }

    static Uri saveRaw(Context c, RawImage raw, String relative, String name) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Uri u = create(c, images(c), relative, name, "image/x-adobe-dng");
        boolean done = false;
        try {
            try( OutputStream o = cr.openOutputStream(u) ) {
                if( o == null )
                    throw new IOException("cannot open " + name);
                raw.writeImage(o);
            }
            publish(c, u);
            done = true;
            return u;
        }
        finally {
            if( !done )
                cr.delete(u, null, null);
        }
    }

    static void delete(Context c, Uri u) {
        try {
            c.getContentResolver().delete(u, null, null);
        }
        catch(RuntimeException e) {
            Log.w(TAG, "cannot delete " + u, e);
        }
    }
}
