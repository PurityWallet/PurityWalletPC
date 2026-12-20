# TASK-036: Bring in the Verify Download change of upstream `62b2f7e`

REQ-018. The [2.5.7 release check](../migration-report.md#upstream-257-release-check--2026-12-20-req-018) found that batch 2 left this change out.

## Scope

- [ ] Add a desktop check that a signed message followed by unsigned data is not reported as ready to install.
- [ ] Cherry-pick the `DownloadVerifierDialog` change of `62b2f7e`. Batch 2 already covers its drongo pin and verification metadata changes.

## Validation

Not run yet.
