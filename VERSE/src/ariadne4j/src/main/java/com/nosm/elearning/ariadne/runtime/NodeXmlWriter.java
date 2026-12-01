package com.nosm.elearning.ariadne.runtime;

import org.springframework.stereotype.Component;

import com.nosm.elearning.ariadne.render.RichText;

/**
 * Renders the flat, attribute-driven XML dialect that the in-world
 * {@code controller.lsl} parses. One writer, one contract; every value passes
 * through {@link #escape(String)} so markup is echoed, never re-interpreted.
 */
@Component
public class NodeXmlWriter {

    public String toXml(NodeView view, String sessionId, int maxOptions) {
        return toXml(view, sessionId, maxOptions, TextImage.none());
    }

    public String toXml(NodeView view, String sessionId, int maxOptions, TextImage textImage) {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<node id=\"").append(view.nodeId())
          .append("\" label=\"").append(attr(view.label()))
          .append("\" terminal=\"").append(view.terminal())
          .append("\">\n");
        sb.append("  <session id=\"").append(attr(sessionId)).append("\" type=\"OL\" />\n");
        sb.append("  <title>").append(escape(view.title())).append("</title>\n");
        sb.append("  <content>").append(escape(view.content())).append("</content>\n");
        sb.append("  <contentText>").append(escape(RichText.plain(view.content())))
          .append("</contentText>\n");
        if (textImage != null && textImage.present()) {
            sb.append("  <textImage src=\"").append(attr(textImage.src()))
              .append("\" seconds=\"").append(textImage.seconds())
              .append("\" />\n");
        }
        sb.append("  <links count=\"").append(view.links().size())
          .append("\" max=\"").append(maxOptions).append("\">\n");
        int number = 1;
        for (OptionLink link : view.links()) {
            sb.append("    <link number=\"").append(number++)
              .append("\" id=\"").append(link.id())
              .append("\" ref=\"").append(link.targetRef())
              .append("\" label=\"").append(attr(link.label()))
              .append("\" />\n");
        }
        sb.append("  </links>\n");
        sb.append("  <assets>\n");
        for (AriadneAsset asset : view.assets()) {
            sb.append("    <asset>\n");
            sb.append("      <id>").append(asset.id()).append("</id>\n");
            sb.append("      <type>").append(escape(asset.type())).append("</type>\n");
            sb.append("      <name>").append(escape(asset.name())).append("</name>\n");
            sb.append("      <value>").append(escape(asset.value())).append("</value>\n");
            sb.append("      <target>").append(escape(asset.target())).append("</target>\n");
            sb.append("      <displace>").append(asset.displace()).append("</displace>\n");
            sb.append("    </asset>\n");
        }
        sb.append("  </assets>\n");
        if (!view.counters().isEmpty()) {
            sb.append("  <counters>\n");
            for (CounterView counter : view.counters()) {
                sb.append("    <counter name=\"").append(attr(counter.name()))
                  .append("\" value=\"").append(counter.value())
                  .append("\" out_of=\"").append(counter.outOf())
                  .append("\" />\n");
            }
            sb.append("  </counters>\n");
        }
        sb.append("  <sessionId>").append(escape(sessionId)).append("</sessionId>\n");
        sb.append("</node>");
        return sb.toString();
    }

    public static String error(int code, String text) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<error code=\"" + code + "\">" + escape(text) + "</error>";
    }

    private static String attr(String value) {
        return value == null ? "" : escape(value);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                    .replace("<", "&lt;")
                    .replace(">", "&gt;")
                    .replace("\"", "&quot;")
                    .replace("'", "&apos;");
    }
}
