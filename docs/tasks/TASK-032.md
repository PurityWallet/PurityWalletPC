# TASK-032: Connect browser extensions through REMOTE

REQ-021. Supersedes TASK-020 for browser extension pairings only: SDK 0.4.0 still acknowledges a Client-initiated change before the wallet saves, so the wallet saves within one second of a change and keeps every other pairing in memory as before.

## Scope

- [x] Pin `pwc-spec` to `015a81e` (SDK sources of the 0.4.0 tag `2c0b70a`, REMOTE and BROWSER v0.2.0) and depend on `pwc-provider-java:0.4.0`.
- [x] Config: browser extensions switch (off), port 27180, first-use confirmation flag.
- [x] `PwcService`: delegation in the Provider config, loopback relay on 127.0.0.1, `RemoteServer` started with it, port errors reported, relay lists that keep the loopback relay, snapshot restore and saving, non-extension pairings ended at start and stop.
- [x] Prompts: delegator pairing statements and code; website origin, extension name and private window in permission, PSBT and message prompts.
- [x] Settings → PWC: switch with confirmation, port change, relay status, large pairing code, `DELEGATION_DISABLED` message, extension marking, website list and grants, Revoke Website, unpair warning.
- [x] Requirements, product spec, architecture, API contract, README and NOTICE; correct REQ-014 and REQ-020, which still described SDK 0.2.1 from GitHub Packages.

## Validation

- `./gradlew :test`: 616 tests, 0 failures, 7 skipped (platform checks). Run with a UTF-8 locale: under the POSIX locale `DbPersistenceTest.walletNamePunctuation` cannot create its non-ASCII path, with or without this change.
- `xvfb-run ./gradlew :desktopTest`: 28 tests pass, including the `remote_peer --delegator` run through the Settings page (pairing prompt and code, website prompt, website list, Revoke Website, restart, unpairing).
- `python3 src/test/packaging_test.py`: 27 tests pass.
- The service tests read this process's TCP listeners from `/proc` on Linux: none while browser extensions are off; only `127.0.0.1:<port>` while on.
- By hand, with `pwc-client-js/examples/guide.ts` of the pinned pwc-spec as the extension and its storage kept in a file: it paired as a delegator through the loopback relay, `https://shop.example` was granted `wallets:read` through it and listed wallets. After the wallet's PWC service stopped and a new process started on the same data directory, the extension resumed its pairing without a new invitation or prompt, and the website listed wallets again. `provider-snapshot` was `rw-------`.
- Not covered by a test: the wording for a website in a private window (`remote_peer` opens normal websites only) and a permission request of an extension for itself.
