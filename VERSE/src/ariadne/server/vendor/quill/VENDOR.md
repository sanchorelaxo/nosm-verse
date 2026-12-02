# Vendored Quill

`quill.min.js` and `quill.snow.css` are the Quill 2.0.3 browser bundle, checked
in on purpose. The build is offline hermetic, so the editor may not fetch a CDN
at runtime; the page loads these two files from this directory instead. The
licence text ships alongside them in `LICENSE`.

| | |
| --- | --- |
| Version | 2.0.3 |
| Source | `https://cdn.jsdelivr.net/npm/quill@2.0.3/dist/quill.min.js`, `.../dist/quill.snow.css` |
| Licence | BSD-3-Clause (Slab, Jason Chen, salesforce.com) |

Hashes of the vendored copies:

    a729b7d44c54978384ef20392ab4a73fe2e4145efedef658190fcd85431de2a0  quill.min.js
    1c7948cd13aa92fac6390319bc1e5e461823da171519d3a768db56164f871636  quill.snow.css

## Updating

1. Fetch both files from the npm dist path above at the new version.
2. Check the stylesheet still has no remote `url(...)` (it must be self
   contained) and record the new hashes here.
3. Run `mvn -B -o test -Dtest=AssetEditorPageTest` from `VERSE/src/ariadne4j`.

The page test fails if the page stops pointing at `vendor/quill/quill.min.js`
or starts pointing at a CDN, so an accidental switch back to a remote copy is
caught by the suite rather than by a user with no network.
