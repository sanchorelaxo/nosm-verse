package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsDefaultsTest {

    @Test
    void the_v1_keys_carry_the_values_declared_in_the_controller() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());

        assertThat(s.bool("gShowNodeLabel")).isFalse();
        assertThat(s.bool("gShowHUD")).isTrue();
        assertThat(s.bool("gShowObjects")).isTrue();
        assertThat(s.bool("gShowSession")).isTrue();
        assertThat(s.bool("gQuickOption")).isFalse();
        assertThat(s.bool("gQuickStart")).isFalse();
        assertThat(s.intValue("gPIVOTEChannel", 0)).isEqualTo(687686);
        assertThat(s.intValue("gMediaCh", 0)).isEqualTo(-63342);
        assertThat(s.intValue("gMediaFace", -1)).isZero();
        assertThat(s.value("gMediaLink")).isEqualTo("LINK_THIS");
        assertThat(s.intValue("maxOptions", 0)).isEqualTo(9);
        assertThat(s.intValue("sessionTtlMinutes", 0)).isEqualTo(60);
    }

    @Test
    void booleans_are_stored_uppercase_and_parsed_case_insensitively() {
        assertThat(SettingsDefaults.values().get("gShowHUD")).isEqualTo("TRUE");
        assertThat(new InstanceSettings(java.util.Map.of("gShowHUD", "false")).bool("gShowHUD")).isFalse();
    }

    @Test
    void an_unknown_key_has_no_value() {
        assertThat(new InstanceSettings(java.util.Map.of()).value("gNotAKey")).isNull();
    }

    @Test
    void the_five_render_keys_carry_their_defaults() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());

        assertThat(s.value("textImageMode")).isEqualTo("off");
        assertThat(s.intValue("textImageWidth", 0)).isEqualTo(1024);
        assertThat(s.value("textImageScale")).isEqualTo("medium");
        assertThat(s.intValue("textImageSeconds", 0)).isEqualTo(6);
        assertThat(s.value("mediaBaseUrl")).isEmpty();
    }

    @Test
    void the_whitelist_is_twenty_keys_in_a_stable_order() {
        assertThat(SettingsDefaults.values()).hasSize(20);
        assertThat(SettingsDefaults.values().keySet())
            .containsExactly("gShowNodeLabel", "gShowHUD", "gShowObjects", "gShowSession",
                             "gQuickOption", "gQuickStart", "gPIVOTEChannel", "gMediaCh",
                             "gMediaFace", "gMediaLink", "maxOptions", "sessionTtlMinutes",
                             "textImageMode", "textImageWidth", "textImageScale",
                             "textImageSeconds", "mediaBaseUrl", "oarMaxMb", "iarMaxMb",
                             "assetsDir");
    }

    @Test
    void the_scene_cap_defaults_to_eighty_megabytes() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());
        assertThat(s.intValue("oarMaxMb", 5)).isEqualTo(80);
    }

    @Test
    void the_bundle_cap_defaults_to_twenty_megabytes() {
        InstanceSettings s = new InstanceSettings(SettingsDefaults.values());
        assertThat(s.intValue("iarMaxMb", 5)).isEqualTo(20);
    }

    @Test
    void the_budget_is_not_a_key_because_the_controller_compiles_it_in() {
        assertThat(SettingsDefaults.values()).doesNotContainKey("textBudget");
    }
}
