# TASK-029: Run the checkpoint gate before packaging

REQ-019.

## Scope

- [ ] Add a packaging check that the Package workflow runs `:verifyCheckpoint` in a `verify-checkpoint` job that the `build` job needs.
- [ ] Add the `verify-checkpoint` job to `.github/workflows/package.yaml` with the pinned Temurin release and the PWC packages credentials on its Gradle step only.
- [ ] Leave `ci.yaml` unchanged.

## Validation

Pending.
