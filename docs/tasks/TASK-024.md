# TASK-024: Bring in upstream Sparrow batch 2 (drongo and lark pins)

REQ-018 batch 2. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [ ] Test that testnet5, which the new drongo adds, offers no public servers.
- [ ] Add the dependency verification entries and signing key the new pins need, copied from upstream.
- [ ] Cherry-pick, in upstream order, the Sparrow commits that move the drongo pin, ending at drongo `aa75a9b`. Leave out the Sparrow sides of `26765f2` (unit format) and `c21a458` (testnet5 and libbitcoin servers).
- [ ] Move lark to `631ddbe` and tern to 1.1.4. Leave the Core RPC, PayNym avatar and Maven Central coordinate changes of `96c3ef6`, `5cc8e9b` and `806358e` to later batches.
- [ ] Keep Tor at 0.4.9.5.

## Validation
