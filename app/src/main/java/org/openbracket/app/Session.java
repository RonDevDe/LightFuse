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
        if( OriginalsPolicy.deleteOriginals(keep, s.getBoolean(SAVED, false)) ) {
            for(String f : files.split("\n")) {
                if( !f.isEmpty() )
                    CaptureStore.delete(c, Uri.parse(f));
            }
        }
        s.edit().remove(BASE).remove(FILES).remove(SAVED).apply();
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
