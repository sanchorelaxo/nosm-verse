package com.nosm.elearning.ariadne.scene;

import com.nosm.elearning.ariadne.authoring.SceneFiles;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SceneRegionServiceTest {

    @TempDir
    Path oarDir;

    /** Records every command and feeds scripted `show object pos` output. */
    private static final class FakeConsole implements OpenSimConsole {

        final List<String> commands = new ArrayList<>();
        final List<String> showOutputs = new ArrayList<>();
        int showCalls;
        RuntimeException failLoad;

        @Override public String command(String c) {
            commands.add(c);
            if (c.startsWith("show object pos")) {
                return showOutputs.get(showCalls++);
            }
            if (c.startsWith("load oar")) {
                if (failLoad != null) {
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
}
