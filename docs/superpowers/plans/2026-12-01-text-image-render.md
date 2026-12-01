# Text-to-Image Render

## Context
The controller shows node text on a parcel media page capped at 67
characters. Long text truncates in-world. The instance already exposes five
server-render settings (`textImageMode`, `textImageWidth`, `textImageScale`,
`textImageSeconds`, and `mediaBaseUrl`), but no renderer exists behind them.
This plan adds a server-side Java2D renderer that turns a node into a 4:3 PNG
card (title + fitted body text + numbered links, two columns above three
links), bakes that image into the published revision, carries it to the
controller through the node XML, and upgrades the asset editor's node text to
a rich text control backed by a sanitizer. Node text is stored as a string of
sanitized markup, so there is no schema migration, only content-shape and
document-size rules to keep.

Decisions locked in this plan:
- Render engine is Java2D (JDK `java.awt`, headless). No external
  ImageMagick or burst dependency; the build stays offline-hermetic.
- Image is 4:3 (width from `textImageWidth`, height = width * 3 / 4),
  matching the controller's 1024x768 media face.
- Render happens at publish time; the image URL is recorded on the published
  revision. Render settings affect only revisions published after the change.
- Rich text is a safe HTML subset (b, strong, i, em, u, br, p, ul, ol, li,
  span[style=color]). Everything else is stripped, never executed.
- When `textImageMode` is `off`, the existing 67-character budget stays, but
  runs against the plain-text strip of the markup.
- `textImageSeconds` rides on the `<textImage>` element, so the controller
  needs no extra settings round-trip.

Spec of record: docs/specs/ariadne-node-editor/features/16-text-image-render.feature.

## Task 1: Rich text model and sanitizer
Goal: a Java `RichText` type that sanitizes node text to the safe subset and
parses it into styled runs the renderer can draw.
Files:
- add `src/ariadne4j/.../render/RichText.java` (sanitize + parse).
- add `src/ariadne4j/.../render/RichTextTest.java`.

Steps:
1. Write RichTextTest cases: strips script/onclick/unknown tags; keeps
   b/strong/i/em/u/br/p/ul/ol/li/span[color]; normalises whitespace and
   self-closing tags; passes plain text through unchanged.
2. Implement sanitize() with a whitelist, then parse() into
   `List<Inline(text, bold, italic, underline, color, blockBreak, listItem,
   listOrdered)>`.
3. Mirror the README example (markup in, markup with only safe tags out).

Independent test: RichTextTest green in isolation.

## Task 2: Text card renderer
Goal: Java2D rendering of a title + fitted body + numbered links into a
4:3 BufferedImage.
Files:
- add `src/ariadne4j/.../render/TextCardRenderer.java`.
- add `src/ariadne4j/.../render/TextCardRendererTest.java`.

Steps:
1. Test: output dimensions equal (width, width * 3 / 4) for each legal width.
2. Test: body auto-fit never overflows the card bounds (measure text metrics);
   glyph aspect stays 1:1 (no stretch).
3. Test: <= 3 links draw in one column; > 3 draw in two columns.
4. Test: scale presets (small/medium/large) change the starting point size but
   fit still clamps.

Independent test: TextCardRendererTest green in isolation.

## Task 3: Publish-time render and node XML contract
Goal: render each node that has image mode on at publish, store the PNG in the
instance image store keyed by node id + revision, record the URL, and emit a
`<textImage src seconds>` element from the node XML.
Files:
- add `src/ariadne4j/.../render/TextImageService.java` (render + write + url),
  `render/TextImageConfig.java` (the `TextImageService` bean and the
  `/images/text/**` resource handler over the instance image store).
- add `src/ariadne4j/.../authoring/TextImagePublisher.java` (settings + snapshot
  to cards, called by the publish route).
- edit `src/ariadne4j/.../runtime/NodeXmlWriter.java` (new element),
  `runtime/NodeView.java` and `runtime/TextImage.java` (the element's model),
  `runtime/NodeContractController.java` (emit it when the mode is on),
  `authoring/AriadneNodeLibrary.java` (suffix each served node with its url),
  `authoring/PublishController.java`, `authoring/StoreConfiguration.java`.
- tests: `TextImageServiceTest`, `TextImagePublisherTest`, the writer test, the
  library test and the end-to-end `runtime/TextImageContractTest`.

Steps:
1. Contract test first: given a node with a text image, the writer emits
   `<textImage src="..." seconds="N"/>` and the content element is unchanged;
   with image mode off, no textImage element appears.
2. Implement the service (render once per publish, persist path
   `images/text/<slug>/<nodeId>-<rev>.png`, return url relative to the static
   root), then wire the publish path to record the url on the revision.
3. Verify a render-setting change does not rewrite an already-published image.

Delivered decisions (as built):
- The url is NOT stored on the snapshot. `AriadneNodeLibrary` derives it from
  `(slug, nodeId, revision)` by asking `TextImageService.url(...)`, which answers
  from the filesystem. That survives a restart, needs no schema change, and
  makes "mode off" mean "no url" with no extra state. The plan's "record the
  url on the revision" step is met by this derivation instead.
- The element is emitted only when the served node has a url AND the mode in
  force is not `off`, both read per request like `maxOptions`.
- `TextImage` (src, seconds) is passed to the writer as an explicit argument:
  the 3-arg `toXml` delegates with `TextImage.none()`, so slice-1 call sites and
  tests are untouched. `NodeView` gained a trailing `textImageUrl` component.
- The card carries the node's visible links in order, hidden ones excluded;
  conditions are session state, so they are not applied at publish time.
- `TextScale.of(String)` maps the settings value to a preset, defaulting to
  MEDIUM so a misspelled value still renders.

Independent test: writer + contract + service tests green in isolation;
publishing a two-node map yields two PNGs on disk.

## Task 4: Text length and the 67-character gate
Goal: bound node text length and make the legacy budget run on stripped text.
Files:
- new `src/ariadne4j/.../authoring/TextBudget.java` (the shared budget + write
  sanitizer, so the controller and the validator cannot drift apart).
- edit `src/ariadne4j/.../authoring/MapValidator.java`.
- edit `src/ariadne4j/.../authoring/NodeController.java`.
- tests: `NodeAuthoringControllerTest.java`, `MapValidatorTest.java`.

Steps:
1. Test: text over 4000 chars is refused with "the text is too long", in every
   mode (the image mode lifts the 67 character budget, never the hard limit).
   The validator carries it as the fault `text-over-limit`.
2. Test: with image mode off, the 67-char check runs against tag-stripped
   text (markup does not eat the budget); with image mode on, no budget check.
3. Test: unsafe markup is stripped before it is stored ("Hello
   <script>alert(1)</script> <b onclick="x">world</b>" stores as
   "Hello  <b>world</b>"), so the sanitize step happens before the budget is
   measured and every later reader sees the safe text.

The controller's text path is now `checkedText(...)`: sanitize, then the hard
limit, then the 67 budget, and the sanitized value is what reaches the store.

Independent test: validator + controller tests green.

## Task 5: Rich text editor in the asset editor
Goal: replace the node content textarea with a rich text control that emits
the safe subset and saves sanitized content.
Files:
- edit `src/ariadne/server/asset-editor.html` (contenteditable + toolbar).
- extend `AssetEditorPageTest.java` markers if it asserts on the textarea.

Editor library decision (user 2026-12-01): use Quill first; if Quill proves a
hassle (bundling, sanitizer integration, or offline), fall back to TinyMCE.
The build is offline-hermetic, so whichever library is chosen must be vendored
locally under the static root, not pulled from a CDN at runtime.

Steps:
1. Add a toolbar (bold, italic, underline, colour, list) and a
   contenteditable area bound to node text; serialize to the safe subset on
   save.
2. Assert the page diagnostics still surface the node content control id and
   the new toolbar ids.

Done 2026-12-01:
- Quill 2.0.3 vendored at `src/ariadne/server/vendor/quill/` (min js, snow css,
  LICENSE, VENDOR.md with both sha256 values). No runtime CDN: the page test
  fails if `cdn.` appears in the page.
- `#nodeText` is a `div` driven by `new Quill('#nodeText', ...)`; the toolbar is
  bold, italic, underline, colour, ordered/bullet list, clean.
- `nodeTextHtml()` returns `''` for an empty editor instead of Quill's
  `<p><br></p>`, and `setNodeTextHtml()` re-imports stored markup through
  `quill.clipboard.convert`, so what the editor shows is deltas, not raw HTML.
- Live round trip on port 8091 found the sanitizer did not absorb Quill's
  output. `RichText.sanitize` now:
  * writes one break between blocks instead of an unconditional leading `<br/>`;
  * stores `strong`/`em` as `b`/`i`;
  * stores a list as the kind its items name, so `<ol data-list="bullet">`
    becomes `<ul>`;
  * drops a close tag whose element was dropped, so the `ql-ui` span's `</span>`
    no longer closes the enclosing `li`;
  * reads `rgb()`/`rgba()` colours and stores them as `#rrggbb`.
- Verified live: the editor saved
  `Mr Bell is <b>pale</b> and sweating.<br/>Breathless.` and the API stored
  `Mr Bell is <b>pale</b> and sweating.<br/><ul><li>Breathless.</li><li><span style="color:#e60000">Red flag.</span></li></ul>`
  from Quill's raw markup; reloading the node shows two bullets and the red
  item again.

Independent test: AssetEditorPageTest green; a manual save round-trip stores
markup (then Task 1's sanitizer trims it).

## Task 6: controller.lsl presents the image
Goal: parse `<textImage src seconds>` and present the image on the media face
for the recorded seconds instead of the 67-character page.
Files:
- edit `src/ariadne/lsl/controller.lsl` (parseFeed + option_text).
- mirror in the LSL contract test and the ariadne-engine skill's dispatch
  notes.

Steps:
1. Parse a `textImage` child into `gTextImage` and `gTextImageSeconds`.
2. In option_text, when gTextImage != "" set the media face to the image url
   and hold for the seconds; otherwise keep the existing 67-character path.
3. Update the ariadne-engine skill dispatch notes to document the new element.

Independent test: LSL contract/grep assertion that parseFeed reads `textImage`
and option_text branches on it; no LSL compiler available, so this is a
contract mirror, not a simulated compile.

## Out of scope
- No AI image generation; textImageMode is the selector for this renderer.
- No change to option prim rezzing or the chat `option=N` interaction path;
  the image is display-only and its numbered rows match those options.
