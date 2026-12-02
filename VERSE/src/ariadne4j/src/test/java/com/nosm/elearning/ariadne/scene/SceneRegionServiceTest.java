package com.nosm.elearning.ariadne.scene;

import com.nosm.elearning.ariadne.authoring.SceneFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SceneRegionServiceTest {

    @TempDir
    Path oarDir;

    /** Records every command, feeds scripted `show object pos` output, and
     * writes a canned archive when asked to `save oar`. */
    private static final class FakeConsole implements OpenSimConsole {

        final List<String> commands = new ArrayList<>();
        final List<String> showOutputs = new ArrayList<>();
        int showCalls;
        RuntimeException failLoad;
        int failLoadOnCall;
        int loadCalls;
        int truncateTarOnSaveTo;
        Map<String, byte[]> tarOnSave;

        @Override public String command(String c) {
            commands.add(c);
            if (c.startsWith("show object pos")) {
                return showOutputs.get(showCalls++);
            }
            if (c.startsWith("save oar ")) {
                if (tarOnSave != null) {
                    String path = c.substring("save oar \"".length(), c.length() - 1);
                    writeOar(Path.of(path), tarOnSave);
                    if (truncateTarOnSaveTo > 0) {
                        try {
                            byte[] all = Files.readAllBytes(Path.of(path));
                            Files.write(Path.of(path), java.util.Arrays.copyOf(all, truncateTarOnSaveTo));
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    }
                }
                return "";
            }
            if (c.startsWith("load oar")) {
                loadCalls++;
                if (failLoad != null && (failLoadOnCall == 0 || failLoadOnCall == loadCalls)) {
                    throw failLoad;
                }
                return "";
            }
            if (c.startsWith("delete object id")) {
                return "";
            }
            return "";
        }
    }

    private static void writeOar(Path out, Map<String, byte[]> entries) {
        try (OutputStream os = new GZIPOutputStream(
                new BufferedOutputStream(Files.newOutputStream(out)))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                byte[] header = new byte[512];
                byte[] name = e.getKey().getBytes(StandardCharsets.UTF_8);
                System.arraycopy(name, 0, header, 0, name.length);
                byte[] octal = String.format("%011o", e.getValue().length)
                        .getBytes(StandardCharsets.US_ASCII);
                System.arraycopy(octal, 0, header, 124, octal.length);
                header[156] = '0';
                os.write(header);
                byte[] padded = new byte[((e.getValue().length + 511) / 512) * 512];
                System.arraycopy(e.getValue(), 0, padded, 0, e.getValue().length);
                os.write(padded);
            }
            os.write(new byte[1024]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static final String CONTROLLER =
            "objects/Ariadne Controller_088-121--002__70a5cd23-eb9f-4d9c-b77f-4f5123d52c05.xml";

    private final FakeConsole console = new FakeConsole();

    private SceneRegionService service() {
        return new SceneRegionService(console, new SceneLedger(oarDir),
                new SceneFiles(oarDir.toString()));
    }

    /** Mimics a ConsoleDisplayList row: key left-padded, divider " : ", value. */
    private static String objectReport(String uuid) {
        return "Name        : SceneObject\n"
             + "SimPosition : 128,128,22\n"
             + "UUID        : " + uuid + "\n";
    }

    private static String report(String... uuids) {
        StringBuilder sb = new StringBuilder();
        for (String u : uuids) {
            sb.append(objectReport(u));
        }
        sb.append(uuids.length).append(" object(s) found in Ariadne Test Region\n");
        return sb.toString();
    }

    private List<Path> leftovers() throws IOException {
        try (var stream = Files.list(oarDir)) {
            return stream.filter(p -> p.getFileName().toString().startsWith(".preserve-")
                    || p.getFileName().toString().startsWith(".region-snapshot-")).toList();
        }
    }

    /** Writes the target scene archive the service will displace-load. */
    private void sceneArchive(String filename, boolean withController) {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        entries.put("archive.xml", "<archive/>".getBytes(StandardCharsets.UTF_8));
        entries.put("objects/Welcome Center_128-128-021__55555555-5555-5555-5555-555555555555.xml",
                "<scene/>".getBytes(StandardCharsets.UTF_8));
        if (withController) {
            entries.put(CONTROLLER, "<scene/>".getBytes(StandardCharsets.UTF_8));
        }
        writeOar(oarDir.resolve(filename), entries);
    }

    @Test void load_merges_and_writes_only_the_newly_appeared_uuid_to_the_ledger() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "22222222-2222-2222-2222-222222222222"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "22222222-2222-2222-2222-222222222222",
                "33333333-3333-3333-3333-333333333333"));

        int loaded = service().loadScene("Lobby.oar");

        assertThat(loaded).isEqualTo(1);
        assertThat(console.commands).containsExactly(
                "show object pos <0,0,0> <256,256,4096>",
                "load oar --merge \"" + oarDir.resolve("Lobby.oar").toAbsolutePath() + "\"",
                "show object pos <0,0,0> <256,256,4096>");
        assertThat(new SceneLedger(oarDir).read("Lobby.oar"))
                .containsExactly("33333333-3333-3333-3333-333333333333");
    }

    @Test void load_ledgers_nothing_when_the_merge_adds_no_objects() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));

        int loaded = service().loadScene("Lobby.oar");

        assertThat(loaded).isZero();
        assertThat(new SceneLedger(oarDir).read("Lobby.oar")).isEmpty();
    }

    @Test void displace_snapshots_the_region_and_merges_the_preserved_objects_back() throws IOException {
        Map<String, byte[]> snapshot = new LinkedHashMap<>();
        snapshot.put("archive.xml", "<archive/>".getBytes(StandardCharsets.UTF_8));
        snapshot.put(CONTROLLER, "<scene/>".getBytes(StandardCharsets.UTF_8));
        snapshot.put("objects/Tree_040-050-021__44444444-4444-4444-4444-444444444444.xml",
                "<scene/>".getBytes(StandardCharsets.UTF_8));
        console.tarOnSave = snapshot;
        sceneArchive("Lobby.oar", false);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));

        int loaded = service().loadScene("Lobby.oar", true);

        assertThat(loaded).isEqualTo(1);
        assertThat(console.commands).hasSize(5);
        assertThat(console.commands.get(0)).isEqualTo("show object pos <0,0,0> <256,256,4096>");
        assertThat(console.commands.get(1)).startsWith("save oar \"")
                .endsWith(".tgz\"").contains(".region-snapshot-");
        assertThat(console.commands.get(2))
                .isEqualTo("load oar \"" + oarDir.resolve("Lobby.oar").toAbsolutePath() + "\"");
        assertThat(console.commands.get(3)).isEqualTo("show object pos <0,0,0> <256,256,4096>");
        assertThat(console.commands.get(4)).startsWith("load oar --merge \"")
                .contains(".preserve-").endsWith(".tgz\"");
        assertThat(console.commands.get(4)).doesNotContain("Tree");
        assertThat(leftovers()).isEmpty();
    }

    @Test void displace_keeps_the_preserved_objects_out_of_the_ledger() {
        Map<String, byte[]> snapshot = new LinkedHashMap<>();
        snapshot.put("archive.xml", "<archive/>".getBytes(StandardCharsets.UTF_8));
        snapshot.put(CONTROLLER, "<scene/>".getBytes(StandardCharsets.UTF_8));
        console.tarOnSave = snapshot;
        sceneArchive("Lobby.oar", false);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));

        service().loadScene("Lobby.oar", true);

        assertThat(new SceneLedger(oarDir).read("Lobby.oar"))
                .containsExactly("33333333-3333-3333-3333-333333333333");
    }

    @Test void displace_without_preserved_objects_skips_the_restore_merge() {
        Map<String, byte[]> snapshot = new LinkedHashMap<>();
        snapshot.put("archive.xml", "<archive/>".getBytes(StandardCharsets.UTF_8));
        snapshot.put("objects/Tree_040-050-021__44444444-4444-4444-4444-444444444444.xml",
                "<scene/>".getBytes(StandardCharsets.UTF_8));
        console.tarOnSave = snapshot;
        sceneArchive("Lobby.oar", false);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));

        service().loadScene("Lobby.oar", true);

        assertThat(console.commands).hasSize(4);
        assertThat(console.commands.get(2)).startsWith("load oar \"");
    }

    @Test void a_snapshot_that_never_appears_aborts_the_swap_before_any_load() {
        sceneArchive("Lobby.oar", false);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        SceneRegionService svc = new SceneRegionService(console, new SceneLedger(oarDir),
                new SceneFiles(oarDir.toString()),
                new ScenePreserver(List.of("Ariadne"), 300));

        assertThatThrownBy(() -> svc.loadScene("Lobby.oar", true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("save oar did not finish");

        assertThat(console.commands).anyMatch(c -> c.startsWith("save oar"));
        assertThat(console.commands).noneMatch(c -> c.startsWith("load oar"));
    }

    @Test void a_truncated_snapshot_aborts_the_swap_before_any_load() throws IOException {
        sceneArchive("Lobby.oar", false);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.truncateTarOnSaveTo = 40;
        SceneRegionService svc = new SceneRegionService(console, new SceneLedger(oarDir),
                new SceneFiles(oarDir.toString()),
                new ScenePreserver(List.of("Ariadne"), 400));

        assertThatThrownBy(() -> svc.loadScene("Lobby.oar", true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(console.commands).noneMatch(c -> c.startsWith("load oar"));
    }

    @Test void a_failed_restore_keeps_the_snapshot_and_the_swap_still_reports_success()
            throws IOException {
        Map<String, byte[]> snapshot = new LinkedHashMap<>();
        snapshot.put("archive.xml", "<archive/>".getBytes(StandardCharsets.UTF_8));
        snapshot.put(CONTROLLER, "<scene/>".getBytes(StandardCharsets.UTF_8));
        console.tarOnSave = snapshot;
        sceneArchive("Lobby.oar", false);
        console.failLoad = new ConsoleException("restore boom");
        console.failLoadOnCall = 2;
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));

        int loaded = service().loadScene("Lobby.oar", true);

        assertThat(loaded).isEqualTo(1);
        assertThat(console.loadCalls).isEqualTo(2);
        assertThat(leftovers()).hasSize(2);
    }

    @Test void displace_onto_an_archive_with_its_own_controllers_does_not_duplicate_them() {
        sceneArchive("Lobby.oar", true);
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));

        service().loadScene("Lobby.oar", true);

        assertThat(console.commands).containsExactly(
                "show object pos <0,0,0> <256,256,4096>",
                "load oar \"" + oarDir.resolve("Lobby.oar").toAbsolutePath() + "\"",
                "show object pos <0,0,0> <256,256,4096>");
    }

    @Test void unload_deletes_each_ledger_uuid_and_removes_the_ledger() {
        new SceneLedger(oarDir).write("Lobby.oar", List.of(
                "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"));

        int deleted = service().unloadScene("Lobby.oar");

        assertThat(deleted).isEqualTo(2);
        assertThat(console.commands).containsExactly(
                "delete object id aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                "delete object id bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        assertThat(new SceneLedger(oarDir).read("Lobby.oar")).isEmpty();
    }

    @Test void unload_with_no_ledger_is_a_silent_no_op_that_reports_zero() {
        int deleted = service().unloadScene("Nowhere.tgz");

        assertThat(deleted).isZero();
        assertThat(console.commands).isEmpty();
    }

    @Test void load_rejects_a_filename_that_does_not_resolve() {
        assertThatThrownBy(() -> service().loadScene("../evil.oar"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(console.commands).isEmpty();
    }

    @Test void a_console_failure_on_merge_propagates_and_writes_no_ledger() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.failLoad = new ConsoleException("boom");

        assertThatThrownBy(() -> service().loadScene("Lobby.oar"))
                .isInstanceOf(ConsoleException.class);
        assertThat(new SceneLedger(oarDir).read("Lobby.oar")).isEmpty();
    }

    @Test void a_repeat_load_of_the_same_archive_within_the_guard_window_is_a_no_op() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));
        SceneRegionService svc = service();

        int first = svc.loadScene("Lobby.oar");
        int repeated = svc.loadScene("Lobby.oar");

        assertThat(first).isEqualTo(1);
        assertThat(repeated).isZero();
        assertThat(console.commands).containsExactly(
                "show object pos <0,0,0> <256,256,4096>",
                "load oar --merge \"" + oarDir.resolve("Lobby.oar").toAbsolutePath() + "\"",
                "show object pos <0,0,0> <256,256,4096>");
    }

    @Test void a_different_archive_within_the_guard_window_still_loads() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "22222222-2222-2222-2222-222222222222"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "22222222-2222-2222-2222-222222222222"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "22222222-2222-2222-2222-222222222222"));
        SceneRegionService svc = service();

        svc.loadScene("Lobby.oar");
        svc.loadScene("Dungeon.oar");

        long loads = console.commands.stream().filter(c -> c.startsWith("load oar ")).count();
        assertThat(loads).isEqualTo(2);
    }

    @Test void the_guard_clears_once_the_window_elapses() {
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));
        console.showOutputs.add(report("11111111-1111-1111-1111-111111111111",
                "33333333-3333-3333-3333-333333333333"));
        AtomicLong now = new AtomicLong(0L);
        SceneRegionService svc = new SceneRegionService(console, new SceneLedger(oarDir),
                new SceneFiles(oarDir.toString()), new ScenePreserver(), now::get);

        svc.loadScene("Lobby.oar");          // t = 0
        now.set(11_000L);
        svc.loadScene("Lobby.oar");          // t = 11000, window elapsed

        long loads = console.commands.stream().filter(c -> c.startsWith("load oar ")).count();
        assertThat(loads).isEqualTo(2);
    }
}