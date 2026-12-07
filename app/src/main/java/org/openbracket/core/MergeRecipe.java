/* LightFuse - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.Locale;

/** Everything that decides how a series becomes a picture. Stored as text. */
public final class MergeRecipe {
    public boolean ownMerger, reduceGhosts, raw, calmLights, removeSpots;
    /** Noise reduction in dark areas, see NightDenoise. On unless switched off. */
    public boolean denoise = true;
    /** Night: start the alignment from the shifts the control points measured. On unless switched off. */
    public boolean useTracking = true;
    /**
     * Shifts measured by the control points for the chosen frames, x and y as share of the
     * picture width, NaN where unknown. Set for one merge, not saved.
     */
    public transient float[] tracked;
    /** Set while merging DNG files: colour, contrast and sharpening the camera would add to a JPEG. */
    public transient boolean rawLook;
    /** Night: every frame checked pixel by pixel against the reference (Robust). Set for one merge. */
    public transient boolean robust;
    public int tone; // ToneOps
    public int superTone; // 0, SuperHdr.OPEN or SuperHdr.DEEP
    /** Start strength of every filter, so results stay natural and can be pushed later. */
    public static final int DEFAULT_AMOUNT = 70;
    public int superAmount = DEFAULT_AMOUNT; // percent
    public String look = ""; // id in LookCatalog, empty for none
    public int lookAmount = DEFAULT_AMOUNT; // percent
    public int toneAmount = DEFAULT_AMOUNT; // percent, for the local tone methods
    public int[] sliders = {100, 100, 100, 100}; // warmth, contrast, saturation, brightness

    public MergeRecipe copy() {
        MergeRecipe r = parse(toString());
        r.tracked = tracked;
        r.rawLook = rawLook;
        r.robust = robust;
        return r;
    }

    @Override public String toString() {
        return String.format(Locale.ROOT, "own=%d;ghost=%d;raw=%d;lights=%d;spots=%d;denoise=%d;track=%d;tone=%d;super=%d;amount=%d;look=%s;lookamount=%d;toneamount=%d;sliders=%d,%d,%d,%d",
                ownMerger ? 1 : 0, reduceGhosts ? 1 : 0, raw ? 1 : 0, calmLights ? 1 : 0, removeSpots ? 1 : 0, denoise ? 1 : 0, useTracking ? 1 : 0, tone, superTone, superAmount, look, lookAmount, toneAmount, sliders[0], sliders[1], sliders[2], sliders[3]);
    }

    private static int number(String v, int fallback, int min, int max) {
        try {
            return Math.max(min, Math.min(max, Integer.parseInt(v.trim())));
        }
        catch(NumberFormatException e) {
            return fallback;
        }
    }

    /** Unknown or broken parts keep their default, so an old recipe never fails. */
    public static MergeRecipe parse(String text) {
        MergeRecipe r = new MergeRecipe();
        if( text == null )
            return r;
        for(String part : text.split(";")) {
            int at = part.indexOf('=');
            if( at < 0 )
                continue;
            String v = part.substring(at+1);
            switch( part.substring(0, at) ) {
                case "own": r.ownMerger = number(v, 0, 0, 1) == 1; break;
                case "ghost": r.reduceGhosts = number(v, 0, 0, 1) == 1; break;
                case "raw": r.raw = number(v, 0, 0, 1) == 1; break;
                case "lights": r.calmLights = number(v, 0, 0, 1) == 1; break;
                case "spots": r.removeSpots = number(v, 0, 0, 1) == 1; break;
                case "denoise": r.denoise = number(v, 1, 0, 1) == 1; break;
                case "track": r.useTracking = number(v, 1, 0, 1) == 1; break;
                case "tone": r.tone = number(v, 0, 0, ToneOps.COUNT-1); break;
                case "super": r.superTone = number(v, 0, 0, SuperHdr.DEEP); break;
                case "amount": r.superAmount = number(v, DEFAULT_AMOUNT, 0, 100); break;
                case "look": r.look = v; break;
                case "lookamount": r.lookAmount = number(v, DEFAULT_AMOUNT, 0, 100); break;
                case "toneamount": r.toneAmount = number(v, DEFAULT_AMOUNT, 0, 100); break;
                case "sliders": {
                    String[] s = v.split(",");
                    for(int i=0;i<s.length && i<4;i++)
                        r.sliders[i] = number(s[i], 100, 0, 200);
                    break;
                }
                default: break;
            }
        }
        return r;
    }

    private static MergeRecipe preset(int tone, int superTone) {
        MergeRecipe r = new MergeRecipe();
        r.ownMerger = true;
        r.reduceGhosts = true;
        r.tone = tone;
        r.superTone = superTone;
        return r;
    }

    /** Built-in recipes, names come from the resources. */
    public static MergeRecipe[] builtIn() {
        return new MergeRecipe[]{preset(ToneOps.NATURAL, 0), preset(ToneOps.DETAIL, 0), preset(ToneOps.NATURAL, SuperHdr.OPEN), preset(ToneOps.DETAIL, SuperHdr.DEEP),
                preset(ToneOps.SHADOWS, 0), night()};
    }

    /**
     * Start values for HDR when nothing is saved yet: own merger, Clear at 70 %. More local
     * contrast than Natural, closer to the look of the phone's own HDR (0.5.2).
     */
    public static MergeRecipe hdrDefault() {
        return preset(ToneOps.CLEAR, 0);
    }

    /** Start values for a night series: lights from the dark frames, the Night tone. */
    public static MergeRecipe night() {
        MergeRecipe r = preset(ToneOps.NIGHT, 0);
        r.calmLights = true;
        r.raw = true; // uses the DNG files when the series has them, otherwise the JPEGs
        return r;
    }
}
