# TASK-028: Bring in upstream Sparrow batch 6 (other fixes and accessibility)

REQ-018 batch 6. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [x] Add a desktop check that the welcome window title names PurityWallet.
- [x] Cherry-pick, in upstream order, the remaining upstream commits other than the version bumps, the JDK (TASK-022) and Tor 0.4.9.16 upgrades, the commits for removed features and the verification metadata cleanup `3ca7c4b`.
- [x] Keep PurityWallet in window titles and screen reader names, and the fork's removed fiat, fee and update services.
- [x] Leave out the stray `-n/` files that `26765f2` adds.
- [x] Keep one wallet transaction request at a time for Bitcoin Purity Core, which reports 1.x versions.
- [x] Copy the verification metadata for jzbar 0.5.0 and the `com.sparrowwallet` coordinates of bwt-jni, bokmakierie and fxsvgimage from upstream.

## Validation

The welcome title check failed before `bda8e7d` and passes now. 591 regression tests (7 skips), 20 desktop tests and 23 packaging tests pass under strict dependency verification, and the Linux app image builds with jzbar 0.5.0. Details are in the [migration report](../migration-report.md#batch-6-results--2026-11-30). QR scanning through jzbar 0.5.0 was not exercised here. The Windows MSI and Apple Silicon DMG are validated by PR CI.
