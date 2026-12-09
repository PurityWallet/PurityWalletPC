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

