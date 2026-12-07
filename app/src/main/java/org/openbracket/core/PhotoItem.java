/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** One gallery entry plus the sorting and filtering rules. */
public final class PhotoItem {
    public enum Sort { NEWEST, OLDEST, NAME, PLACE }

    public long id;
    public String name = "";
    public long date;
    public long size;
    public String mime = "";
    public String bucket = "";
    public boolean favorite;
    public double lat = Double.NaN, lon = Double.NaN;
    public boolean manual;
    public String place;
    public final List<String> tags = new ArrayList<>();

    public boolean hasLocation() {
        return GeoCoord.isValid(lat, lon);
    }

    /** Grouping key for sorting by place: the name if given, otherwise a cell of about 11 km. */
    public String placeKey() {
        if( place != null && !place.isEmpty() )
            return "a:" + place.toLowerCase(Locale.ROOT);
        if( hasLocation() )
            return String.format(Locale.ROOT, "b:%07.1f:%07.1f", lat+90, lon+180);
        return "z:";
    }

    public static String normalizeTag(String tag) {
        if( tag == null )
            return "";
        String t = tag.trim().replaceAll("\\s+", " ");
        return t.length() > 40 ? t.substring(0, 40).trim() : t;
    }

    public static void sort(List<PhotoItem> items, Sort sort) {
        final Comparator<PhotoItem> newest = new Comparator<PhotoItem>() {
            @Override public int compare(PhotoItem a, PhotoItem b) {
                int c = Long.compare(b.date, a.date);
                return c != 0 ? c : Long.compare(b.id, a.id);
            }
        };
        switch( sort ) {
            case NEWEST:
                Collections.sort(items, newest);
                break;
            case OLDEST:
                Collections.sort(items, Collections.reverseOrder(newest));
                break;
            case NAME:
                Collections.sort(items, new Comparator<PhotoItem>() {
                    @Override public int compare(PhotoItem a, PhotoItem b) {
                        return a.name.compareToIgnoreCase(b.name);
                    }
                });
                break;
            case PLACE:
                Collections.sort(items, new Comparator<PhotoItem>() {
                    @Override public int compare(PhotoItem a, PhotoItem b) {
                        int c = a.placeKey().compareTo(b.placeKey());
                        return c != 0 ? c : newest.compare(a, b);
                    }
                });
                break;
        }
    }

    /** Hides the frames of a series when its merged result exists. */
    public static List<PhotoItem> hideSeriesOriginals(List<PhotoItem> items) {
        java.util.Set<String> merged = new java.util.HashSet<>();
        for(PhotoItem p : items) {
            if( SeriesName.parse(p.name).kind == SeriesName.Kind.RESULT )
                merged.add(SeriesName.parse(p.name).base);
        }
        List<PhotoItem> r = new ArrayList<>();
        for(PhotoItem p : items) {
            SeriesName s = SeriesName.parse(p.name);
            if( s.kind == SeriesName.Kind.ORIGINAL && merged.contains(s.base) )
                continue;
            r.add(p);
        }
        return r;
    }

    /** One entry per series, for the overview of the originals folder. */
    public static List<PhotoItem> onePerSeries(List<PhotoItem> items) {
        java.util.Map<String,PhotoItem> first = new java.util.LinkedHashMap<>();
        for(PhotoItem p : items) {
            if( !p.mime.equals("image/jpeg") )
                continue;
            String base = SeriesName.parse(p.name).base;
            PhotoItem known = first.get(base);
            if( known == null || p.name.compareTo(known.name) < 0 )
                first.put(base, p);
        }
        return new ArrayList<>(first.values());
    }

    public SeriesName.Kind kind() {
        return SeriesName.parse(name).kind;
    }

    /** One picture per shot for the map: finished pictures only, without the frames of a series. */
    public static List<PhotoItem> forMap(List<PhotoItem> items, String originalsFolder) {
        java.util.Map<String,PhotoItem> best = new java.util.LinkedHashMap<>();
        for(PhotoItem p : items) {
            if( !p.hasLocation() || originalsFolder.equals(p.bucket) || p.kind() == SeriesName.Kind.ORIGINAL )
                continue;
            String base = SeriesName.parse(p.name).base;
            PhotoItem known = best.get(base);
            if( known == null || (known.kind() == SeriesName.Kind.VARIANT && p.kind() != SeriesName.Kind.VARIANT) )
                best.put(base, p);
        }
        return new ArrayList<>(best.values());
    }
}
