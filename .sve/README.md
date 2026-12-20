# Upstream sync

`upstream-commit` is the NuvioMedia/NuvioTV commit (branch `dev`) that this repo currently contains.
`.github/workflows/sync-upstream.yml` replays every upstream change since that commit onto SVE each
night (3-way, so SVE's own edits stay), commits it, and starts a new APK build. A change that clashes
with SVE code opens an issue instead.
