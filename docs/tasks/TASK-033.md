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

