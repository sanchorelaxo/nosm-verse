package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SceneFilesTest {

    @Test
    void lists_archives_sorted_by_name_with_sizes_and_previews(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve("images"));
        Files.writeString(dir.resolve("b.oar"), "x".repeat(2048));
        Files.writeString(dir.resolve("a.tgz"), "0123456789");      // 10 bytes
        Files.writeString(dir.resolve("notes.txt"), "ignore me");
        Files.createDirectories(dir.resolve("nested"));
        Files.writeString(dir.resolve("nested/c.oar"), "nested");
        Files.write(dir.resolve("images/a.jpg"), new byte[]{1});    // preview for a.tgz only

        var listed = new SceneFiles(dir.toString()).list();

        assertThat(listed).extracting(SceneFiles.SceneFile::name)
            .containsExactly("a.tgz", "b.oar");
        assertThat(listed.get(0).sizeBytes()).isEqualTo(10);
        assertThat(listed.get(0).preview()).isEqualTo("a.jpg");
        assertThat(listed.get(1).sizeBytes()).isEqualTo(2048);
        assertThat(listed.get(1).preview()).isNull();
    }

    @Test
    void a_missing_directory_yields_an_empty_list() {
        assertThat(new SceneFiles("/no/such/place").list()).isEmpty();
    }
}
