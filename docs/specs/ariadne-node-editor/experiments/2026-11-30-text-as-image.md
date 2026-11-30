# Text as an image: bypassing the 67 character media budget

Date: 2026-11-30
Status: experiment complete, spec delta proposed, not implemented
Machine: sanchopop, ImageMagick 7.1.2-18 (Pango enabled), ffmpeg 8.0.1

## 1. The constraint, exactly as it is written

`VERSE/src/ariadne/lsl/controller.lsl:859-864`:

```lsl
option_text() {
    sendChatCommand(gMediaCh, gQSParserPageURL + "?dtext="
    + llGetSubString(llEscapeURL(localtext), 0, 66)+"&doptions="
    + llEscapeURL(llList2CSV(gOptions)));
}
```

The 67 is a substring bound applied after `llEscapeURL`. A space costs three
characters. So the budget is 67 escaped characters, which is roughly 29 plain
alphanumeric characters once punctuation and spaces are counted. A sentence
like "Mr Bell is pale and sweating. He clutches his chest." is 52 plain
characters and 74 escaped characters, so it is already over budget.

## 2. The controller already has a URL path with no budget

Reading the controller changed the shape of this question. The text page and
the media URL are separate paths on the same channel:

- `sendChatCommand(integer channel, string cmd)` at line 624. When the channel
  is `gMediaCh`, it calls `setSharedMediaUrl(cmd)` and then `llSay(channel, cmd)`.
  There is no `llEscapeURL`, no `llGetSubString`, and no 67 character bound.
- `assignSL()` at line 243 routes `VPDImage`, `VPDMedia`, `SLGoogleAPIImage`,
  `SLGoogleAPIHTML` and `SLAmazonMapImage` to that path with the raw URL.
- `option_media()` at line 866 already prefers `gNodeImage` over `gNodeMedia`
  and sends the winner to `gMediaCh`.

So "param becomes a URL to an ad-hoc image" needs no new LSL vocabulary. The
server emits an asset of type `VPDImage` whose value is the image URL, and the
controller sends it to the media face.

Two real defects found on the way:

1. `VPDImage` is caught by the generic branch at line 246, which sends the URL
   and then jumps out at line 250. The `VPDImage` branch at line 253 that sets
   `gNodeImage` is unreachable. `gNodeImage` is therefore never assigned, and
   `option_media()` never has an image to fall back to.
2. The media URL is fetched by the viewer's embedded browser, not by the
   region host. A URL of `http://127.0.0.1:8080/...` resolves on the player's
   machine, not on the sim. Any generated image URL must use a host the
   player can reach.

Message size is not the limit either: `llSay` carries 1024 bytes and a
cache-busted image URL is about 36 characters. For reference, 36 characters
raw becomes 48 characters if every separator is escaped, which still fits in
the 67 character text budget. The URL is not the problem the text page has.

## 3. Prototype

`experiments/render_node_text.sh` renders a plain text file into square pages
and one looping GIF:

1. Reflow: single newlines become spaces, blank lines become paragraph breaks,
   and Pango does the wrapping.
2. Measure one line height at the chosen point size, take
   `lines = floor((canvas - 2*margin) / line_height)`, then balance: with
   `total_lines` lines and `pages = ceil(total_lines / lines)`, each page takes
   `ceil(total_lines / pages)` lines. Filling every page to the brim and
   leaving the remainder on the last one produced a three page story with a
   final page holding three lines. Balancing gives 10, 10 and 8.
3. Composite each slice onto a flat dark canvas, stamp the page counter and an
   optional node title, then assemble the pages as a GIF with a fixed dwell.

Pango markup is disabled with `-define pango:markup=false`. Without it, node
text containing `&` aborts the render with "Entity did not end with a
semicolon", and text containing `<b>` is interpreted as markup. That is both a
crash and an injection path. See `assets/markup-literal.png`.

## 4. Measured results

Test narrative: 870 characters, two paragraphs, a clinical handover. Canvas
square, 64 px margin, six seconds per page, GIF output.

| width | point size | font    | pages | chars/page | GIF bytes | render wall |
|-------|------------|---------|-------|------------|-----------|-------------|
| 512   | 20         | regular | 3     | 290        | 79,843    | 0.39 s      |
| 1024  | 32         | regular | 2     | 435        | 154,724   | 0.94 s      |
| 1024  | 40         | regular | 3     | 290        | 208,898   | 1.08 s      |
| 1024  | 40         | bold    | 3     | 290        | 182,113   | 1.15 s      |
| 1024  | 56         | regular | 5     | 174        | 336,704   | 2.41 s      |
| 2048  | 80         | regular | 3     | 290        | 503,285   | 3.62 s      |
| 2048  | 40         | regular | 1     | 870        | 163,629   | 1.19 s      |

Line height is 1.84 times the point size for DejaVu Sans (24 to 45 px, 40 to
74 px, 56 to 102 px), which is what makes the page arithmetic exact.

A 308 character paragraph renders as one page at 1024/40 bold, 63,875 bytes.

Rows measured before page balancing; balancing only moves lines between pages,
so page counts hold and sizes move by under one percent (the bold row was
re-measured after the change).

## 5. Legibility

Media on a prim is drawn in the viewer's browser at whatever size the face
occupies on screen: roughly 470 px per metre at two metres in a 1080p viewer,
and 235 px per metre at four metres. So a one metre face is about 400 px wide
close up and about 250 px at conversational distance.

- At 400 px simulated width, 40 pt on a 1024 canvas is fully readable.
- At 256 px simulated width, 40 pt bold is readable; 40 pt regular is
  marginal and 32 pt regular loses thin strokes. Bold is the right default.
  See `assets/legibility-at-256.png`.
- Resolution only matters for sharpness at large apparent sizes. At 900 px,
  512 renders visibly soft, 1024 and 2048 are both crisp.
  `assets/node12-page1-1024.png` and `assets/node12-page1-256.png`.
- Header and footer labels need about 0.75 of the body size to survive at
  256 px. At 0.55 they are decoration.
- Long unbroken tokens do not overflow: Pango breaks them at separators.

## 6. The setting the user asked for

Resolution is only half of the knob. On a fixed face, the ratio of point size
to canvas width decides how big the type looks, and the canvas width only
decides how sharp it can be. Two independent values, so two settings, plus
the dwell time and the base URL the player must be able to reach.

New keys, same shape as `maxOptions` and `sessionTtlMinutes`:

```xml
<setting name="textImageMode" value="auto"/>
<setting name="textImageWidth" value="1024"/>
<setting name="textImageScale" value="medium"/>
<setting name="textImageSeconds" value="6"/>
<setting name="mediaBaseUrl" value="http://100.64.12.7:8080/ariadne"/>
```

- `textImageMode`: `off`, `auto`, `always`. `off` keeps the 67 character
  refusal exactly as today. `auto` renders an image only when the escaped
  text does not fit. `always` renders every node, which is uniform but costs a
  render per node.
- `textImageWidth`: `512`, `1024`, `2048`. Default 1024. 512 only for small
  faces or distant viewing; 2048 for wall displays or very close viewing.
- `textImageScale`: `small`, `medium`, `large`, mapping to point size as a
  fraction of width: 0.031 (32/1024), 0.039 (40/1024), 0.055 (56/1024). Default
  `medium`. Small holds about 435 characters per page, medium about 290,
  large about 174.
- `textImageSeconds`: 3 to 30, default 6, dwell per page in the GIF.
- `mediaBaseUrl`: absolute http or https, no trailing slash. This is the host
  the viewer fetches from, so `127.0.0.1` and `localhost` are refused at
  save time with a message saying the player cannot reach it.

Rendering consequence: page count follows `ceil(chars / capacity)`, so the
settings decide file size. At medium with 1024 the worst realistic node
(about 900 characters) is a three page GIF of 182 KB and 1.1 s of server CPU,
rendered once per revision and cached.

## 7. Costs, and where the image loses

- Text is no longer selectable, searchable or readable by a screen reader.
  Keep the text page for short nodes, so the common case stays text.
- The URL must be reachable from every player's machine. This is the same
  constraint the existing media assets already carry, but it is now on the
  critical path for the node text.
- Disk and CPU: cache keyed by node revision plus a hash of the render
  settings. Unpublished revisions must delete their renders.
- Non-Latin scripts need a font that covers them. DejaVu covers Latin, Greek
  and Cyrillic; CJK needs a separate font and a font setting.
- A GIF loops forever by default. That is right for a paged narrative and
  wrong for a long one, where it should stop on the last page
  (`-loop 1` in ImageMagick means play twice; the exact count needs testing
  per viewer).
- Dropping `-layers Optimize` produced full size frames and a smaller file
  here (182 KB versus 223 KB), so the pages are plain full frames and every
  renderer can draw them.

## 8. Recommendation

Adopt the image path for text over budget, keep the text page for text under
it. Set `textImageMode` to `auto`, `textImageWidth` to `1024`,
`textImageScale` to `medium` and `textImageSeconds` to `6`. Bold face,
`pango:markup=false`, full frames, no GIF optimisation.

The strongest evidence for this direction is not the character count. It is
that the controller already speaks URL on the media channel with no escaping
and no truncation, so the image path removes a bug surface rather than adding
one, and the 1024 canvas at 40 pt bold is demonstrably readable at the size a
one metre face actually occupies.

First concrete step: add the five settings keys and their validation to the
settings store and page, with `textImageMode` defaulting to `off` so the
current contract stays green until the renderer lands behind it.

## 9. Spec deltas

Applied with this experiment:

- `README.md` section 5: the five settings keys, their ranges and defaults,
  and the rule that the 67 character truncation stays compiled into the
  controller while the `textImage*` keys are server side settings.
- `features/13-instance-settings.feature`: eight scenarios covering the key
  ranges, the closed value sets, the loopback refusal and the rule that a
  render setting never rewrites a published revision.
- `features/03-node-authoring.feature` and
  `features/07-validation-and-publish.feature`: the long text refusal is
  conditioned on `textImageMode` being `off`, and a matching scenario accepts
  the same text when the mode is `auto`.

Still open when the renderer lands:

- `features/05-ariadne-assets.feature`: the generated page image is a
  `VPDImage` asset the publisher creates, not one a human attaches.
- `features/08-runtime-xml-contract.feature`: the asset value is an absolute
  URL under `mediaBaseUrl`, keyed by node revision so a republish busts the
  viewer cache.
- `controller.lsl`: the unreachable `VPDImage` branch at line 253, and the
  missing `gNodeImage` assignment, both described in section 2.
