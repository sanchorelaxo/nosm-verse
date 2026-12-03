package com.nosm.elearning.ariadne.runtime;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The in-world scripts cannot be unit tested here, so these tests pin the two
 * source-level contracts that the reload bugs broke. They are deliberately
 * narrow: each assertion names the line of LSL that must exist (or must not)
 * for the behaviour the primitive is expected to show after a {@code load oar}.
 */
class InWorldScriptContractTest {

    private static String script(String name) {
        for (String candidate : new String[] {
                "../ariadne/lsl/" + name,
                "VERSE/src/ariadne/lsl/" + name,
                "src/ariadne/lsl/" + name }) {
            Path path = Path.of(candidate);
            if (Files.isRegularFile(path)) {
                try {
                    return Files.readString(path);
                } catch (IOException e) {
                    throw new IllegalStateException("cannot read " + path, e);
                }
            }
        }
        throw new IllegalStateException("cannot locate " + name + " from " + Path.of("").toAbsolutePath());
    }

    /** Drop // comments so an assertion can talk about code, not prose. */
    static String code(String source) {
        return source.replaceAll("(?m)//.*$", "");
    }

    /** The body of one LSL event handler, braces included, found by its signature. */
    static String handler(String source, String signature) {
        int start = source.indexOf(signature);
        assertThat(start).as("handler %s is defined", signature).isGreaterThanOrEqualTo(0);
        int depth = 0;
        boolean opened = false;
        for (int i = start; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '{') {
                depth++;
                opened = true;
            } else if (c == '}') {
                depth--;
                if (opened && depth == 0) {
                    return source.substring(start, i + 1);
                }
            }
        }
        throw new IllegalStateException("unterminated handler " + signature);
    }

    @Test
    void the_controller_keeps_its_session_identity_in_the_prim_not_only_in_script_memory() {
        String source = script("controller.lsl");

        assertThat(source)
            .as("the prim description is the only store that survives a load oar")
            .contains("llSetObjectDesc(")
            .contains("llGetObjectDesc(");
        assertThat(source).as("a restore path exists").contains("resumeState(");
    }

    @Test
    void the_active_state_restores_the_session_without_a_click() {
        String source = script("controller.lsl");
        String entry = code(handler(source, "state active\n{\n    state_entry()"));

        assertThat(entry).as("entering active restores the saved node").contains("restoreOrStart(");
        assertThat(source).as("a region restart re-applies the display").contains("CHANGED_REGION_START");
    }

    @Test
    void a_reloaded_prim_shows_a_card_even_when_nothing_was_saved() {
        String source = code(script("controller.lsl"));
        String fallback = handler(source, "restoreFromOwnState() {");

        assertThat(fallback)
            .as("the fallback reads back what the description kept")
            .contains("readState(");
        assertThat(fallback)
            .as("with nothing saved the prim starts a run instead of sitting blank")
            .contains("option_start(NULL_KEY)");
        assertThat(handler(source, "changed(integer change)"))
            .as("a region restart takes the same restore-or-start path")
            .contains("restoreOrStart(");
    }

    @Test
    void the_bracelet_serves_and_stores_the_session_over_a_dedicated_channel() {
        String source = code(script("bracelet.lsl"));

        assertThat(source).as("the bracelet defines its own state channel").contains("G_STATE_CH");
        assertThat(source).as("the bracelet listens on that channel").contains("llListen(G_STATE_CH");
        assertThat(source).as("the bracelet recognizes a state query").contains("BQ|");
        assertThat(source).as("the bracelet answers with its state").contains("BS|");
        assertThat(source).as("the bracelet stores state pushed by the controller").contains("BW|");
        assertThat(source).as("the stored state is mirrored to the object description").contains("llSetObjectDesc(");
    }

    @Test
    void the_controller_asks_the_bracelet_for_state_when_it_restores() {
        String source = code(script("controller.lsl"));
        String restore = handler(source, "restoreOrStart() {");

        assertThat(restore).as("restore asks the bracelet for its session").contains("BQ|");
        assertThat(restore).as("a short wait lets the bracelet answer").contains("llSetTimerEvent(");
        assertThat(source).as("the controller listens on the state channel").contains("llListen(gStateChannel");
    }

    @Test
    void the_controller_adopts_the_bracelet_session_and_resumes_the_node() {
        String source = code(script("controller.lsl"));

        assertThat(source).as("a bracelet reply is recognized").contains("BS|");
        assertThat(source).as("the adopted session is resumed").contains("resumeState(FALSE)");
        assertThat(source.indexOf("BS|"))
            .as("the reply is consumed before the sender key is read")
            .isGreaterThanOrEqualTo(0);
        assertThat(source.indexOf("BS|"))
            .as("the bracelet key must never be read as the learner")
            .isLessThan(source.indexOf("gUserKey = id"));
    }

    @Test
    void the_controller_pushes_new_state_to_the_bracelet_when_it_persists() {
        String source = code(script("controller.lsl"));
        String persist = handler(source, "persistState() {");

        assertThat(persist).as("a saved node is broadcast to the bracelet").contains("BW|");
    }

    @Test
    void a_touch_on_a_restored_controller_refreshes_it_instead_of_restarting_it() {
        String touch = code(handler(script("controller.lsl"), "touch_start(integer num_detected)"));

        assertThat(touch).as("the click must re-render the saved node").contains("resumeState(");
        assertThat(touch)
            .as("the click must not drop the user back to node 1 with a new session")
            .doesNotContain("option_start(");
    }

    @Test
    void the_loading_page_url_has_no_literal_newline() {
        String source = script("controller.lsl");

        assertThat(source)
            .as("a newline inside the URL literal sent dtext%0A...=Updating... to the page")
            .doesNotContain("?dtext\n");
    }

    /**
     * The node response handler. controller.lsl also has a stub
     * http_response inside state load_config that only prints "ignoring", so
     * pick the definition whose body actually parses a node.
     */
    static String nodeResponseHandler(String source) {
        int from = 0;
        while (true) {
            int at = source.indexOf("http_response(key request_id", from);
            if (at < 0) {
                throw new IllegalStateException("no node http_response handler");
            }
            String body = handler(source.substring(at), "http_response(key request_id");
            if (body.contains("parseAssets(body)")) {
                return body;
            }
            from = at + 1;
        }
    }

    @Test
    void the_prim_saves_its_node_before_the_node_runs_its_scene_swap() {
        // A scene asset makes the app snapshot the region while the controller
        // is still waiting on the response. If the write happens afterwards the
        // snapshot carries the previous node (or nothing), and the merge puts
        // that stale prim back: the click resets the state it was supposed to keep.
        String body = nodeResponseHandler(script("controller.lsl"));

        assertThat(body.indexOf("persistState();"))
            .as("persistState() must run inside http_response")
            .isGreaterThanOrEqualTo(0);
        assertThat(body.indexOf("persistState();"))
            .as("the node is written to the prim before any scene swap can be issued")
            .isLessThan(body.indexOf("scene_issueSwap("));
    }

    @Test
    void a_restored_node_shows_its_card_without_rerunning_the_scene_swap_it_carries() {
        // Node 1 carries the arrival scene. Restoring it automatically used to
        // re-issue that swap, which re-captured the prim, which restored node 1:
        // an endless swap loop with the region reloading every few seconds.
        String source = code(script("controller.lsl"));

        assertThat(source).as("a restore flag exists").contains("gRestoring");
        assertThat(handler(source, "resumeState(integer startIfEmpty) {"))
            .as("a saved session renders as a restore")
            .contains("gRestoring = TRUE");
        assertThat(handler(source, "option_start(key id) {"))
            .as("a fresh start is not a restore, so node 1 may still load its scene")
            .contains("gRestoring = FALSE");

        String body = nodeResponseHandler(source);
        assertThat(body.indexOf("gRestoring"))
            .as("the scene action is guarded by the restore flag")
            .isGreaterThanOrEqualTo(0);
        assertThat(body.indexOf("gRestoring"))
            .as("the guard runs before the swap is issued")
            .isLessThan(body.indexOf("scene_issueSwap("));
    }

    @Test
    void reset_and_hardreset_clear_the_bracelet_and_the_prim_state() {
        // A reset must be a clean break, not a re-adoption of the stale session.
        // The bracelet is the authoritative store: if it keeps the old scene-node
        // session, the controller re-adopts it on the next boot and re-fires the
        // node's scene swap, so the run cannot be stopped with reset/hardreset.
        String source = code(script("controller.lsl"));

        assertThat(source).as("the controller sends a clear to the bracelet")
            .contains("llRegionSay(gStateChannel, \"BC|\")");
        assertThat(source).as("the prim's own saved state is cleared too")
            .contains("llSetObjectDesc(\"\")");
        assertThat(source.indexOf("llRegionSay(gStateChannel, \"BC|\")"))
            .as("both reset and hardreset clear the bracelet")
            .isLessThan(source.lastIndexOf("llRegionSay(gStateChannel, \"BC|\")"));
    }

    @Test
    void the_bracelet_forgets_its_session_when_the_controller_clears_it() {
        String source = code(script("bracelet.lsl"));

        assertThat(source).as("the bracelet recognizes a clear command").contains("BC|");
        assertThat(source).as("clearing wipes the in-memory session").contains("gState = \"\"");
        assertThat(source).as("clearing wipes the mirrored description").contains("llSetObjectDesc(\"\")");
    }

    @Test
    void the_relay_builds_a_parcel_media_list_the_sim_accepts() {
        String source = script("media_relay.lsl");

        assertThat(source)
            .as("OpenSim reads SIZE as two integers; one integer makes it cast a string to int")
            .contains("PARCEL_MEDIA_COMMAND_SIZE, 1024, 768")
            .doesNotContain("PARCEL_MEDIA_COMMAND_SIZE, 0");
    }

    @Test
    void the_relay_replays_its_last_url_after_a_reload() {
        String source = script("media_relay.lsl");

        assertThat(source).contains("llSetObjectDesc(").contains("CHANGED_REGION_START");
        assertThat(handler(source, "state_entry()")).contains("replay");
    }

    @Test
    void a_node_with_several_scenes_stacks_them_all_as_a_merge() {
        // Several scene assets on one node must load together in merge mode,
        // never one displacing the others. The controller collects them into a
        // queue and re-fires them one at a time with displace=false.
        String source = code(script("controller.lsl"));

        assertThat(source).as("scenes queue instead of firing immediately")
            .contains("gSceneQueue += [want]");
        assertThat(source).as("committed scenes are remembered as a set")
            .contains("gLoadedScenes");
        assertThat(source).as("every queued scene merges, whatever its flag")
            .contains("scene_issueSwap(llList2String(gSceneQueue, 0), FALSE)");
    }

    @Test
    void a_lone_displace_scene_removes_every_predecessor() {
        // Only a single-scene node honours displace; a full displacement load
        // wipes the region, so the tracked set must reset to just that scene.
        String source = code(script("controller.lsl"));

        assertThat(source).as("a lone scene still reads its displace flag")
            .contains("nScenes == 1");
        assertThat(source).as("a displacement load forgets the earlier scenes")
            .contains("gLoadedScenes = [gSceneNext]");
        assertThat(source).as("the merge-versus-displace choice is explicit")
            .contains("leadDisplace");
    }

    @Test
    void the_controller_scopes_node_fetches_to_the_map_chosen_at_the_booth() {
        // A per-learner map: the booth announces its slug and every later node
        // fetch goes to /api/map/<slug>/node/<id> instead of the legacy base,
        // which always resolves the catalog's current map.
        String source = script("controller.lsl");

        assertThat(source).as("the map slug global exists")
            .contains("string gMapSlug = \"\"");
        assertThat(source).as("a helper builds the scoped url")
            .contains("string nodeURL(string node)");
        assertThat(source).as("the scoped route replaces the legacy base when a slug is set")
            .contains("http://127.0.0.1:8080/ariadne/api/map/");
    }

    @Test
    void the_controller_adopts_a_map_from_the_booth_before_reading_the_sender_as_the_learner() {
        // The booth's key must never be recorded as the learner, so the map=
        // branch runs before gUserKey = id grabs the sender.
        String source = code(script("controller.lsl"));

        assertThat(source.indexOf("llSubStringIndex(msg, \"map=\") == 0"))
            .as("map= is a recognized command")
            .isGreaterThanOrEqualTo(0);
        assertThat(source.indexOf("llSubStringIndex(msg, \"map=\") == 0"))
            .as("the map pick is consumed before the sender becomes the learner")
            .isLessThan(source.indexOf("gUserKey = id"));
    }

    @Test
    void the_controller_reads_and_persists_the_map_slug_in_the_prim_description() {
        // The slug rides the description as a 4th field, but a legacy 3-field
        // line must still parse (empty slug), so old prims keep restoring.
        String source = code(script("controller.lsl"));

        assertThat(source).as("a saved state carries a slug slot")
            .contains("return [\"\", \"\", \"\", \"\"]");
        assertThat(source).as("a legacy 3-field line is tolerated with an empty slug")
            .contains("parts += [\"\"]");
        assertThat(handler(source, "persistState() {")).as("the chosen slug is written with the session")
            .contains("gMapSlug");
    }

    @Test
    void the_regbooth_offers_the_published_maps_and_pages_them() {
        String booth = script("regbooth.lsl");

        assertThat(booth).as("the booth lists the published maps").contains("/api/maps");
        assertThat(booth).as("a page size caps the dialog").contains("gPageSize");
        assertThat(booth).as("the picker can page forward").contains("next");
        assertThat(booth).as("the picker can page back").contains("prev");
    }

    @Test
    void the_regbooth_emits_the_chosen_slug_on_the_controller_channel() {
        String booth = code(script("regbooth.lsl"));

        assertThat(booth).as("the chosen map is announced to the controller")
            .contains("llRegionSay(gPIVOTEChannel, \"map=\"");
        assertThat(booth).as("the booth shares the controller's pivote channel")
            .contains("687686");
    }

    @Test
    void the_bracelet_gives_a_notecard_like_every_other_inventory_asset() {
        // SLNotecard is documented in README's asset-type table but was never
        // dispatched, so a notecard asset reached the bracelet and did nothing.
        String source = code(script("bracelet.lsl"));
        String assign = handler(source, "assignSL(string type, string name, string val) {");

        assertThat(assign).as("the notecard type is dispatched").contains("type == \"SLNotecard\"");
        assertThat(assign).as("a notecard is given through the shared giver")
            .contains("giveItem(name, \"notecard\")");
    }

    @Test
    void the_bracelet_reports_an_asset_missing_from_its_content_tab() {
        // llGiveInventory fails silently when the item is not in the prim, which
        // looks identical to a broken delivery. The giver must check first and
        // tell the owner which item is missing.
        String source = code(script("bracelet.lsl"));
        String giver = handler(source, "integer giveItem(string item, string what) {");

        assertThat(giver).as("the item is checked before giving").contains("llGetInventoryType(");
        assertThat(giver).as("a missing item is reported to the owner").contains("llInstantMessage(");
        assertThat(giver).as("the giver tells the caller whether it worked").contains("return FALSE");
    }

    @Test
    void the_bracelet_fires_a_particle_burst_instead_of_a_placeholder() {
        String source = code(script("bracelet.lsl"));
        String assign = handler(source, "assignSL(string type, string name, string val) {");

        assertThat(assign).as("the particle type is still dispatched")
            .contains("type == \"SLParticleSystem\"");
        assertThat(assign).as("the particle type actually emits")
            .contains("llParticleSystem(");
    }
}
