/* OpenBracket - GPLv3 or later, see gpl-3.0.txt */
package org.openbracket.core;

/** When originals may be removed. */
public final class OriginalsPolicy {
    private OriginalsPolicy() { }

    /** Only when the user does not want them and a finished picture exists, so nothing is lost. */
    public static boolean deleteOriginals(boolean keepOriginals, boolean resultSaved) {
        return !keepOriginals && resultSaved;
    }
}
