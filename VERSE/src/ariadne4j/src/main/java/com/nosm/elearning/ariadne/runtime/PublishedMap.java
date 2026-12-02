package com.nosm.elearning.ariadne.runtime;

/**
 * A map a learner may choose at the registration booth: its stable slug and
 * the display name the picker shows. The read side exposes only published
 * maps, so a draft is never offered in-world.
 */
public record PublishedMap(String slug, String name) {
}
