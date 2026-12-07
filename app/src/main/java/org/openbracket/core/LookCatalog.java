/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Built-in looks. Colour matrices, plus the two SuperHDR looks that need the pixels (see SuperHdr). */
public final class LookCatalog {
    private LookCatalog() { }

    public static final class Look {
        public final String id;
        public final int category;
        public final String recipe;
        public final int tint; // -1 for none
        public final int tone; // 0 for a pure colour matrix, otherwise SuperHdr.OPEN or SuperHdr.DEEP
        Look(String id, int category, String recipe, int tint) {
            this(id, category, recipe, tint, 0);
        }
        Look(String id, int category, String recipe, int tint, int tone) {
            this.id = id; this.category = category; this.recipe = recipe; this.tint = tint; this.tone = tone;
        }
    }

    public static final int N_CATEGORIES = 8;
    private static final List<Look> LOOKS;
    private static final Pattern OP = Pattern.compile("([a-z-]+)\\(\\s*(-?[0-9.]+)(deg)?\\s*\\)");

    static {
        List<Look> l = new ArrayList<>();
        l.add(new Look("n1",0,"contrast(1.14) saturate(1.05)",-1));
        l.add(new Look("n2",0,"contrast(1.08) brightness(1.04)",-1));
        l.add(new Look("n3",0,"contrast(.94) brightness(1.08)",0xFFE0B8));
        l.add(new Look("f1",1,"saturate(1.55) contrast(1.1)",-1));
        l.add(new Look("f2",1,"saturate(1.3) contrast(1.24)",-1));
        l.add(new Look("f3",1,"saturate(1.1)",0x3F86FF));
        l.add(new Look("l1",2,"saturate(1.35) contrast(1.08)",0xFF7A1A));
        l.add(new Look("l2",2,"saturate(1.25) hue-rotate(14deg)",0x7CC24A));
        l.add(new Look("l3",2,"contrast(.82) brightness(1.12) saturate(.8)",0xCFE0F2));
        l.add(new Look("m1",3,"grayscale(1) contrast(1.05)",-1));
        l.add(new Look("m2",3,"grayscale(1) contrast(1.4)",-1));
        l.add(new Look("m3",3,"sepia(.95) contrast(1.1) saturate(1.4)",0xB4622D));
        l.add(new Look("m4",3,"grayscale(1) contrast(1.1)",0x2C6AD6));
        l.add(new Look("t1",4,"brightness(1.2) contrast(1.28) saturate(1.2)",-1));
        l.add(new Look("t2",4,"contrast(1.06)",-1));
        l.add(new Look("t3",4,"saturate(1.3) contrast(1.12)",0xFFB24A));
        l.add(new Look("k1",5,"contrast(1.45) saturate(1.2)",-1));
        l.add(new Look("k2",5,"contrast(1.2) saturate(1.5) brightness(1.05)",0xFFCC66));
        l.add(new Look("k3",5,"contrast(1.2) hue-rotate(-14deg) saturate(1.3)",0x00A6A6));
        l.add(new Look("e1",6,"contrast(1.1) saturate(.92) sepia(.14)",0xFFB366));
        l.add(new Look("e2",6,"contrast(1.16) saturate(.86)",0x2E7D86));
        l.add(new Look("e3",6,"contrast(.86) brightness(1.08) saturate(.7)",0xE8D2AE));
        l.add(new Look("e4",6,"contrast(1.28) saturate(1.3)",-1));
        l.add(new Look("s1",7,"",-1,SuperHdr.OPEN));
        l.add(new Look("s2",7,"",-1,SuperHdr.DEEP));
        LOOKS = Collections.unmodifiableList(l);
    }

    public static List<Look> all() { return LOOKS; }

    public static List<Look> inCategory(int category) {
        List<Look> r = new ArrayList<>();
        for(Look l : LOOKS)
            if( l.category == category )
                r.add(l);
        return r;
    }

    public static Look byId(String id) {
        for(Look l : LOOKS)
            if( l.id.equals(id) )
                return l;
        return null;
    }

    public static float[] matrix(Look look) {
        float[] m = ColorAdjust.identity();
        Matcher x = OP.matcher(look.recipe);
        while( x.find() ) {
            float v = Float.parseFloat(x.group(2));
            float[] op;
            switch( x.group(1) ) {
                case "contrast": op = ColorAdjust.contrast(v); break;
                case "saturate": op = ColorAdjust.saturation(v); break;
                case "brightness": op = ColorAdjust.brightness(v); break;
                case "grayscale": op = ColorAdjust.grayscale(v); break;
                case "sepia": op = ColorAdjust.sepia(v); break;
                case "hue-rotate": op = ColorAdjust.hueRotate(v); break;
                default: throw new IllegalArgumentException("unknown operation " + x.group(1));
            }
            m = ColorAdjust.concat(m, op);
        }
        if( look.tint != -1 )
            m = ColorAdjust.concat(m, ColorAdjust.tint(look.tint, 0.8f));
        return m;
    }
}
