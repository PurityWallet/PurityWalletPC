# TASK-034: Add the PWC REMOTE test page

REQ-023.

## Scope

- [x] Packaging check first: the files of `tools/pwc-remote-test-page/`, the relay bound to 127.0.0.1, the default relay `ws://127.0.0.1:7777`, English text, the pinned `ws` version and the license notices; `node_modules/` ignored.
- [x] The page, the bundled `pwc-client-js` of pwc-spec `015a81e`, the test relay, its lock file, the README and the third-party licenses.
- [x] Requirements, product spec and the README pointer.

## Validation

The packaging check failed before the page was added and `python3 src/test/packaging_test.py` passes all 29 checks now. In headless Chromium the page paired with the pwc-spec demo wallet (automatic approval) through `relay.mjs`, while the demo also announced its own loopback relay, which refused the page; it requested permissions, read the wallets and receive addresses, signed a message, resumed the pairing after a reload and pinged the wallet. Against PurityWallet on a signet test wallet the page paired, was granted the four scopes, read the wallet, account, balance and receive address, and received a BIP-322 signature. A first attempt timed out with `PROVIDER_UNAVAILABLE` because the wallet's relay list lacked the page's relay; the README now says so.
