# TASK-026: Bring in upstream Sparrow batch 4 (privacy and network)

REQ-018 batch 4. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [ ] Test that an LNURL-auth login is refused while internal Tor is starting (REQ-004 keeps LNURL-auth).
- [ ] Cherry-pick, in upstream order, the "Privacy, network and TLS" commits of the migration report, with `96c3ef6` and `5cc8e9b` and their prerequisites `c931bfb` and `1c48829`.
- [ ] Adapt `71cd1c7` and `58010d5` to the removed rates and version checks, and keep the Bitcoin Purity Core wording in the server settings.
- [ ] Keep tern 1.1.4 and the drongo and lark pins.

## Validation
