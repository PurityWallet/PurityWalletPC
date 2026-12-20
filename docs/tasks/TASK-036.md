# TASK-036: Bring in the Verify Download change of upstream `62b2f7e`

REQ-018. The [2.5.7 release check](../migration-report.md#upstream-257-release-check--2026-12-20-req-018) found that batch 2 left this change out.

## Scope

- [x] Add a desktop check that a signed message followed by unsigned data is not reported as ready to install.
- [x] Cherry-pick the `DownloadVerifierDialog` change of `62b2f7e`. Batch 2 already covers its drongo pin and verification metadata changes.

## Validation

The desktop check failed before `62b2f7e`, when the dialog reported "Ready to install", and passes now. 617 regression tests (7 skips), 27 desktop tests and 29 packaging checks pass under strict dependency verification, and the Linux app image builds. Details are in the [migration report](../migration-report.md#verify-download-results--2026-12-20). The Windows MSI and Apple Silicon DMG are validated by PR CI.
