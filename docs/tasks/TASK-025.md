# TASK-025: Bring in upstream Sparrow batch 3 (wallet file and key handling)

REQ-018 batch 3. The analysis of all upstream changes is in the [migration report](../migration-report.md#upstream-sparrow-comparison--2026-11-28-req-018).

## Scope

- [ ] Test that a locked wallet is not offered for the About donation (REQ-003 as amended by REQ-018).
- [ ] Cherry-pick, in upstream order, the remaining "Keys and funds" commits of the migration report, with the Flyway 13 upgrade `2529bd7` that `389ac27` builds on.
- [ ] Keep the drongo and lark pins of batch 2.
- [ ] Check that existing wallet files still open and migrate.

## Validation
