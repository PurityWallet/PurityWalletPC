# TASK-035: Default to the public relay relay.bitcoinpurity.org

REQ-024.

## Scope

- [x] Tests first: a service test for the relays Pair Remote App offers with browser extensions off, with them on, and with other relays in use; the packaging check for the test page's default relay.
- [x] `PwcService.DEFAULT_RELAY` and `getPairingRelays()`; the Pair Remote App dialog starts with them.
- [x] The test page defaults to `wss://relay.bitcoinpurity.org`; its README makes `relay.mjs` the option without Internet access.
- [x] Requirements, product spec, architecture, API contract, README and task index.

## Validation

The packaging check failed until the page's default relay changed, and `PwcServiceTest` did not compile until `getPairingRelays()` existed. `python3 src/test/packaging_test.py` passes all 29 checks, and `./gradlew :test` passes on Linux x86_64 with OpenJDK 25.0.5.1+2 in a UTF-8 locale: 617 tests, none failed, 7 skipped. The Pair Remote App dialog and a pairing through `wss://relay.bitcoinpurity.org` were not run: the build environment has no display and cannot reach the relay.
