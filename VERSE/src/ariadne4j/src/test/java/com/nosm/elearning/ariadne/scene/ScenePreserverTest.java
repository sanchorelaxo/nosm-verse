package com.nosm.elearning.ariadne.scene;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

class ScenePreserverTest {

    @TempDir
    Path dir;

    private static final String CONTROLLER =
            "objects/Ariadne Controller_088-121--002__70a5cd23-eb9f-4d9c-b77f-4f5123d52c05.xml";
    private static final String REGISTRATION =
            "objects/Ariadne Registration_131-121-023__8a880a1a-ae8a-4302-97ad-93a8785be681.xml";
    private static final String TREE = "objects/Tree_040-050-021__11111111-1111-1111-1111-111111111111.xml";
    private static final String ASSET = "assets/aa/aa12aa12-1111-1111-1111-111111111111.jp2";
    private static final String MANIFEST = "archive.xml";
    private static final String TERRAIN = "terrains/Ariadne Test Region.r32";

    /** Writes a minimal but structurally valid tar.gz at {@code out}. */
    private static void writeOar(Path out, Map<String, byte[]> entries) throws IOException {
        try (OutputStream os = new GZIPOutputStream(
                new BufferedOutputStream(Files.newOutputStream(out)))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                os.write(header(e.getKey(), e.getValue().length));
                byte[] padded = new byte[((e.getValue().length + 511) / 512) * 512];
                System.arraycopy(e.getValue(), 0, padded, 0, e.getValue().length);
                os.write(padded);
            }
            os.write(new byte[1024]);
        }
    }

    private static byte[] header(String name, int size) {
        byte[] block = new byte[512];
        byte[] n = name.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(n, 0, block, 0, n.length);
        byte[] octal = String.format("%011o", size).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(octal, 0, block, 124, octal.length);
        block[156] = '0';
        byte[] magic = "ustar".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, block, 257, magic.length);
        return block;
    }

    private static void writeOarUnchecked(Path out, Map<String, byte[]> entries) {
        try {
            writeOar(out, entries);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<String> names(Path archive) throws IOException {
        List<String> names = new ArrayList<>();
        try (InputStream in = new GZIPInputStream(
                new BufferedInputStream(Files.newInputStream(archive)))) {
            byte[] block = new byte[512];
            while (true) {
                int read = in.readNBytes(block, 0, 512);
                if (read < 512) {
                    break;
                }
                boolean zero = true;
                for (byte b : block) {
                    if (b != 0) {
                        zero = false;
                        break;
                    }
                }
                if (zero) {
                    break;
                }
                String name = new String(block, 0, 100, StandardCharsets.UTF_8).trim()
                        .replace("\u0000", "");
                names.add(name);
                int size = Integer.parseInt(new String(block, 124, 11,
                        StandardCharsets.US_ASCII).trim(), 8);
                in.readNBytes(new byte[((size + 511) / 512) * 512], 0,
                        ((size + 511) / 512) * 512);
            }
        }
        return names;
    }

    private Path regionArchive() throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(MANIFEST, "<archive/>".getBytes(StandardCharsets.UTF_8));
        entries.put(TREE, "<scene/>".getBytes(StandardCharsets.UTF_8));
        entries.put(CONTROLLER, "<scene>controller</scene>".getBytes(StandardCharsets.UTF_8));
        entries.put(REGISTRATION, "<scene/>".getBytes(StandardCharsets.UTF_8));
        entries.put(ASSET, new byte[600]);
        entries.put(TERRAIN, new byte[512]);
        Path archive = dir.resolve("region.tgz");
        writeOar(archive, entries);
        return archive;
    }

    @Test void object_name_drops_the_location_and_uuid_suffix() {
        assertThat(ScenePreserver.objectName(CONTROLLER)).isEqualTo("Ariadne Controller");
        assertThat(ScenePreserver.objectName(REGISTRATION)).isEqualTo("Ariadne Registration");
        assertThat(ScenePreserver.objectName(TREE)).isEqualTo("Tree");
    }

    @Test void filter_keeps_ariadne_objects_assets_and_manifest_but_drops_the_rest() throws IOException {
        Path filtered = dir.resolve("preserve.tgz");

        int kept = new ScenePreserver().filter(regionArchive(), filtered);

        assertThat(kept).isEqualTo(2);
        assertThat(names(filtered)).containsExactly(MANIFEST, CONTROLLER, REGISTRATION, ASSET);
        assertThat(names(filtered)).doesNotContain(TREE, TERRAIN);
    }

    @Test void filter_can_be_pointed_at_another_prefix() throws IOException {
        Path filtered = dir.resolve("tree-only.tgz");

        int kept = new ScenePreserver(List.of("Tree")).filter(regionArchive(), filtered);

        assertThat(kept).isEqualTo(1);
        assertThat(names(filtered)).contains(TREE).doesNotContain(CONTROLLER, REGISTRATION);
    }

    @Test void preserve_content_survives_the_copy() throws IOException {
        Path filtered = dir.resolve("preserve.tgz");
        new ScenePreserver().filter(regionArchive(), filtered);

        assertThat(Files.size(filtered)).isPositive();
        assertThat(names(filtered)).contains(CONTROLLER);
    }

    @Test void archive_has_preserved_detects_a_controller_inside_the_target_archive()
            throws IOException {
        ScenePreserver preserver = new ScenePreserver();
        assertThat(preserver.archiveHasPreserved(regionArchive())).isTrue();

        Map<String, byte[]> noControllers = new LinkedHashMap<>();
        noControllers.put(MANIFEST, "<archive/>".getBytes(StandardCharsets.UTF_8));
        noControllers.put(TREE, "<scene/>".getBytes(StandardCharsets.UTF_8));
        Path plain = dir.resolve("plain.tgz");
        writeOar(plain, noControllers);

        assertThat(preserver.archiveHasPreserved(plain)).isFalse();
    }

    @Test void capture_saves_the_region_then_returns_the_filtered_archive() throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put(MANIFEST, "<archive/>".getBytes(StandardCharsets.UTF_8));
        entries.put(CONTROLLER, "<scene/>".getBytes(StandardCharsets.UTF_8));

        List<String> commands = new ArrayList<>();
        OpenSimConsole console = c -> {
            commands.add(c);
            if (c.startsWith("save oar ")) {
                String path = c.substring("save oar \"".length(), c.length() - 1);
                writeOarUnchecked(Path.of(path), entries);
            }
            return "";
        };

        ScenePreserver.Capture capture = new ScenePreserver().capture(console, dir);

        assertThat(commands).hasSize(1);
        assertThat(commands.get(0)).startsWith("save oar \"").endsWith(".tgz\"");
        assertThat(capture).isNotNull();
        assertThat(names(capture.preserve())).contains(CONTROLLER);
        assertThat(capture.preserve().getFileName().toString()).startsWith(".preserve-");
        assertThat(capture.snapshot()).exists();
        assertThat(capture.snapshot().getFileName().toString()).startsWith(".region-snapshot-");
        assertThat(capture.snapshot()).isNotEqualTo(capture.preserve());
    }

    @Test void capture_returns_null_and_leaves_nothing_behind_when_an_empty_region_is_saved()
            throws IOException {
        List<String> commands = new ArrayList<>();
        OpenSimConsole console = c -> {
            commands.add(c);
            if (c.startsWith("save oar ")) {
                String path = c.substring("save oar \"".length(), c.length() - 1);
                Map<String, byte[]> entries = new LinkedHashMap<>();
                entries.put(MANIFEST, "<archive/>".getBytes(StandardCharsets.UTF_8));
                entries.put(TREE, "<scene/>".getBytes(StandardCharsets.UTF_8));
                writeOarUnchecked(Path.of(path), entries);
            }
            return "";
        };

        assertThat(new ScenePreserver().capture(console, dir)).isNull();
        assertThat(Files.list(dir).toList()).isEmpty();
    }
}