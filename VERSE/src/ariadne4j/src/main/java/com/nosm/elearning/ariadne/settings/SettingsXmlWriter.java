package com.nosm.elearning.ariadne.settings;

import org.springframework.stereotype.Component;

/**
 * Renders the settings document the page and the in-world controller read. Only
 * the seventeen whitelist keys are ever emitted, so stored extras and secrets
 * cannot escape. {@code textBudget} is deliberately absent: the controller
 * compiles that number in, so a value in the document could only disagree.
 */
@Component
public class SettingsXmlWriter {

    public String toXml(InstanceSettings settings) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<settings>\n");
        for (String key : SettingsDefaults.values().keySet()) {
            String value = settings.value(key);
            sb.append("  <setting name=\"").append(escape(key))
              .append("\" value=\"").append(escape(value == null ? "" : value))
              .append("\" />\n");
        }
        sb.append("</settings>");
        return sb.toString();
    }

    public static String escape(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("&", "&amp;")
                  .replace("<", "&lt;")
                  .replace(">", "&gt;")
                  .replace("\"", "&quot;")
                  .replace("'", "&apos;");
    }
}
