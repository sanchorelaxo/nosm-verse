# Scene Assets (OAR) - Design Note

Decision record for the scene-assets slice, capturing the three deltas the
operator requested over the original plan in
`docs/superpowers/plans/2026-11-30-scene-assets.md`.

## Intent

Add "Scene" as the eighth region-scoped asset type (value = an OAR archive
filename, no in-world target), cap scene size at the `oarMaxMb` setting, expose
the scene folder over HTTP for an editor picker, and show each scene's preview
image in that picker.

## Decisions

1. **oarMaxMb default is 80, not 5.** Bounds stay inclusive `1..10240`; error
   text unchanged (`oarMaxMb must be between 1 and 10240`). The operator's
   corpus in `/home/rjodouin/Downloads/OARS/` spans 0.23 MB to 98 MB, so a
   default of 80 admits everything below 80 MB and excludes the four 80-98 MB
   scenes (Desert_Dreams 84, Castle Collection 83, Nile_Goddess 81, Heartland
   98). That exclusion is the acceptance test for the cap.

2. **Scene filenames match `.oar` and `.tgz`.** OpenSim accepts a `.tgz` OAR;
   the operator's real files are `OAR-<name>(1X1).tgz`. `SceneFiles.list()`
   returns top-level regular files ending in either extension, sorted by name.

3. **Scene folder default is `/home/rjodouin/Downloads/OARS`.** The property
   `ariadne.oar.dir` defaults from `${ARIADNE_OAR_DIR:/home/rjodouin/Downloads/OARS}`,
   so it resolves correctly without the env var exported and stays overridable.
   (The file already embeds an absolute local path for `static-locations`, so an
   absolute default here follows existing convention.)

4. **Preview images.** The `images/` subdir of the scene folder holds one
   `OAR-<name>.jpg` per archive, same basename. `SceneFiles` derives the
   preview filename by stripping the `.oar`/`.tgz` extension and appending
   `.jpg`; if that file does not exist the preview is `null` (no broken image).
   A `WebMvcConfigurer` maps `/scene-images/**` to
   `<ariadne.oar.dir>/images/`, and the editor renders the preview inline in
   the scene picker as a thumbnail.

## Non-goals

- In-world OAR load/save (the region module) stays a separate later slice.
- No new frontend tooling or dependency; the editor page stays plain static
  HTML + vanilla JS served from the existing `static-locations`.
