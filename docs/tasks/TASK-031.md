# TASK-031: Run the checkpoint gate before packaging

REQ-020.

## Scope

- [x] Add a packaging check that the Package workflow runs `:verifyCheckpoint` in a `verify-checkpoint` job that the `build` job needs.
- [x] Add the `verify-checkpoint` job to `.github/workflows/package.yaml` with the pinned Temurin release and the PWC packages credentials on its Gradle step only.
- [x] Leave `ci.yaml` unchanged.

## Validation

The packaging check failed before `0cdae82` and passes now; `python3 src/test/packaging_test.py` runs 25 tests. The workflow itself runs only on manual dispatch, so the gate is first exercised by the next Package run.
