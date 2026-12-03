package com.nosm.elearning.ariadne.authoring;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The static asset editor is served from {@code static-locations} and builds its
 * asset-type selector from the corpus types endpoint rather than a hardcoded
 * list, plus the scene-file picker plumbing. A smoke test only: it checks the
 * page is reachable and contains the markers the conditional select depends on,
 * not the browser behaviour.
 */
@SpringBootTest(properties = {
    "ariadne.store=inmemory",
    "ariadne.settings.file=target/test-settings.json",
    "ariadne.oar.dir=target/test-oar"
})
@AutoConfigureMockMvc
class AssetEditorPageTest {

    @Autowired MockMvc mvc;

    @Test
    void the_type_selector_is_built_from_the_corpus_not_hardcoded() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
           .andExpect(content().string(containsString("id=\"assetType\"")))
           .andExpect(content().string(containsString("id=\"sceneValue\"")))
           .andExpect(content().string(containsString("/api/authoring/scene-files")))
           // The options come from the corpus via the endpoint, so the page
           // carries no fixed type list to drift away from the library.
           .andExpect(content().string(containsString("/api/authoring/asset-types")))
           .andExpect(content().string(containsString("function loadAssetTypes")))
           .andExpect(content().string(not(containsString("option value=\"SLAnimation\""))))
           .andExpect(content().string(containsString("id=\"sceneDisplace\"")));
    }

    @Test
    void the_value_field_offers_a_library_picker_that_the_server_labels() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("id=\"libraryValue\"")))
           .andExpect(content().string(containsString("/api/authoring/asset-library")))
           .andExpect(content().string(containsString("view.kind === 'collections'")))
           .andExpect(content().string(containsString("e.kind === 'collections'")))
           .andExpect(content().string(containsString("unzipped packs and")))
           .andExpect(content().string(containsString("id=\"libraryPreview\"")))
           .andExpect(content().string(containsString("/api/authoring/asset-image")));
    }

    @Test
    void serves_the_publish_gear_and_node_link_edit_controls() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("id=\"settingsLink\"")))
           .andExpect(content().string(containsString("id=\"publishBtn\"")))
           .andExpect(content().string(containsString("id=\"nodeTitle\"")))
           .andExpect(content().string(containsString("id=\"nodeText\"")))
           .andExpect(content().string(containsString("id=\"nodeType\"")))
           .andExpect(content().string(containsString("id=\"nodeSave\"")))
           .andExpect(content().string(containsString("id=\"linksList\"")))
           .andExpect(content().string(containsString("id=\"linkLabel\"")))
           .andExpect(content().string(containsString("id=\"linkTarget\"")))
           .andExpect(content().string(containsString("id=\"addLinkBtn\"")));
    }

    @Test
    void the_node_text_editor_is_a_rich_text_control_from_the_vendored_copy() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("vendor/quill/quill.min.js")))
           .andExpect(content().string(containsString("vendor/quill/quill.snow.css")))
           .andExpect(content().string(containsString("new Quill('#nodeText'")))
           .andExpect(content().string(containsString("quill.root.innerHTML")))
           // the build is offline hermetic: the page reaches no CDN at runtime
           .andExpect(content().string(not(containsString("cdn."))));
    }

    @Test
    void the_3d_legend_derives_its_asset_colors_from_the_corpus() throws Exception {
        mvc.perform(get("/tree3d.js"))
           .andExpect(status().isOk())
           // One list, one source: the legend reads the corpus types endpoint
           // instead of carrying its own color map that drifts.
           .andExpect(content().string(containsString("/api/authoring/asset-types")))
           .andExpect(content().string(containsString("function assetColor")))
           .andExpect(content().string(not(containsString("SLAnimation:"))));
    }

    @Test
    void the_type_selector_shows_the_plain_type_name() throws Exception {
        mvc.perform(get("/asset-editor.html"))
           .andExpect(status().isOk())
           // A folder-less type is an ordinary choice to the author, so the
           // page does not annotate it.
           .andExpect(content().string(not(containsString("(no folder)"))));
    }

    @Test
    void a_satellite_is_labelled_with_the_asset_name_not_its_type() throws Exception {
        mvc.perform(get("/tree3d.js"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("function assetLabel")))
           // A Bundle or an unnamed Scene carries no name, so the sphere falls
           // back to the file the value points at, never to the bare type.
           .andExpect(content().string(containsString("truncate(assetLabel(asset)")))
           .andExpect(content().string(containsString("assetLabel(obj.userData.asset)")))
           .andExpect(content().string(not(containsString("asset.name || asset.type"))));
    }

    @Test
    void the_vendored_quill_bundle_is_served_from_the_static_root() throws Exception {
        mvc.perform(get("/vendor/quill/quill.min.js"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString("Quill")));
        mvc.perform(get("/vendor/quill/quill.snow.css"))
           .andExpect(status().isOk())
           .andExpect(content().string(containsString(".ql-toolbar")));
    }
}
