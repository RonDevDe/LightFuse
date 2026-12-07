/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.app;

import org.openbracket.core.MergeRecipe;
import android.content.Context;
import android.content.SharedPreferences;

import org.openbracket.core.TileMath;

/** All settings of the app. */
public final class ObPrefs {
    private ObPrefs() { }

    public static final String MODE_HDR = "hdr", MODE_PHOTO = "photo", MODE_VIDEO = "video", MODE_NIGHT = "night";
    public static final String ORIGINALS_FOLDER = "Originale";
    public static final String DEFAULT_TILE_URL = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
    public static final String VOLUME_PRIMARY = "external_primary";

    static final String MODE = "ob_mode", DOUBLE_SHOT = "ob_double_shot", RAW = "ob_raw", ZONES = "ob_zones",
            KEEP_ORIGINALS = "ob_keep_originals", EDIT_AFTER = "ob_edit_after", METADATA_OFF = "ob_metadata_off",
            LOCATION = "ob_location", MAP_ENABLED = "ob_map_enabled", TILE_URL = "ob_tile_url", FOLDER = "ob_folder",
            VOLUME = "ob_volume", QUALITY = "ob_quality", SHUTTER_SOUND = "ob_shutter_sound", CAMERA = "ob_camera",
            FLASH = "ob_flash", TONEMAP = "ob_tonemap", SAVE_BASE = "ob_save_base";

    static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("openbracket", Context.MODE_PRIVATE);
    }

    static String mode(Context c) {
        String m = sp(c).getString(MODE, MODE_HDR);
        // twilight (the former night mode) is a test feature: switched off it falls back to photo
        return MODE_NIGHT.equals(m) && !twilight(c) ? MODE_PHOTO : m;
    }
    /** Developer option: the twilight mode (multi-frame with anchor points), off by default (0.5.5). */
    static final String TWILIGHT = "ob_dev_twilight";
    static boolean twilight(Context c) { return flag(c, TWILIGHT, false); }
    static void setTwilight(Context c, boolean on) {
        setFlag(c, TWILIGHT, on);
        if( !on && MODE_NIGHT.equals(sp(c).getString(MODE, MODE_HDR)) )
            setMode(c, MODE_PHOTO);
    }
    static void setMode(Context c, String m) { sp(c).edit().putString(MODE, m).apply(); }
    static boolean flag(Context c, String key, boolean def) { return sp(c).getBoolean(key, def); }
    static void setFlag(Context c, String key, boolean on) { sp(c).edit().putBoolean(key, on).apply(); }

    /** Series length 3, 5 or 7, 0 for Auto. Applies from the next picture on. */
    static int series(Context c) { return sp(c).getInt("ob_series", 3); }
    static void setSeries(Context c, int n) { sp(c).edit().putInt("ob_series", n).apply(); }

    static MergeRecipe options(Context c) {
        String s = sp(c).getString("ob_merge", null);
        return s == null ? MergeRecipe.hdrDefault() : stored(s);
    }

    /** Settings saved before 0.5.0 had 100 % as start strength; those become 70 %. */
    private static MergeRecipe stored(String s) {
        MergeRecipe r = MergeRecipe.parse(s);
        if( s != null && !s.contains("toneamount=") ) {
            if( r.superAmount == 100 )
                r.superAmount = MergeRecipe.DEFAULT_AMOUNT;
            if( r.lookAmount == 100 )
                r.lookAmount = MergeRecipe.DEFAULT_AMOUNT;
        }
        return r;
    }
    static void setOptions(Context c, MergeRecipe r) { sp(c).edit().putString("ob_merge", r.toString()).apply(); }

    /** Own recipes as name and recipe, in the order they were saved. */
    static java.util.LinkedHashMap<String, String> recipes(Context c) {
        java.util.LinkedHashMap<String, String> r = new java.util.LinkedHashMap<>();
        String all = sp(c).getString("ob_recipes", "");
        for(String line : all.split("\n")) {
            int at = line.indexOf('\t');
            if( at > 0 )
                r.put(line.substring(0, at), line.substring(at+1));
        }
        return r;
    }

    private static void storeRecipes(Context c, java.util.Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for(java.util.Map.Entry<String, String> e : m.entrySet())
            b.append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        sp(c).edit().putString("ob_recipes", b.toString()).apply();
    }

    static void saveRecipe(Context c, String name, MergeRecipe r) {
        java.util.LinkedHashMap<String, String> m = recipes(c);
        m.put(name.replace('\t', ' ').replace('\n', ' ').trim(), r.toString());
        storeRecipes(c, m);
    }

    static void deleteRecipe(Context c, String name) {
        java.util.LinkedHashMap<String, String> m = recipes(c);
        m.remove(name);
        storeRecipes(c, m);
    }

    // night mode
    /** Exposure steps and frames per step of a night series, 5 by 3 unless changed. */
    static int nightStages(Context c) { return sp(c).getInt("ob_night_stages", 5); }
    static int nightPerStage(Context c) { return sp(c).getInt("ob_night_per_stage", 3); }
    static int nightFrames(Context c) { int[] s = nightShape(c); return s[0]*s[1]; }
    /** RAW for night series: on unless switched off; up to NIGHT_RAW_MAX frames. */
    static boolean nightRaw(Context c) { return !org.openbracket.core.RawPlan.JPEG.equals(nightRawMode(c)); }
    /**
     * RAW of a night series: mix (JPEG for all, RAW for 3 steps), jpeg or raw (at most 5 frames).
     * Who had switched the old RAW switch off gets JPEG only.
     */
    static String nightRawMode(Context c) {
        SharedPreferences s = sp(c);
        if( s.contains("ob_raw_mode") )
            return org.openbracket.core.RawPlan.normalise(s.getString("ob_raw_mode", null));
        return s.getBoolean("ob_night_raw", true) ? org.openbracket.core.RawPlan.MIX : org.openbracket.core.RawPlan.JPEG;
    }
    static void setNightRawMode(Context c, String mode) { sp(c).edit().putString("ob_raw_mode", org.openbracket.core.RawPlan.normalise(mode)).apply(); }
    /** RAW files stay after saving; off: they go once the picture is saved, even when the JPEG frames stay. */
    static boolean keepRaw(Context c) { return flag(c, "ob_keep_raw", false); }
    /** Steps and frames per step of a night series as taken, after the RAW limit. */
    static int[] nightShape(Context c) { return org.openbracket.core.RawPlan.nightShape(nightStages(c), nightPerStage(c), nightRawMode(c)); }
    static final int NIGHT_RAW_MAX = 21;
    /** Longest single exposure in milliseconds, handheld and when the phone lies still. */
    static int nightHandMs(Context c) { return sp(c).getInt("ob_night_hand", 250); }
    static int nightStillMs(Context c) { return sp(c).getInt("ob_night_still", 1000); }
    static boolean nightWait(Context c) { return flag(c, "ob_night_wait", true); }
    static boolean nightKeep(Context c) { return flag(c, "ob_night_keep", false); }
    /** The automatic choice runs by itself when a night series is opened. */
    static boolean nightAuto(Context c) { return flag(c, "ob_night_auto", true); }
    static void setInt(Context c, String key, int v) { sp(c).edit().putInt(key, v).apply(); }
    static MergeRecipe nightOptions(Context c) {
        String s = sp(c).getString("ob_night_merge", null);
        if( s == null )
            return MergeRecipe.night();
        MergeRecipe r = stored(s);
        if( !s.contains("toneamount=") )
            r.raw = true; // from 0.5.0 on night series use RAW by default
        return r;
    }
    static void setNightOptions(Context c, MergeRecipe r) { sp(c).edit().putString("ob_night_merge", r.toString()).apply(); }

    static String namePattern(Context c) { return sp(c).getString("ob_name_pattern", org.openbracket.core.FileNamer.DEFAULT); }
    static void setNamePattern(Context c, String p) { sp(c).edit().putString("ob_name_pattern", p).apply(); }

    /** Gallery source: 0 own folder, 1 DCIM, 2 Pictures, 3 everything. */
    static int galleryScope(Context c) { return sp(c).getInt("ob_gallery_scope", 0); }

    static boolean doubleShot(Context c) { return flag(c, DOUBLE_SHOT, false); }
    static boolean raw(Context c) { return flag(c, RAW, false); }
    static boolean zones(Context c) { return flag(c, ZONES, true); }
    static boolean keepOriginals(Context c) { return flag(c, KEEP_ORIGINALS, true); }
    static boolean editAfter(Context c) { return flag(c, EDIT_AFTER, true); }
    static boolean saveBase(Context c) { return flag(c, SAVE_BASE, true); }
    static boolean shutterSound(Context c) { return flag(c, SHUTTER_SOUND, true); }
    static boolean location(Context c) { return flag(c, LOCATION, false) && !metadataOff(c); }
    static boolean metadataOff(Context c) { return flag(c, METADATA_OFF, false); }
    static boolean mapEnabled(Context c) { return flag(c, MAP_ENABLED, false); }
    static void setMapEnabled(Context c, boolean on) { setFlag(c, MAP_ENABLED, on); }

    static String tileUrl(Context c) {
        String t = sp(c).getString(TILE_URL, DEFAULT_TILE_URL);
        return TileMath.isValidTemplate(t) ? t : DEFAULT_TILE_URL;
    }

    static int quality(Context c) { return sp(c).getInt(QUALITY, 95); }
    static String volume(Context c) { return sp(c).getString(VOLUME, VOLUME_PRIMARY); }

    static String folder(Context c) {
        String f = sp(c).getString(FOLDER, "LightFuse");
        f = f == null ? "" : f.replaceAll("[^\\p{L}\\p{N} ._-]", "").trim();
        return f.isEmpty() ? "LightFuse" : f;
    }

    /** Folder of finished pictures, relative to the volume. */
    static String relativeMain(Context c) { return "DCIM/" + folder(c) + "/"; }
    static String relativeOriginals(Context c) { return relativeMain(c) + ORIGINALS_FOLDER + "/"; }

    /** Camera in use as "index:physical id"; the physical id may be empty. */
    static String camera(Context c) { return sp(c).getString(CAMERA, "0:"); }
    static void setCamera(Context c, String key) { sp(c).edit().putString(CAMERA, key).apply(); }

    private static String cameraKey(String key, String what) { return "ob_cam_" + what + "_" + key; }
    static boolean cameraShown(Context c, String key, boolean def) { return flag(c, cameraKey(key, "on"), def); }
    static void setCameraShown(Context c, String key, boolean on) { setFlag(c, cameraKey(key, "on"), on); }
    static String cameraName(Context c, String key) { return sp(c).getString(cameraKey(key, "name"), null); }
    static void setCameraName(Context c, String key, String name) {
        sp(c).edit().putString(cameraKey(key, "name"), name == null || name.trim().isEmpty() ? null : name.trim()).apply();
    }
    /** Photo size as "width height", or null for automatic. */
    static String cameraResolution(Context c, String key) { return sp(c).getString(cameraKey(key, "res"), null); }
    static void setCameraResolution(Context c, String key, String size) { sp(c).edit().putString(cameraKey(key, "res"), size).apply(); }

    static float zone(Context c, int zone, int axis, float def) { return sp(c).getFloat("ob_zone_" + zone + "_" + axis, def); }
    static void setZone(Context c, int zone, float x, float y) {
        sp(c).edit().putFloat("ob_zone_" + zone + "_0", x).putFloat("ob_zone_" + zone + "_1", y).apply();
    }
}
