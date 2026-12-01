package com.nosm.elearning.ariadne.authoring;

import java.util.List;

/**
 * What an import produced, or would produce on a dry run: the slug the new
 * draft takes, the number of nodes and links carried over, and the
 * human-readable descriptions of every element the importer could not carry.
 *
 * <p>{@code unsupported} is never fatal: a question bank or a lightning rule
 * that has no authoring counterpart is named here and the rest of the map is
 * still imported.
 */
public record ImportReport(String slug, int nodes, int links, List<String> unsupported) {
}
