package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BundleFilesTest {

    @TempDir
    Path root;

    private BundleFiles files() {
        return new BundleFiles(root.toString());
    }

    @Test
    void lists_only_iar_files_ordered_by_name_with_their_preview() throws IOException {
        Files.createDirectories(root.resolve("images"));
        Files.write(root.resolve("zulu.iar"), new byte[]{1, 2, 3});
        Files.write(root.resolve("alpha.iar"), new byte[]{1, 2, 3, 4});
        Files.write(root.resolve("notes.txt"), new byte[]{9});
        Files.write(root.resolve("scene.oar"), new byte[]{9});
        Files.write(root.resolve("images/alpha.jpg"), new byte[]{7});

        List<BundleFiles.BundleFile> listed = files().list();

        assertThat(listed).extracting(BundleFiles.BundleFile::name)
                .containsExactly("alpha.iar", "zulu.iar");
        assertThat(listed.get(0).preview()).isEqualTo("alpha.jpg");
        assertThat(listed.get(0).sizeBytes()).isEqualTo(4L);
        assertThat(listed.get(1).preview()).isNull();
    }

    @Test
    void accepts_a_png_preview_when_no_jpg_exists() throws IOException {
        Files.createDirectories(root.resolve("images"));
        Files.write(root.resolve("vault.iar"), new byte[]{1});
        Files.write(root.resolve("images/vault.png"), new byte[]{7});

        assertThat(files().list().get(0).preview()).isEqualTo("vault.png");
    }

    @Test
    void an_absent_folder_lists_nothing_instead_of_failing() {
        assertThat(new BundleFiles(root.resolve("nope").toString()).list()).isEmpty();
    }

    @Test
    void resolve_takes_a_bare_iar_name_and_refuses_traversal_or_other_extensions() {
        BundleFiles files = files();

        assertThat(files.resolve("vault.iar")).contains(root.resolve("vault.iar"));
        assertThat(files.resolve("../vault.iar")).isEmpty();
        assertThat(files.resolve("sub/vault.iar")).isEmpty();
        assertThat(files.resolve("sub\\vault.iar")).isEmpty();
        assertThat(files.resolve("vault.oar")).isEmpty();
        assertThat(files.resolve(null)).isEmpty();
    }
}
