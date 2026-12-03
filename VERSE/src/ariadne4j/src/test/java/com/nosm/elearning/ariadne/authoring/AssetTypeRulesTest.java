package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The one rule that decides what an asset type is, shared by the library scan
 * and by the map stores' validation. It is pinned here because every other list
 * in the tree is derived from it: if this drifts, the picker and the API
 * disagree again.
 */
class AssetTypeRulesTest {

    @Test
    void a_folder_type_is_an_sl_or_vpd_prefixed_name() {
        assertThat(AssetTypeRules.isFolderType("SLAnimation")).isTrue();
        assertThat(AssetTypeRules.isFolderType("SLTexture")).isTrue();
        assertThat(AssetTypeRules.isFolderType("VPDImage")).isTrue();
        assertThat(AssetTypeRules.isFolderType("VPDVideo")).isTrue();
    }

    @Test
    void a_bare_prefix_is_not_a_type() {
        assertThat(AssetTypeRules.isFolderType("SL")).isFalse();
        assertThat(AssetTypeRules.isFolderType("VPD")).isFalse();
    }

    @Test
    void a_folder_without_the_prefix_is_not_a_type() {
        assertThat(AssetTypeRules.isFolderType("OARS")).isFalse();
        assertThat(AssetTypeRules.isFolderType("IARS")).isFalse();
        assertThat(AssetTypeRules.isFolderType("_inbox")).isFalse();
        assertThat(AssetTypeRules.isFolderType("NotAType")).isFalse();
        assertThat(AssetTypeRules.isFolderType("slObject")).isFalse();
        assertThat(AssetTypeRules.isFolderType("")).isFalse();
        assertThat(AssetTypeRules.isFolderType(null)).isFalse();
    }

    @Test
    void the_folder_less_types_are_an_asset_type_but_not_a_folder() {
        for (String type : AssetTypeRules.FOLDERLESS) {
            assertThat(AssetTypeRules.isAssetType(type)).isTrue();
            assertThat(AssetTypeRules.isFolderType(type)).isFalse();
        }
        assertThat(AssetTypeRules.FOLDERLESS)
                .containsExactly("VPDText", "Scene", "Bundle");
    }

    @Test
    void an_asset_type_is_a_folder_type_or_one_of_the_folder_less_three() {
        assertThat(AssetTypeRules.isAssetType("SLAnimation")).isTrue();
        assertThat(AssetTypeRules.isAssetType("VPDImage")).isTrue();
        assertThat(AssetTypeRules.isAssetType("VPDText")).isTrue();
        assertThat(AssetTypeRules.isAssetType("Scene")).isTrue();
        assertThat(AssetTypeRules.isAssetType("Bundle")).isTrue();
        assertThat(AssetTypeRules.isAssetType("_inbox")).isFalse();
        assertThat(AssetTypeRules.isAssetType("Video")).isFalse();
        assertThat(AssetTypeRules.isAssetType(null)).isFalse();
    }

    @Test
    void only_sl_kinds_need_a_target() {
        assertThat(AssetTypeRules.needsTarget("SLAnimation")).isTrue();
        assertThat(AssetTypeRules.needsTarget("SLTexture")).isTrue();
        assertThat(AssetTypeRules.needsTarget("VPDText")).isFalse();
        assertThat(AssetTypeRules.needsTarget("VPDImage")).isFalse();
        assertThat(AssetTypeRules.needsTarget("VPDMedia")).isFalse();
        assertThat(AssetTypeRules.needsTarget("Scene")).isFalse();
        assertThat(AssetTypeRules.needsTarget("Bundle")).isFalse();
    }

    @Test
    void the_screen_pair_is_vpd_image_and_vpd_media() {
        assertThat(AssetTypeRules.isScreenType("VPDImage")).isTrue();
        assertThat(AssetTypeRules.isScreenType("VPDMedia")).isTrue();
        assertThat(AssetTypeRules.isScreenType("VPDText")).isFalse();
        assertThat(AssetTypeRules.isScreenType("SLTexture")).isFalse();
        assertThat(AssetTypeRules.isScreenType(null)).isFalse();
    }

    @Test
    void every_type_reports_its_family() {
        assertThat(AssetTypeRules.familyOf("SLTexture")).isEqualTo("SL");
        assertThat(AssetTypeRules.familyOf("VPDImage")).isEqualTo("VPD");
        assertThat(AssetTypeRules.familyOf("VPDText")).isEqualTo("VPD");
        assertThat(AssetTypeRules.familyOf("Scene")).isEqualTo("scene");
        assertThat(AssetTypeRules.familyOf("Bundle")).isEqualTo("bundle");
    }

    @Test
    void the_refusal_message_names_the_rule() {
        assertThat(AssetTypeRules.validTypes())
                .isEqualTo("the SL* and VPD* library folders, plus VPDText, Scene and Bundle");
    }
}
