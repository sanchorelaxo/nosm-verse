package com.nosm.elearning.ariadne.scene;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SceneLedgerTest {

    @TempDir
    Path dir;

    private SceneLedger ledger() {
        return new SceneLedger(dir);
    }

    @Test void a_written_ledger_reads_back_the_same_uuids_in_order() throws Exception {
        ledger().write("Lobby.oar", List.of("00000000-0000-0000-0000-000000000001",
                "00000000-0000-0000-0000-000000000002"));
        assertThat(ledger().read("Lobby.oar")).containsExactly(
                "00000000-0000-0000-0000-000000000001",
                "00000000-0000-0000-0000-000000000002");
    }

    @Test void a_ledger_that_never_existed_reads_as_empty() {
        assertThat(ledger().read("Nowhere.tgz")).isEmpty();
    }

    @Test void deleting_a_ledger_removes_the_file() throws Exception {
        ledger().write("Lo.tgz", List.of("00000000-0000-0000-0000-00000000000a"));
        assertThat(Files.isRegularFile(ledger().ledgerPath("Lo.tgz"))).isTrue();

        ledger().delete("Lo.tgz");

        assertThat(Files.exists(ledger().ledgerPath("Lo.tgz"))).isFalse();
        assertThat(ledger().read("Lo.tgz")).isEmpty();
    }

    @Test void delete_is_a_no_op_when_the_ledger_is_absent() {
        ledger().delete("Never.tgz"); // must not throw
        assertThat(ledger().read("Never.tgz")).isEmpty();
    }

    @Test void the_ledger_name_drops_only_the_final_archive_suffix() {
        assertThat(ledger().ledgerPath("OAR-WelcomeCenter(1X1).tgz").getFileName().toString())
                .isEqualTo("OAR-WelcomeCenter(1X1).ledger.json");
        assertThat(ledger().ledgerPath("Scene-1.oar").getFileName().toString())
                .isEqualTo("Scene-1.ledger.json");
    }
}
