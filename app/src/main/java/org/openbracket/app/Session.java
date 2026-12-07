/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.openbracket.core.OriginalsPolicy;

import java.util.ArrayList;
import java.util.List;

/**
 * The series being worked on. It lives in the settings so it survives the app being closed:
 * originals are only removed once a finished picture exists.
 */
final class Session {
    private static final String BASE = "ob_session_base", FILES = "ob_session_files", SAVED = "ob_session_saved";
    private Session() { }

    static void start(Context c, String base, List<Uri> files) {
        StringBuilder b = new StringBuilder();
        for(Uri u : files)
            b.append(u).append('\n');
        ObPrefs.sp(c).edit().putString(BASE, base).putString(FILES, b.toString()).putBoolean(SAVED, false).apply();
    }

    static void markSaved(Context c) {
        ObPrefs.sp(c).edit().putBoolean(SAVED, true).apply();
    }

    /** Ends the session: called when the work is finished or a new picture is taken. */
    static void finish(Context c) {
        SharedPreferences s = ObPrefs.sp(c);
        String files = s.getString(FILES, null);
        if( files == null )
            return;
        boolean night = org.openbracket.core.FileNamer.isNight(s.getString(BASE, null));
        boolean keep = night ? ObPrefs.nightKeep(c) : ObPrefs.keepOriginals(c);
        boolean saved = s.getBoolean(SAVED, false);
        boolean all = OriginalsPolicy.deleteOriginals(keep, saved);
        // RAW files go once the picture is saved, unless they are to stay; the JPEG frames follow their own switch
        boolean raws = all || (saved && !ObPrefs.keepRaw(c));
        if( raws ) {
            for(String f : files.split("\n")) {
                if( f.isEmpty() )
                    continue;
                Uri u = Uri.parse(f);
                if( all || isRaw(c, u) )
                    CaptureStore.delete(c, u);
            }
        }
        s.edit().remove(BASE).remove(FILES).remove(SAVED).apply();
    }

    private static boolean isRaw(Context c, Uri u) {
        try {
            String type = c.getContentResolver().getType(u);
            return type != null && type.contains("dng");
        }
        catch(RuntimeException e) {
            return false;
        }
    }

    static List<Uri> files(Context c) {
        List<Uri> r = new ArrayList<>();
        String files = ObPrefs.sp(c).getString(FILES, null);
        if( files != null ) {
            for(String f : files.split("\n")) {
                if( !f.isEmpty() )
                    r.add(Uri.parse(f));
            }
        }
        return r;
    }
}
