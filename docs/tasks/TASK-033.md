# TASK-033: Use the SDK's published jar

REQ-022.

## Scope

- [x] Packaging checks first: the GitHub Packages registry for `org.bitcoinpurity.pwc`, the `PWC_PACKAGES_TOKEN` step-level secret in `ci.yaml`, `package.yaml` and `dependency-verification.yaml`, the 0.4.0 checksums, and no `pwc-spec` submodule, `includeBuild`, `remote_peer` or Rust setup.
- [x] `build.gradle` resolves the published 0.4.0 jar; `settings.gradle` no longer includes the SDK build.
- [x] Remove the `pwc-spec` submodule and `.github/actions/setup-pwc-build`; restore the token on the Gradle steps.
- [x] Record the SHA-512 of the published jar and module file in `gradle/verification-metadata.xml`.
- [x] Remove the two desktop tests that ran `remote_peer`.
- [x] Requirements, product spec, API contract, README and the reproducible build notes.

## Validation

The packaging checks failed in four places before the change and `python3 src/test/packaging_test.py` passes all 28 now. The published 0.4.0 jar's macOS library has `LC_SYMTAB.stroff` 8085568, 8-byte aligned, while the library built from the submodule with Rust 1.97.0 had 8035428 (`stroff % 8 == 4`), which macOS 27 dyld refused. Buildkite build 63 of `4750933` passed all three jobs with the `PWC_PACKAGES_TOKEN` secret and no Rust toolchain: Linux regression and desktop tests, the Windows MSI build and its PWC library check, and the macOS DMG build and its packaged-app check. A local run was stopped once CI had passed. Loading the library on macOS 27 is left to a manual check of the build 63 DMG.
