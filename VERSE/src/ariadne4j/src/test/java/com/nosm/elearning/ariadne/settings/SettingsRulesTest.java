package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SettingsRulesTest {

    @Test
    void the_closed_sets_accept_only_their_members() {
        assertThat(SettingsRules.errorFor("textImageMode", "auto")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageMode", "sometimes"))
            .hasValue("textImageMode must be off, auto or always");

        assertThat(SettingsRules.errorFor("textImageWidth", "2048")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageWidth", "4096"))
            .hasValue("textImageWidth must be 512, 1024 or 2048");

        assertThat(SettingsRules.errorFor("textImageScale", "large")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageScale", "huge"))
            .hasValue("textImageScale must be small, medium or large");
    }

    @Test
    void the_dwell_time_is_an_integer_inside_its_range() {
        assertThat(SettingsRules.errorFor("textImageSeconds", "6")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "3")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "30")).isEmpty();
        assertThat(SettingsRules.errorFor("textImageSeconds", "1"))
            .hasValue("textImageSeconds must be between 3 and 30");
        assertThat(SettingsRules.errorFor("textImageSeconds", "6.5"))
            .hasValue("textImageSeconds must be between 3 and 30");
    }

    @Test
    void the_media_base_url_must_be_a_host_a_player_can_reach() {
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "")).isEmpty();
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://100.64.12.7:8080/ariadne")).isEmpty();
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "https://ariadne.example.org")).isEmpty();

        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://127.0.0.1:8080/ariadne"))
            .hasValue("the player cannot reach 127.0.0.1");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://localhost:8080/ariadne"))
            .hasValue("the player cannot reach localhost");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://[::1]:8080/ariadne"))
            .hasValue("the player cannot reach ::1");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://0.0.0.0:8080/ariadne"))
            .hasValue("the player cannot reach 0.0.0.0");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "http://100.64.12.7:8080/ariadne/"))
            .hasValue("mediaBaseUrl must not end with a slash");
        assertThat(SettingsRules.errorFor("mediaBaseUrl", "/ariadne"))
            .hasValue("mediaBaseUrl must be an absolute http or https URL");
    }

    @Test
    void keys_the_rules_do_not_own_are_left_alone() {
        assertThat(SettingsRules.errorFor("maxOptions", "9")).isEmpty();
        assertThat(SettingsRules.errorFor("gShowHUD", "TRUE")).isEmpty();
    }

    @Test
    void the_scene_cap_is_an_integer_inside_its_range() {
        assertThat(SettingsRules.errorFor("oarMaxMb", "1")).isEmpty();
        assertThat(SettingsRules.errorFor("oarMaxMb", "80")).isEmpty();
        assertThat(SettingsRules.errorFor("oarMaxMb", "10240")).isEmpty();
        assertThat(SettingsRules.errorFor("oarMaxMb", "0"))
            .hasValue("oarMaxMb must be between 1 and 10240");
        assertThat(SettingsRules.errorFor("oarMaxMb", "10241"))
            .hasValue("oarMaxMb must be between 1 and 10240");
        assertThat(SettingsRules.errorFor("oarMaxMb", "eighty"))
            .hasValue("oarMaxMb must be between 1 and 10240");
    }
}
