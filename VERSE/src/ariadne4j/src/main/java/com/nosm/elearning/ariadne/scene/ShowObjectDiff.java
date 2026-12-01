package com.nosm.elearning.ariadne.scene;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts object UUIDs from a {@code show object pos} report and computes the
 * set of UUIDs that appeared between two snapshots (the objects a merge load
 * freshly created).
 */
final class ShowObjectDiff {

    static final String ENUMERATE = "show object pos <0,0,0> <256,256,4096>";

    private static final Pattern UUID = Pattern.compile(
            "UUID\\s*:\\s*([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");

    private ShowObjectDiff() {
    }

    static Set<String> uuids(String showObjectOutput) {
        Set<String> ids = new LinkedHashSet<>();
        if (showObjectOutput == null) {
            return ids;
        }
        Matcher m = UUID.matcher(showObjectOutput);
        while (m.find()) {
            ids.add(m.group(1));
        }
        return ids;
    }

    static List<String> added(String before, String after) {
        Set<String> preexisting = uuids(before);
        return uuids(after).stream()
                .filter(uuid -> !preexisting.contains(uuid))
                .toList();
    }
}
