/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.Locale;

/** Parsing, checking and formatting of manually entered coordinates. */
public final class GeoCoord {
    private GeoCoord() { }

    public static boolean isValid(double lat, double lon) {
        return !Double.isNaN(lat) && !Double.isNaN(lon) && lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180;
    }

    /** Accepts "54.08, 12.13", "54,08 12,13", "54.08;12.13". Returns {lat, lon} or null. */
    public static double[] parse(String text) {
        if( text == null )
            return null;
        String t = text.trim();
        if( t.isEmpty() )
            return null;
        String[] parts;
        if( t.indexOf(';') >= 0 )
            parts = t.split("\\s*;\\s*");
        else if( t.matches(".*\\s.*") )
            parts = t.replaceAll(",\\s+", " ").split("\\s+");
        else
            parts = t.split(",");
        if( parts.length != 2 )
            return null;
        try {
            double lat = Double.parseDouble(parts[0].replace(',', '.'));
            double lon = Double.parseDouble(parts[1].replace(',', '.'));
            return isValid(lat, lon) ? new double[]{lat, lon} : null;
        }
        catch(NumberFormatException e) {
            return null;
        }
    }

    public static String format(double lat, double lon) {
        return String.format(Locale.ROOT, "%.5f, %.5f", lat, lon);
    }
}
