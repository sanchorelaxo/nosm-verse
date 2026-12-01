package com.nosm.elearning.ariadne.authoring;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * The import surface of the authoring API: {@code POST /api/authoring/import}
 * takes a file name and its text and carries an existing OLab map into the
 * store as a fresh draft, answering 201 with an {@link ImportReport}. The file
 * name chooses the parser (a {@code .xml} name is a legacy labyrinth, anything
 * else is an OLab4 JSON export); a JSON syntax error is a 422 that names the
 * line and column, and a duplicate slug is the store's 409. {@code dryRun=true}
 * answers 200 with the report and creates nothing.
 *
 * <p>Auth is deferred to a later slice, so this route is open, exactly as the
 * other authoring routes are.
 */
@RestController("authoringImportController")
@RequestMapping("/api/authoring")
public class ImportController {

    private final MapStore store;
    private final ObjectMapper mapper = new ObjectMapper();
    private final OLabImporter importer = new OLabImporter();

    public ImportController(MapStore store) {
        this.store = store;
    }

    @PostMapping("/import")
    public ResponseEntity<ImportReport> importMap(@RequestBody ImportRequest body) {
        boolean dryRun = Boolean.TRUE.equals(body.dryRun());

        OLabImporter.ParsedGraph graph;
        String fileName = body.fileName() == null ? "" : body.fileName().toLowerCase(Locale.ROOT);
        if (fileName.endsWith(".xml")) {
            graph = importer.importLegacyXml(body.content());
        } else {
            graph = importer.importJson(parseJson(body.content()));
        }

        ImportReport report = importer.materialize(store, graph, dryRun);
        HttpStatus status = dryRun ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(report);
    }

    /** Parses the export text, turning a syntax error into a 422 that names its position. */
    private JsonNode parseJson(String content) {
        try {
            return mapper.readTree(content);
        } catch (JsonProcessingException e) {
            JsonLocation location = e.getLocation();
            String line = location == null ? "?" : String.valueOf(location.getLineNr());
            String column = location == null ? "?" : String.valueOf(location.getColumnNr());
            throw AuthoringException.unprocessable(
                    "the file is not valid JSON at line " + line + " and column " + column);
        }
    }

    /** The body of {@code POST /api/authoring/import}. */
    public record ImportRequest(String fileName, String content, Boolean dryRun) {
    }
}
