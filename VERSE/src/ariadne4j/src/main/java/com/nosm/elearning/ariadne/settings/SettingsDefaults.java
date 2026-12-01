package com.nosm.elearning.ariadne.settings;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The v1 default settings, in a stable order. The twelve controller keys carry
 * the values compiled into {@code controller.lsl} today; the five render keys
 * are slice 1 additions whose defaults keep the 67 character text contract until
 * the renderer ships.
 */
public final class SettingsDefaults {

    private SettingsDefaults() {
    }

    public static Map<String, String> values() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("gShowNodeLabel", "FALSE");
        m.put("gShowHUD", "TRUE");
        m.put("gShowObjects", "TRUE");
        m.put("gShowSession", "TRUE");
        m.put("gQuickOption", "FALSE");
        m.put("gQuickStart", "FALSE");
        m.put("gPIVOTEChannel", "687686");
        m.put("gMediaCh", "-63342");
        m.put("gMediaFace", "0");
        m.put("gMediaLink", "LINK_THIS");
        m.put("maxOptions", "9");
        m.put("sessionTtlMinutes", "60");
        m.put("textImageMode", "off");
        m.put("textImageWidth", "1024");
        m.put("textImageScale", "medium");
        m.put("textImageSeconds", "6");
        m.put("mediaBaseUrl", "");
        m.put("oarMaxMb", "80");
        return m;
    }
}
