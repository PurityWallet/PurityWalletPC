# TASK-024: Bring in upstream Sparrow batch 2 (drongo and lark pins)

REQ-018 batch 2. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [x] Test that testnet5, which the new drongo adds, offers no public servers.
- [x] Add the dependency verification entries and signing key the new pins need, copied from upstream.
- [x] Cherry-pick, in upstream order, the Sparrow commits that move the drongo pin, ending at drongo `aa75a9b`. Leave out the Sparrow sides of `26765f2` (unit format) and `c21a458` (testnet5 and libbitcoin servers).
- [x] Move lark to `631ddbe` and tern to 1.1.4. Leave the Core RPC, PayNym avatar and Maven Central coordinate changes of `96c3ef6`, `5cc8e9b` and `806358e` to later batches.
- [x] Keep Tor at 0.4.9.5.

## Validation

The testnet5 test failed to compile against the old drongo and passes now. 448 regression tests, 17 desktop tests, 652 drongo tests and 27 lark tests pass under strict dependency verification. The Linux app image builds and its launcher reports `PurityWallet 1.2.0`. `f9bf2c4` and `ac1ea56` were added as prerequisites of `9ab8e0b`, and `c7c8409` removes the Jackson 2.21.1 entries. `389ac27` moves to batch 3 with the Flyway 13 upgrade it builds on. Details are in the [migration report](../migration-report.md#batch-2-results--2026-11-28). The Windows MSI and Apple Silicon DMG are validated by PR CI.
