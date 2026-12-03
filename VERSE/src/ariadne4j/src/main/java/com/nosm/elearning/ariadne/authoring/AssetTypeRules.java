package com.nosm.elearning.ariadne.authoring;

import java.util.List;

/**
 * The one rule that decides what an asset type is.
 *
 * <p>The asset corpus is the source of truth: every type is a folder under the
 * assets directory whose name carries the {@code SL} or {@code VPD} prefix
 * (the operator's convention, which also drops {@code OARS}, {@code IARS},
 * {@code _inbox} and loose files with no exclusion list to maintain). Three
 * types have no folder and live only at runtime, so the rule names them
 * explicitly: {@code VPDText} (text an author types), {@code Scene} (an OAR)
 * and {@code Bundle} (an IAR).
 *
 * <p>Everyone consults this class: {@link AssetLibrary} applies it to the
 * corpus when it scans, and the map stores apply it to a submitted type. The
 * stores deliberately accept the rule rather than a scan, because the rule is a
 * superset of any scan: a type the picker offers is never refused.
 */
public final class AssetTypeRules {

    public static final String SCENE = "Scene";
    public static final String BUNDLE = "Bundle";
    public static final String VPD_TEXT = "VPDText";

    /** The folder-less types, in the order the editor lists them. */
    public static final List<String> FOLDERLESS = List.of(VPD_TEXT, SCENE, BUNDLE);

    private static final String SL = "SL";
    private static final String VPD = "VPD";
    private static final String VPD_IMAGE = "VPDImage";
    private static final String VPD_MEDIA = "VPDMedia";

    private AssetTypeRules() {
    }

    /** True for a corpus folder name: {@code SL<something>} or {@code VPD<something>}. */
    public static boolean isFolderType(String name) {
        return name != null && !FOLDERLESS.contains(name)
                && (prefixed(name, SL) || prefixed(name, VPD));
    }

    /** True for anything the authoring API accepts: a folder type or the folder-less three. */
    public static boolean isAssetType(String type) {
        return isFolderType(type) || (type != null && FOLDERLESS.contains(type));
    }

    /** SL kinds address an avatar or an object; VPD, Scene and Bundle do not. */
    public static boolean needsTarget(String type) {
        return isFolderType(type) && !prefixed(type, VPD);
    }

    /** The parcel screen takes image or video, never both. */
    public static boolean isScreenType(String type) {
        return VPD_IMAGE.equals(type) || VPD_MEDIA.equals(type);
    }

    public static String familyOf(String type) {
        if (SCENE.equals(type)) {
            return "scene";
        }
        if (BUNDLE.equals(type)) {
            return "bundle";
        }
        return prefixed(type, VPD) ? "VPD" : "SL";
    }

    /** The refusal message names the rule, so it can never go stale. */
    public static String validTypes() {
        return "the SL* and VPD* library folders, plus VPDText, Scene and Bundle";
    }

    /** A prefix with nothing after it is a truncated name, not a type. */
    private static boolean prefixed(String name, String prefix) {
        return name != null && name.length() > prefix.length() && name.startsWith(prefix);
    }
}
