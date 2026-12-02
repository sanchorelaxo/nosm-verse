package com.nosm.elearning.ariadne.authoring;

/**
 * One ordered Ariadne asset hanging off a node: the child element the runtime
 * emits inside {@code <assets>}. An asset is an element of a node, never an
 * attribute, and the order the author lists assets in is the order the
 * controller dispatches them.
 *
 * <p>{@code id} is an integer unique inside its map and is never reused, even
 * after a delete. {@code type} is one of the SL or VPD kinds; an {@code SL*} type
 * carries a {@code target} (the in-world object it acts on), a {@code VPD*} type
 * needs none and is stored with a null target. A {@code VPDImage} {@code value}
 * is a full parcel media URL stored verbatim. A {@code Scene} asset carries a
 * {@code displace} flag: when true the region is cleared before its OAR loads
 * (a holodeck swap); when false it merges onto whatever is already rezzed.
 */
public record NodeAsset(int id, int nodeId, String type, String name, String value,
                        String target, int order, boolean displace) {
}
