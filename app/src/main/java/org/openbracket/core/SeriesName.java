/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Understands the file names of a series: IMG_x_0.jpg, IMG_x_0.dng, IMG_x_HDR.jpg, IMG_x_HDR_V1.jpg */
public final class SeriesName {
    public enum Kind { ORIGINAL, RESULT, VARIANT, SINGLE }

    public final String base;
    public final Kind kind;

    private SeriesName(String base, Kind kind) { this.base = base; this.kind = kind; }

    private static final Pattern VARIANT = Pattern.compile("^(.+?)(_HDR|_DRO|_NR)?_V[0-9]+$");
    private static final Pattern RESULT = Pattern.compile("^(.+?)(_HDR|_DRO|_NR)$");
    private static final Pattern ORIGINAL = Pattern.compile("^(.+)_([0-9]{1,2})$");

    public static SeriesName parse(String file) {
        int dot = file.lastIndexOf('.');
        String n = dot > 0 ? file.substring(0, dot) : file;
        Matcher m = VARIANT.matcher(n);
        if( m.matches() )
            return new SeriesName(m.group(1), Kind.VARIANT);
        m = RESULT.matcher(n);
        if( m.matches() )
            return new SeriesName(m.group(1), Kind.RESULT);
        m = ORIGINAL.matcher(n);
        if( m.matches() )
            return new SeriesName(m.group(1), Kind.ORIGINAL);
        return new SeriesName(n, Kind.SINGLE);
    }

    /** New file name for a variant, keeping the series name. */
    public static String variantName(String sourceFile, long stamp) {
        int dot = sourceFile.lastIndexOf('.');
        String n = dot > 0 ? sourceFile.substring(0, dot) : sourceFile;
        Matcher m = VARIANT.matcher(n);
        if( m.matches() )
            n = m.group(1) + (m.group(2) == null ? "" : m.group(2));
        return n + "_V" + stamp + ".jpg";
    }
}
