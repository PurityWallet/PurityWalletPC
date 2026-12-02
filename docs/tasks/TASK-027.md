# TASK-027: Bring in upstream Sparrow batch 5 (server robustness and SPV)

REQ-018 batch 5. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [x] Add a packaging check that the log is `puritywallet.log`, capped at 10 MB with one rolled backup `puritywallet.1.log`.
- [x] Cherry-pick, in upstream order, the remaining "Server robustness and SPV" commits of the migration report, with `e36312e`, which `5c47c3a` needs.
- [x] Keep the Purity `ChainCheckpoints` in the stale tip and checkpoint regression logic, and keep the fork's `HeaderChainState`.
- [x] Check that wallet files migrated to V11 open in an earlier build.
- [x] Run `:verifyCheckpoint` against the Purity Electrum servers, on a machine with direct access to the Electrum ports.

## Validation

The log check failed before `ebf0484` and passes now. 564 regression tests (7 skips) and 19 desktop tests pass under strict dependency verification. Wallet files migrated to V11 open in the batch 2 (Flyway 9.22.3) and batch 3 (Flyway 13.12.1) builds. `:verifyCheckpoint` passed on 2026-12-02 on the maintainer's machine, with direct access to `electrum.bitcoinpurity.org:50002` and `:60002`, after batch 6 was merged. Details are in the [migration report](../migration-report.md#batch-5-results--2026-11-30). The Windows MSI and Apple Silicon DMG are validated by PR CI.
