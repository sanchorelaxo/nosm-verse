# Vendored three.js

Copied verbatim from the local checkout at `/home/rjodouin/Documents/git/three.js`
(revision `181dev`, commit 61f467b). No CDN, no npm — the app serves these files itself.

| File               | Source in upstream repo                    |
|--------------------|--------------------------------------------|
| `three.module.js`  | `build/three.module.js`                    |
| `three.core.js`    | `build/three.core.js` (imported by three.module.js) |
| `OrbitControls.js` | `examples/jsm/controls/OrbitControls.js`   |
| `LICENSE`          | `LICENSE` (MIT)                            |

`asset-editor.html` maps the bare specifier `three` to `./vendor/three/three.module.js`
and `three/addons/` to `./vendor/three/` via an import map, so `OrbitControls.js`'s
`import { ... } from 'three'` resolves locally.

IMPORTANT: the `./` prefix on both import-map values is REQUIRED. Flatpak Brave
(Chromium 158) rejects a mapping whose value has no leading `./` or `/` with
`Failed to resolve module specifier "three" ... blocked by a null value`.

Note: `THREE.REVISION` at runtime reports `180` (the version baked into this
build), even though the checkout's dev string is `181dev`.

To update: re-copy the four files from a newer checkout and bump the note above.
