package com.nosm.elearning.ariadne.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The asset corpus folder is an operator setting, not a compiled path: the page
 * shows it next to the other keys and a write moves the library without a
 * rebuild. A blank value means "use the server default", so a fresh install
 * keeps the property value until someone edits it.
 */
class AssetsDirSettingTest {

    @TempDir
    Path temp;

    @Test
    void the_key_exists_so_the_settings_page_renders_it() {
        assertThat(SettingsDefaults.values()).containsKey("assetsDir");
    }

    @Test
    void a_blank_value_means_use_the_server_default() {
        assertThat(SettingsRules.errorFor("assetsDir", "")).isEmpty();
        assertThat(SettingsRules.errorFor("assetsDir", null)).isEmpty();
    }

    @Test
    void an_absolute_folder_is_accepted_and_a_relative_or_escaping_path_is_refused() {
        assertThat(SettingsRules.errorFor("assetsDir", "/home/rjodouin/Downloads/OPENSIM_ASSETS")).isEmpty();
        assertThat(SettingsRules.errorFor("assetsDir", "Downloads/assets")).isNotEmpty();
        assertThat(SettingsRules.errorFor("assetsDir", "/home/../etc")).isNotEmpty();
    }

    @Test
    void the_runtime_default_is_the_configured_folder_and_a_stored_value_wins() {
        JsonFileSettingsStore store = new JsonFileSettingsStore(
                temp.resolve("settings.json"),
                Map.of("assetsDir", "/srv/opensim/assets"));

        assertThat(store.load().value("assetsDir")).isEqualTo("/srv/opensim/assets");

        store.save(new InstanceSettings(Map.of("assetsDir", "/mnt/corpus/ariadne")));

        assertThat(store.load().value("assetsDir")).isEqualTo("/mnt/corpus/ariadne");
    }
}
