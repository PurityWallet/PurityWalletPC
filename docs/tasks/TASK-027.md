# TASK-027: Bring in upstream Sparrow batch 5 (server robustness and SPV)

REQ-018 batch 5. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [ ] Add a packaging check that the log is `puritywallet.log`, capped at 10 MB with one rolled backup `puritywallet.1.log`.
- [ ] Cherry-pick, in upstream order, the remaining "Server robustness and SPV" commits of the migration report, with `e36312e`, which `5c47c3a` needs.
- [ ] Keep the Purity `ChainCheckpoints` in the stale tip and checkpoint regression logic, and keep the fork's `HeaderChainState`.
- [ ] Check that wallet files migrated to V11 open in an earlier build, and run `:verifyCheckpoint` against the Purity Electrum servers.

## Validation
