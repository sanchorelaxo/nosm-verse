package com.nosm.elearning.ariadne.runtime;

import java.time.Instant;

/**
 * An enlistment: who enlisted and when.
 */
public record Enlistment(String avatarKey, String avatarName, Instant enlistedAt) {
}
