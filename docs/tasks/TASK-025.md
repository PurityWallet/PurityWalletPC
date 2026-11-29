# TASK-025: Bring in upstream Sparrow batch 3 (wallet file and key handling)

REQ-018 batch 3. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [x] Test that a locked wallet is not offered for the About donation (REQ-003 as amended by REQ-018).
- [x] Cherry-pick, in upstream order, the remaining "Keys and funds" commits of the migration report, with the Flyway 13 upgrade `2529bd7` that `389ac27` builds on.
- [x] Keep the drongo and lark pins of batch 2.
- [x] Check that existing wallet files still open and migrate.

## Validation

The locked-wallet donation test failed before `4447969` and passes now. 487 regression tests (7 skips) and 18 desktop tests pass under strict dependency verification, and the Linux app image reports `PurityWallet 1.2.0`. `walletNamePunctuation` now checks only for files left by refused names, because on Windows a backslash creates a folder before the save is refused. Wallet files with and without a password move between the batch 2 build (Flyway 9.22.3) and this build (Flyway 13.12.1) in both directions. Details are in the [migration report](../migration-report.md#batch-3-results--2026-11-28). The Windows MSI and Apple Silicon DMG are validated by PR CI.
