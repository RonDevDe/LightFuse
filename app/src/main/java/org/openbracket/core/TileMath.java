/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Web Mercator tile maths and the caching rule of the OpenStreetMap tile usage policy. */
public final class TileMath {
    private TileMath() { }

    public static final double MAX_LAT = 85.05112878;
    public static final long MIN_CACHE_MS = 7L*24*3600*1000;
    public static final int MAX_ZOOM = 19;
    private static final Pattern MAX_AGE = Pattern.compile("max-age\\s*=\\s*([0-9]+)");

    public static double lonToX(double lon) {
        return (lon+180.0)/360.0;
    }

    public static double latToY(double lat) {
        double l = Math.toRadians(Math.max(-MAX_LAT, Math.min(MAX_LAT, lat)));
        return (1.0 - Math.log(Math.tan(l)+1.0/Math.cos(l))/Math.PI)/2.0;
    }

    public static double xToLon(double x) {
        return x*360.0-180.0;
    }

    public static double yToLat(double y) {
        return Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1.0-2.0*y))));
    }

    public static int wrap(int tile, int zoom) {
        int n = 1<<zoom;
        int r = tile % n;
        return r < 0 ? r+n : r;
    }

    public static String tileUrl(String template, int z, int x, int y) {
        return template.replace("{z}", String.valueOf(z)).replace("{x}", String.valueOf(x)).replace("{y}", String.valueOf(y));
    }

    public static boolean isValidTemplate(String t) {
        return t != null && t.toLowerCase(Locale.ROOT).startsWith("https://") && t.contains("{z}") && t.contains("{x}") && t.contains("{y}");
    }

    /** Expiry time: what the server says, but never below seven days. */
    public static long expiry(String cacheControl, long expiresHeader, long now) {
        long t = 0;
        if( cacheControl != null ) {
            Matcher m = MAX_AGE.matcher(cacheControl);
            if( m.find() ) {
                try {
                    t = now + Long.parseLong(m.group(1))*1000L;
                }
                catch(NumberFormatException ignored) { }
            }
        }
        if( t == 0 && expiresHeader > 0 )
            t = expiresHeader;
        return Math.max(t, now+MIN_CACHE_MS);
    }
}
