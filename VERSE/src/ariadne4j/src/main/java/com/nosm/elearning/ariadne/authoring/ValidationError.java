package com.nosm.elearning.ariadne.authoring;

/**
 * One fault the validator found, ready for the editor to show. {@code code} is
 * the stable machine name ({@code no-start-node}, {@code unreachable-node}, ...);
 * {@code nodeId} is the node the fault concerns, or null when it concerns the
 * map as a whole (only {@code no-start-node} does); {@code message} is one
 * sentence naming the node and the reason.
 */
public record ValidationError(String code, Integer nodeId, String message) {
}
