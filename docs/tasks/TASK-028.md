# TASK-028: Bring in upstream Sparrow batch 6 (other fixes and accessibility)

REQ-018 batch 6. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [ ] Add a desktop check that the welcome window title names PurityWallet.
- [ ] Cherry-pick, in upstream order, the remaining upstream commits other than the version bumps, the JDK (TASK-022) and Tor 0.4.9.16 upgrades, the commits for removed features and the verification metadata cleanup `3ca7c4b`.
- [ ] Keep PurityWallet in window titles and screen reader names, and the fork's removed fiat, fee and update services.
- [ ] Leave out the stray `-n/` files that `26765f2` adds.
- [ ] Keep one wallet transaction request at a time for Bitcoin Purity Core, which reports 1.x versions.
- [ ] Copy the verification metadata for jzbar 0.5.0 and the `com.sparrowwallet` coordinates of bwt-jni, bokmakierie and fxsvgimage from upstream.

## Validation

Pending.
