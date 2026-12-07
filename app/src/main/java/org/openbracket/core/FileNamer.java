/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Builds the series name from a pattern such as IMG_{Datum}_{Zeit}. The series parts (_0, _HDR,
 * _V…) are added later and must stay recognisable, so the result never ends in _ and 1 or 2 digits.
 */
public final class FileNamer {
    private FileNamer() { }

    public static final String DEFAULT = "IMG_{Datum}_{Zeit}";
    /** Mark of a twilight series (0.5.5), always added, so its single frames can be found later. */
    public static final String TWILIGHT = "_TWILIGHT";
    /** Mark of the same series up to 0.5.4, when the mode was called night; still recognised. */
    public static final String NIGHT = "_NIGHT";

    public static String name(String pattern, Date when, String mode, String camera) {
        String p = pattern == null || pattern.trim().isEmpty() ? DEFAULT : pattern.trim();
        String n = p.replace("{Datum}", new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(when))
                .replace("{Zeit}", new SimpleDateFormat("HHmmss", Locale.ROOT).format(when))
                .replace("{Modus}", mode == null ? "" : mode)
                .replace("{Kamera}", camera == null ? "" : camera);
        n = n.replaceAll("[^A-Za-z0-9_\\-]", "-").replaceAll("_+$", "");
        if( n.isEmpty() )
            n = "IMG";
        if( n.matches(".*_[0-9]{1,2}$") )
            n = n + "x";
        if( n.matches(".*_V[0-9]+$") || n.matches(".*_(HDR|DRO|NR|NIGHT|TWILIGHT)$") )
            n = n + "x";
        return n;
    }

    public static boolean isNight(String base) {
        return base != null && (base.endsWith(TWILIGHT) || base.endsWith(NIGHT));
    }
}
