package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.nosm.elearning.ariadne.settings.InstanceSettings;
import com.nosm.elearning.ariadne.settings.SettingsStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The library lists one Ariadne asset type folder. Unzipped collections appear
 * as directories, because the collection name is what an author picks; a type
 * whose content is a flat set of files (SLObject meshes) lists files instead.
 * The server decides the mode, not the page.
 */
class AssetLibraryTest {

    @TempDir
    Path root;

    AssetLibrary library;

    @BeforeEach
    void point_at_the_temp_corpus() {
        library = new AssetLibrary(storeWith(Map.of()), root.toString());
    }

    @Test
    void the_assets_dir_setting_wins_over_the_configured_default() {
        write("SLTexture/Stored Pack/one.png", 10);
        write("SLTexture/Other Pack/two.png", 10);

        AssetLibrary from_store = new AssetLibrary(
                storeWith(Map.of("assetsDir", root.toString())), "/nonexistent");

        assertThat(from_store.list("SLTexture").orElseThrow().entries())
                .extracting(AssetLibrary.Entry::name)
                .containsExactly("Other Pack", "Stored Pack");
    }

    @Test
    void a_blank_setting_falls_back_to_the_configured_default() {
        write("SLSound/Bell/bell.wav", 10);

        AssetLibrary blank = new AssetLibrary(storeWith(Map.of("assetsDir", " ")), root.toString());

        assertThat(blank.list("SLSound").orElseThrow().entries())
                .extracting(AssetLibrary.Entry::name).containsExactly("Bell");
    }

    @Test
    void a_folder_with_packs_and_a_stray_file_lists_both_kinds() {
        write("SLTexture/Pixar Seamless/one.png", 100);
        write("SLTexture/Pixar Seamless/two.png", 200);
        write("SLTexture/Wood Pack/three.png", 50);
        write("SLTexture/loose-pack.zip", 10);

        AssetLibrary.Listing listing = library.list("SLTexture").orElseThrow();

        assertThat(listing.kind()).isEqualTo("mixed");
        assertThat(listing.entries())
                .extracting(AssetLibrary.Entry::name)
                .containsExactly("Pixar Seamless", "Wood Pack", "loose-pack.zip");
    }

    @Test
    void a_collection_entry_reports_total_size_and_file_count() {
        write("SLAnimation/Walk Cycle/a.bvh", 100);
        write("SLAnimation/Walk Cycle/nested/b.bvh", 50);

        AssetLibrary.Entry entry = library.find("SLAnimation", "Walk Cycle").orElseThrow();

        assertThat(entry.size()).isEqualTo(150L);
        assertThat(entry.files()).isEqualTo(2);
    }

    @Test
    void a_flat_type_folder_lists_files_with_their_own_size() {
        write("SLObject/table.obj", 300);
        write("SLObject/chair.dae", 40);

        AssetLibrary.Listing listing = library.list("SLObject").orElseThrow();

        assertThat(listing.kind()).isEqualTo("files");
        assertThat(listing.entries())
                .extracting(AssetLibrary.Entry::name)
                .containsExactly("chair.dae", "table.obj");
        assertThat(library.find("SLObject", "table.obj").orElseThrow().size()).isEqualTo(300L);
    }

    @Test
    void hidden_entries_are_ignored_and_escaping_names_are_rejected() {
        write("SLTexture/.staging/hidden.png", 10);
        write("SLTexture/Real/one.png", 10);

        assertThat(library.list("SLTexture").orElseThrow().entries())
                .extracting(AssetLibrary.Entry::name).containsExactly("Real");
        assertThat(library.find("SLTexture", "../SLObject")).isEmpty();
        assertThat(library.find("SLTexture", "Real/one.png")).isEmpty();
    }

    @Test
    void an_unknown_or_missing_type_has_no_listing() {
        assertThat(library.list("NotAType")).isEmpty();
        assertThat(library.list("../etc")).isEmpty();
        assertThat(library.list(null)).isEmpty();
    }

    @Test
    void a_folder_without_the_sl_or_vpd_prefix_is_not_a_type() {
        // _inbox is the import staging area, not a type: the prefix rule drops
        // it, so the picker never offers it and the server never serves it.
        write("_inbox/Cottage Pack/roof.dae", 10);
        write("_inbox/Cottage Pack/wall.dae", 10);

        assertThat(library.list("_inbox")).isEmpty();
        assertThat(library.image("_inbox", "Cottage Pack")).isEmpty();
    }

    @Test
    void types_lists_the_prefix_folders_then_the_folder_less_three() {
        write("SLTexture/one.png", 10);
        write("SLAnimation/clutch.anim", 10);
        write("VPDImage/banner.png", 10);
        write("OARS/region.oar", 10);
        write("IARS/bakery.iar", 10);
        write("_inbox/pack/x.dae", 10);
        write("notes.txt", 10);

        assertThat(library.types())
                .extracting(AssetLibrary.TypeInfo::name)
                .containsExactly("SLAnimation", "SLTexture", "VPDImage",
                        "VPDText", "Scene", "Bundle");
        assertThat(library.types())
                .extracting(AssetLibrary.TypeInfo::hasFolder)
                .containsExactly(true, true, true, false, false, false);
        assertThat(library.types())
                .extracting(AssetLibrary.TypeInfo::family)
                .containsExactly("SL", "SL", "VPD", "VPD", "scene", "bundle");
    }

    @Test
    void a_corpus_with_no_prefix_folders_lists_only_the_folder_less_three() {
        write("OARS/region.oar", 10);
        write("notes.txt", 10);

        assertThat(library.types())
                .extracting(AssetLibrary.TypeInfo::name)
                .containsExactly("VPDText", "Scene", "Bundle");
    }

    @Test
    void an_empty_type_folder_lists_no_entries() {
        Files.isDirectory(root);

        AssetLibrary.Listing listing = library.list("SLSound").orElseThrow();

        assertThat(listing.kind()).isEqualTo("files");
        assertThat(listing.entries()).isEmpty();
    }

    @Test
    void the_images_folder_is_not_offered_as_a_collection() {
        // Every type folder may carry images/, which must never become a pick
        // entry: SLObject is a flat type and stays a flat type.
        write("SLObject/gate.dae", 100);
        write("SLObject/chair.dae", 100);
        write("SLObject/images/gate.jpg", 900);

        AssetLibrary.Listing listing = library.list("SLObject").orElseThrow();

        assertThat(listing.kind()).isEqualTo("files");
        assertThat(listing.entries())
                .extracting(AssetLibrary.Entry::name)
                .containsExactly("chair.dae", "gate.dae");
    }

    @Test
    void a_loose_file_reports_its_matching_preview() {
        write("SLObject/gate.dae", 100);
        write("SLObject/chair.dae", 100);
        write("SLObject/images/gate.jpg", 900);

        assertThat(library.find("SLObject", "gate.dae").orElseThrow().preview())
                .isEqualTo("gate.jpg");
        assertThat(library.find("SLObject", "chair.dae").orElseThrow().preview())
                .isNull();
    }

    @Test
    void a_collection_reports_the_preview_named_after_the_directory() {
        write("SLTexture/Wood Pack/one.png", 10);
        write("SLTexture/images/Wood Pack.png", 900);

        assertThat(library.find("SLTexture", "Wood Pack").orElseThrow().preview())
                .isEqualTo("Wood Pack.png");
    }

    @Test
    void the_image_lookup_returns_the_file_and_refuses_escapes() {
        write("SLObject/gate.dae", 100);
        write("SLObject/images/gate.jpg", 900);

        assertThat(library.image("SLObject", "gate.dae").orElseThrow())
                .isEqualTo(root.resolve("SLObject/images/gate.jpg"));
        assertThat(library.image("SLObject", "../../etc/passwd")).isEmpty();
        assertThat(library.image("NotAType", "gate.dae")).isEmpty();
        assertThat(library.image("SLObject", "missing.dae")).isEmpty();
    }

    @Test
    void a_type_folder_with_unpacked_packs_and_loose_files_lists_both() {
        // Unzipping packs into SLObject leaves collections beside the loose
        // meshes that were downloaded on their own. Neither may be hidden.
        write("SLObject/Cottage/roof.dae", 100);
        write("SLObject/Cottage/wall.dae", 100);
        write("SLObject/gate.dae", 300);
        write("SLObject/images/Cottage.jpg", 900);

        AssetLibrary.Listing listing = library.list("SLObject").orElseThrow();

        assertThat(listing.kind()).isEqualTo("mixed");
        assertThat(listing.entries())
                .extracting(AssetLibrary.Entry::name)
                .containsExactly("Cottage", "gate.dae");
        assertThat(listing.entries())
                .extracting(AssetLibrary.Entry::kind)
                .containsExactly("collections", "files");
        assertThat(library.find("SLObject", "Cottage").orElseThrow().files()).isEqualTo(2);
        assertThat(library.find("SLObject", "Cottage").orElseThrow().preview())
                .isEqualTo("Cottage.jpg");
        assertThat(library.find("SLObject", "gate.dae").orElseThrow().size()).isEqualTo(300L);
    }

    @Test
    void the_images_folder_alone_does_not_make_a_flat_type_mixed() {
        write("SLObject/gate.dae", 100);
        write("SLObject/images/gate.jpg", 900);

        AssetLibrary.Listing listing = library.list("SLObject").orElseThrow();

        assertThat(listing.kind()).isEqualTo("files");
        assertThat(listing.entries()).extracting(AssetLibrary.Entry::name)
                .containsExactly("gate.dae");
    }

    @Test
    void a_prefix_folder_with_nothing_to_pick_is_not_offered() {
        // A type the author can open but cannot pick from is noise: SLSound is
        // empty (its only file is hidden) and SLTexture holds previews alone.
        write("SLSound/.keep", 0);
        write("SLTexture/images/orphan.png", 10);
        write("SLObject/gate.dae", 10);

        assertThat(library.types())
                .extracting(AssetLibrary.TypeInfo::name)
                .containsExactly("SLObject", "VPDText", "Scene", "Bundle");
    }

    private static SettingsStore storeWith(Map<String, String> values) {
        InstanceSettings snapshot = new InstanceSettings(values);
        return new SettingsStore() {
            @Override
            public InstanceSettings load() {
                return snapshot;
            }

            @Override
            public void save(InstanceSettings settings) {
                throw new UnsupportedOperationException("read-only stub");
            }
        };
    }

    private void write(String relative, int bytes) {
        Path path = root.resolve(relative);
        try {
            Files.createDirectories(path.getParent());
            Files.write(path, new byte[bytes],
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
