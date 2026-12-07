/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.Log;
import android.util.Size;

import androidx.exifinterface.media.ExifInterface;

import org.openbracket.core.JpegMetadataStripper;
import org.openbracket.core.PhotoItem;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Access to photos through the Android media index. */
final class MediaRepo {
    private static final String TAG = "ObMediaRepo";
    static final String MANUAL_FLAG = "MANUAL";
    private MediaRepo() { }

    /** EXIF keys carried over to a variant; everything else is dropped. */
    private static final String[] COPY_TAGS = {
            ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME, ExifInterface.TAG_OFFSET_TIME_ORIGINAL, ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_F_NUMBER, ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_ISO_SPEED_RATINGS, ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_PROCESSING_METHOD
    };
    private static final String[] GPS_TAGS = {
            ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_IMG_DIRECTION,
            ExifInterface.TAG_GPS_IMG_DIRECTION_REF
    };

    static Uri collection() {
        return MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
    }

    static Uri uri(long id) {
        return ContentUris.withAppendedId(collection(), id);
    }

    /** Uri that also yields the GPS data of files other apps wrote. */
    private static Uri originalUri(Context c, Uri u) {
        if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                c.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED ) {
            try {
                return MediaStore.setRequireOriginal(u);
            }
            catch(RuntimeException e) {
                Log.w(TAG, "no original", e);
            }
        }
        return u;
    }

    static List<PhotoItem> query(Context c, String bucket) {
        String selection = bucket == null ? null : MediaStore.Images.Media.BUCKET_DISPLAY_NAME + "=?";
        return query(c, selection, bucket == null ? null : new String[]{bucket});
    }

    /** Originals are kept apart: the subfolder of the current save folder and of earlier ones. */
    static List<PhotoItem> queryOriginals(Context c) {
        return query(c, ObPrefs.ORIGINALS_FOLDER);
    }

    /** Pictures below a top folder such as DCIM/ or Pictures/, with all subfolders. */
    static List<PhotoItem> queryPath(Context c, String prefix) {
        return query(c, MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?", new String[]{prefix + "%"});
    }

    /** Files with the same name and another extension beside each frame, or null if one is missing. */
    static List<Uri> siblings(Context c, List<Uri> frames, String extension) {
        List<Uri> r = siblingsPartial(c, frames, extension);
        return r == null || r.contains(null) ? null : r;
    }

    /** As siblings, but a frame without such a file gets null; null only when nothing can be read. */
    static List<Uri> siblingsPartial(Context c, List<Uri> frames, String extension) {
        List<Uri> r = new ArrayList<>();
        for(Uri u : frames) {
            String name = null, path = null;
            try( Cursor q = c.getContentResolver().query(u, new String[]{MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH}, null, null, null) ) {
                if( q != null && q.moveToFirst() ) {
                    name = q.getString(0);
                    path = q.getString(1);
                }
            }
            catch(RuntimeException e) {
                return null;
            }
            if( name == null || name.lastIndexOf('.') < 0 )
                return null;
            String wanted = name.substring(0, name.lastIndexOf('.')) + "." + extension;
            Uri found = null;
            try( Cursor q = c.getContentResolver().query(collection(), new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?", new String[]{wanted, path}, null) ) {
                if( q != null && q.moveToFirst() )
                    found = uri(q.getLong(0));
            }
            catch(RuntimeException e) {
                return null;
            }
            r.add(found);
        }
        return r;
    }

    /** Decoded as stored, without turning by EXIF, so it lies like the sensor and its DNG. */
    static Bitmap decodeStored(Context c, Uri u, int sample) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = Math.max(1, sample);
        try( InputStream in = new BufferedInputStream(c.getContentResolver().openInputStream(u)) ) {
            return BitmapFactory.decodeStream(in, null, o);
        }
    }

    /**
     * Renames a file in the media store. Pictures of other apps need the user's consent first:
     * then the SecurityException is thrown and the caller asks with createWriteRequest.
     */
    static void rename(Context c, Uri u, String name) {
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        if( c.getContentResolver().update(u, v, null, null) < 1 )
            throw new IllegalStateException("not renamed");
    }

    /** Moves a picture to another folder such as "Pictures/Urlaub/". Throws SecurityException for files of other apps. */
    static void move(Context c, Uri u, String relative) {
        android.content.ContentValues v = new android.content.ContentValues();
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, relative);
        if( c.getContentResolver().update(u, v, null, null) < 1 )
            throw new IllegalStateException("not moved");
    }

    /** Folders below DCIM and Pictures that hold pictures, sorted. */
    static java.util.TreeSet<String> folders(Context c) {
        java.util.TreeSet<String> r = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try( Cursor q = c.getContentResolver().query(collection(), new String[]{MediaStore.MediaColumns.RELATIVE_PATH}, null, null, null) ) {
            while( q != null && q.moveToNext() ) {
                String p = q.getString(0);
                if( p != null && (p.startsWith("DCIM/") || p.startsWith("Pictures/")) )
                    r.add(p.endsWith("/") ? p : p + "/");
            }
        }
        catch(RuntimeException e) {
            Log.w(TAG, "no folders", e);
        }
        return r;
    }

    /** Exposure time times ISO of each picture from its EXIF, 0 where unknown; null if none is known. */
    static double[] exposures(Context c, List<Uri> uris) {
        double[] r = new double[uris.size()];
        boolean any = false;
        for(int i=0;i<r.length;i++) {
            try( InputStream in = c.getContentResolver().openInputStream(uris.get(i)) ) {
                if( in == null )
                    continue;
                ExifInterface e = new ExifInterface(in);
                double t = e.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0);
                double iso = e.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0);
                if( t > 0 && iso > 0 ) {
                    r[i] = t*iso;
                    any = true;
                }
            }
            catch(IOException | RuntimeException ignored) { }
        }
        return any ? r : null;
    }

    /** All EXIF fields worth showing, as "Name: value" lines. */
    static String allExif(Context c, Uri u) {
        String[][] tags = {
            {"Make", ExifInterface.TAG_MAKE}, {"Model", ExifInterface.TAG_MODEL}, {"Software", ExifInterface.TAG_SOFTWARE},
            {"DateTimeOriginal", ExifInterface.TAG_DATETIME_ORIGINAL}, {"OffsetTimeOriginal", ExifInterface.TAG_OFFSET_TIME_ORIGINAL},
            {"ImageWidth", ExifInterface.TAG_IMAGE_WIDTH}, {"ImageLength", ExifInterface.TAG_IMAGE_LENGTH},
            {"PixelXDimension", ExifInterface.TAG_PIXEL_X_DIMENSION}, {"PixelYDimension", ExifInterface.TAG_PIXEL_Y_DIMENSION},
            {"Orientation", ExifInterface.TAG_ORIENTATION}, {"ExposureTime", ExifInterface.TAG_EXPOSURE_TIME},
            {"FNumber", ExifInterface.TAG_F_NUMBER}, {"ISO", ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY},
            {"ExposureBiasValue", ExifInterface.TAG_EXPOSURE_BIAS_VALUE}, {"ExposureProgram", ExifInterface.TAG_EXPOSURE_PROGRAM},
            {"MeteringMode", ExifInterface.TAG_METERING_MODE}, {"Flash", ExifInterface.TAG_FLASH},
            {"WhiteBalance", ExifInterface.TAG_WHITE_BALANCE}, {"FocalLength", ExifInterface.TAG_FOCAL_LENGTH},
            {"FocalLengthIn35mmFilm", ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM}, {"ApertureValue", ExifInterface.TAG_APERTURE_VALUE},
            {"SubjectDistance", ExifInterface.TAG_SUBJECT_DISTANCE}, {"DigitalZoomRatio", ExifInterface.TAG_DIGITAL_ZOOM_RATIO},
            {"ColorSpace", ExifInterface.TAG_COLOR_SPACE}, {"LensMake", ExifInterface.TAG_LENS_MAKE},
            {"LensModel", ExifInterface.TAG_LENS_MODEL}, {"ImageDescription", ExifInterface.TAG_IMAGE_DESCRIPTION},
            {"UserComment", ExifInterface.TAG_USER_COMMENT}, {"GPSLatitude", ExifInterface.TAG_GPS_LATITUDE},
            {"GPSLatitudeRef", ExifInterface.TAG_GPS_LATITUDE_REF}, {"GPSLongitude", ExifInterface.TAG_GPS_LONGITUDE},
            {"GPSLongitudeRef", ExifInterface.TAG_GPS_LONGITUDE_REF}, {"GPSAltitude", ExifInterface.TAG_GPS_ALTITUDE},
            {"GPSDateStamp", ExifInterface.TAG_GPS_DATESTAMP}};
        StringBuilder b = new StringBuilder();
        try( InputStream in = c.getContentResolver().openInputStream(originalUri(c, u)) ) {
            if( in == null )
                return "";
            ExifInterface e = new ExifInterface(in);
            for(String[] t : tags) {
                String v = e.getAttribute(t[1]);
                if( v != null && !v.trim().isEmpty() )
                    b.append(t[0]).append(": ").append(v.trim()).append('\n');
            }
        }
        catch(IOException | RuntimeException ignored) { }
        return b.toString().trim();
    }

    static PhotoItem queryOne(Context c, long id) {
        List<PhotoItem> l = query(c, MediaStore.Images.Media._ID + "=?", new String[]{String.valueOf(id)});
        return l.isEmpty() ? null : l.get(0);
    }

    private static List<PhotoItem> query(Context c, String selection, String[] args) {
        String[] projection = {MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED,
                MediaStore.Images.Media.SIZE, MediaStore.Images.Media.MIME_TYPE,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME};
        List<PhotoItem> r = new ArrayList<>();
        try( Cursor q = c.getContentResolver().query(collection(), projection, selection, args, null) ) {
            if( q == null )
                return r;
            while( q.moveToNext() ) {
                PhotoItem p = new PhotoItem();
                p.id = q.getLong(0);
                String n = q.getString(1);
                p.name = n == null ? "" : n;
                p.date = q.isNull(2) ? q.getLong(3)*1000L : q.getLong(2);
                p.size = q.getLong(4);
                String m = q.getString(5);
                p.mime = m == null ? "" : m;
                String b = q.getString(6);
                p.bucket = b == null ? "" : b;
                r.add(p);
            }
        }
        catch(SecurityException e) {
            Log.w(TAG, "no access to media", e);
        }
        return r;
    }

    static int exifRotation(Context c, Uri u) {
        try( InputStream in = c.getContentResolver().openInputStream(u) ) {
            if( in != null )
                return new ExifInterface(in).getRotationDegrees();
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "no orientation", e);
        }
        return 0;
    }

    interface Cancelled {
        boolean get();
    }

    /** Reads the GPS position once per photo, so sorting and the map work without opening every file. */
    static boolean scanLocations(Context app, List<PhotoItem> items, Cancelled cancelled) {
        PhotoDb db = PhotoDb.get(app);
        boolean changed = false;
        for(PhotoItem p : items) {
            if( cancelled.get() || Thread.currentThread().isInterrupted() )
                return false;
            if( !"image/jpeg".equals(p.mime) ) {
                db.setLocation(p.id, null, null, PhotoDb.SOURCE_NONE);
                continue;
            }
            Info i = readInfo(app, uri(p.id));
            if( Double.isNaN(i.lat) )
                db.setLocation(p.id, null, null, PhotoDb.SOURCE_NONE);
            else {
                db.setLocation(p.id, i.lat, i.lon, i.manual ? PhotoDb.SOURCE_MANUAL : PhotoDb.SOURCE_EXIF);
                changed = true;
            }
        }
        return changed;
    }

    static Bitmap rotate(Bitmap b, int degrees) {
        if( degrees == 0 || b == null )
            return b;
        Matrix m = new Matrix();
        m.postRotate(degrees);
        Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if( r != b )
            b.recycle();
        return r;
    }

    /** Decodes so that the longer edge is at least maxEdge when possible; 0 means full size. */
    static Bitmap decode(Context c, Uri u, int maxEdge) throws IOException {
        ContentResolver cr = c.getContentResolver();
        BitmapFactory.Options o = new BitmapFactory.Options();
        if( maxEdge > 0 ) {
            o.inJustDecodeBounds = true;
            try( InputStream in = cr.openInputStream(u) ) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int edge = Math.max(o.outWidth, o.outHeight), sample = 1;
            while( edge/(sample*2) >= maxEdge )
                sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
        }
        o.inMutable = maxEdge == 0;
        Bitmap b;
        try( InputStream in = new BufferedInputStream(cr.openInputStream(u)) ) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        return b == null ? null : rotate(b, exifRotation(c, u));
    }

    /** Size as stored in the file, before rotation. */
    static int[] size(Context c, Uri u) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try( InputStream in = c.getContentResolver().openInputStream(u) ) {
            BitmapFactory.decodeStream(in, null, o);
        }
        return new int[]{o.outWidth, o.outHeight};
    }

    /** Upright, writable picture as the HDR engine needs it. 0 means full size. */
    static Bitmap decodeEditable(Context c, Uri u, int maxEdge) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        if( maxEdge > 0 ) {
            int[] size = size(c, u);
            int edge = Math.max(size[0], size[1]), sample = 1;
            while( edge/sample > maxEdge )
                sample *= 2;
            o.inSampleSize = sample;
        }
        o.inMutable = true;
        Bitmap b;
        try( InputStream in = new BufferedInputStream(c.getContentResolver().openInputStream(u)) ) {
            b = BitmapFactory.decodeStream(in, null, o);
        }
        return b == null ? null : rotate(b, exifRotation(c, u));
    }

    static Bitmap thumbnail(Context c, PhotoItem p, int edge) {
        Uri u = uri(p.id);
        try {
            if( Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q )
                return c.getContentResolver().loadThumbnail(u, new Size(edge, edge), null);
            return decode(c, u, edge);
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "no thumbnail for " + p.name, e);
            return null;
        }
    }

    static final class Info {
        double lat = Double.NaN, lon = Double.NaN;
        boolean manual;
        String make, model, exposure, iso, fNumber, focal;
    }

    static Info readInfo(Context c, Uri u) {
        Info i = new Info();
        try( InputStream in = c.getContentResolver().openInputStream(originalUri(c, u)) ) {
            if( in == null )
                return i;
            ExifInterface e = new ExifInterface(in);
            double[] ll = e.getLatLong();
            if( ll != null ) {
                i.lat = ll[0];
                i.lon = ll[1];
            }
            String method = e.getAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD);
            i.manual = method != null && method.contains(MANUAL_FLAG);
            i.make = e.getAttribute(ExifInterface.TAG_MAKE);
            i.model = e.getAttribute(ExifInterface.TAG_MODEL);
            i.exposure = e.getAttribute(ExifInterface.TAG_EXPOSURE_TIME);
            i.iso = e.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS);
            i.fNumber = e.getAttribute(ExifInterface.TAG_F_NUMBER);
            i.focal = e.getAttribute(ExifInterface.TAG_FOCAL_LENGTH);
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "no exif", e);
        }
        return i;
    }

    /** Writes the location into the file, marked as manual. False when the file cannot be changed. */
    static boolean writeManualLocation(Context c, Uri u, double lat, double lon) {
        try( ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(u, "rw") ) {
            if( f == null )
                return false;
            ExifInterface e = new ExifInterface(f.getFileDescriptor());
            e.setLatLong(lat, lon);
            e.setAttribute(ExifInterface.TAG_GPS_PROCESSING_METHOD, MANUAL_FLAG);
            e.saveAttributes();
            return true;
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "cannot write location", e);
            return false;
        }
    }

    static boolean removeLocation(Context c, Uri u) {
        try( ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(u, "rw") ) {
            if( f == null )
                return false;
            ExifInterface e = new ExifInterface(f.getFileDescriptor());
            for(String t : GPS_TAGS)
                e.setAttribute(t, null);
            e.saveAttributes();
            return true;
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "cannot remove location", e);
            return false;
        }
    }

    /** Copy in the private share folder without metadata; orientation alone is kept so the picture stays upright. */
    static File strippedCopy(Context c, PhotoItem p) throws IOException {
        File dir = ShareProvider.dir(c);
        File out = new File(dir, "foto_" + p.id + ".jpg");
        try( InputStream in = new BufferedInputStream(c.getContentResolver().openInputStream(uri(p.id)));
             OutputStream o = new BufferedOutputStream(new FileOutputStream(out)) ) {
            JpegMetadataStripper.strip(in, o);
        }
        int rotation = exifRotation(c, uri(p.id));
        if( rotation != 0 ) {
            ExifInterface e = new ExifInterface(out.getAbsolutePath());
            e.setAttribute(ExifInterface.TAG_ORIENTATION, String.valueOf(
                    rotation == 90 ? ExifInterface.ORIENTATION_ROTATE_90 :
                    rotation == 180 ? ExifInterface.ORIENTATION_ROTATE_180 : ExifInterface.ORIENTATION_ROTATE_270));
            e.saveAttributes();
        }
        return out;
    }

    /** Stores a finished JPEG. Beside placeBeside when given, otherwise in the main folder. */
    static Uri saveFinished(Context c, Bitmap bitmap, String name, Uri placeBeside, Uri metadataFrom, boolean keepMetadata, String description) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Uri collection = CaptureStore.images(c);
        String relative = ObPrefs.relativeMain(c);
        if( placeBeside != null ) {
            try( Cursor q = cr.query(placeBeside, new String[]{MediaStore.Images.Media.RELATIVE_PATH, MediaStore.Images.Media.VOLUME_NAME}, null, null, null) ) {
                if( q != null && q.moveToFirst() ) {
                    if( q.getString(0) != null )
                        relative = q.getString(0);
                    if( q.getString(1) != null )
                        collection = MediaStore.Images.Media.getContentUri(q.getString(1));
                }
            }
        }
        Uri u = CaptureStore.create(c, collection, relative, name, "image/jpeg");
        boolean done = false;
        try {
            try( OutputStream o = cr.openOutputStream(u) ) {
                if( o == null || !bitmap.compress(Bitmap.CompressFormat.JPEG, ObPrefs.quality(c), o) )
                    throw new IOException("cannot write file");
            }
            if( keepMetadata && metadataFrom != null )
                copyExif(c, metadataFrom, u, description);
            CaptureStore.publish(c, u);
            done = true;
            return u;
        }
        finally {
            if( !done )
                cr.delete(u, null, null);
        }
    }

    /** Also marks the picture as made by LightFuse; the exposure values stay those of the reference frame. */
    private static void copyExif(Context c, Uri from, Uri to, String description) {
        try( InputStream in = c.getContentResolver().openInputStream(originalUri(c, from));
             ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(to, "rw") ) {
            if( in == null || f == null )
                return;
            ExifInterface src = new ExifInterface(in);
            ExifInterface dst = new ExifInterface(f.getFileDescriptor());
            for(String t : COPY_TAGS) {
                String a = src.getAttribute(t);
                if( a != null )
                    dst.setAttribute(t, a);
            }
            dst.setAttribute(ExifInterface.TAG_SOFTWARE, Ui.appName(c));
            if( description != null ) {
                dst.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, description);
                dst.setAttribute(ExifInterface.TAG_USER_COMMENT, description);
            }
            dst.saveAttributes();
        }
        catch(IOException | RuntimeException e) {
            Log.w(TAG, "cannot copy exif", e);
        }
    }
}
