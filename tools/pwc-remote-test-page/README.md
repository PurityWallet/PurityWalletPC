# PWC REMOTE test page

A web page that pairs with PurityWallet as a PWC REMOTE Client itself, without a browser extension (PWC-TRANSPORT-BROWSER v0.2.0 §1.3). It requests permissions, reads wallets, balances and receive addresses, and signs a message, so the wallet's REMOTE support can be tried from a browser. Test use only (REQ-023).

| File | Purpose |
|---|---|
| `index.html`, `app.js` | The page |
| `pwc-client.js` | `pwc-client-js` of [pwc-spec](https://github.com/BitcoinPurity/pwc-spec) at commit `015a81e`, bundled with its `@noble` dependencies by esbuild 0.25.12 into one ES module |
| `relay.mjs` | A minimal Nostr relay on 127.0.0.1 that accepts web pages |
| `LICENSE-THIRD-PARTY.txt` | MIT licenses of the bundled code |

## Why a separate relay

The wallet's loopback relay (`ws://127.0.0.1:27180`, used by browser extensions) refuses WebSocket handshakes from web pages with HTTP 403, as PWC-TRANSPORT-REMOTE v0.2.0 §5.7 requires, so that websites cannot detect a wallet on the computer. The page therefore uses another relay:

- `wss://relay.bitcoinpurity.org`, the page's default and the default of the wallet's Pair Remote App (REQ-024), or another public `wss://` Nostr relay that both the wallet and the browser can reach. Messages are end-to-end encrypted; or
- `relay.mjs` on `ws://127.0.0.1:7777`, which needs no Internet access.

## Requirements

- Node.js 18 or later, for `relay.mjs` only
- Python 3, or any static file server, for the page
- Chrome, Edge or Firefox
- A PurityWallet test wallet on signet or regtest

## Steps

1. Serve the page from this folder:
   ```bash
   python3 -m http.server 8000 --bind 127.0.0.1
   ```
2. Open <http://localhost:8000/>. Use `localhost` so that the page is a secure context.
3. In the wallet, turn on Settings → PWC → Enable PWC.
4. On the page, keep the relay `wss://relay.bitcoinpurity.org`, click **Start pairing** and **Copy link**.
5. In the wallet, click **Pair Remote App**, paste the link and make sure **Wallet relays** has a line with the page's relay. The field starts with `wss://relay.bitcoinpurity.org`.
   - With Allow browser extensions on, the field starts with `ws://127.0.0.1:27180` and has the page's relay below; keep both.
   - If the field shows other relays and cannot be edited, the wallet already uses them: turn Enable PWC off and on.
   - Without the page's relay the pairing succeeds, but every request fails with `PROVIDER_UNAVAILABLE` after 30 seconds, because the page cannot reach the wallet's relays.
6. Compare the six digits on the page with the wallet's and click **Same**.
7. Click **Request permissions** and approve in the wallet, then **Read wallets, balances and receive addresses**, choose an account and **Sign message**, and approve again. Results appear in the log.

## Without Internet access

`relay.mjs` accepts web pages, which is exactly what the wallet's relay refuses. Stop it after testing.

1. In this folder, install the relay's dependency and start the relay:
   ```bash
   npm install
   ```
   ```bash
   node relay.mjs
   ```
   On macOS, keep the folder outside Downloads, or give the terminal access to it, or npm fails with `EPERM`.
2. Follow the steps above with `ws://127.0.0.1:7777` as the relay on the page and on a line of its own under **Wallet relays**.

## Notes

- The wallet shows the name the page claims, "PWC web test", marked unverified: over REMOTE the wallet cannot know the website.
- An ordinary REMOTE pairing ends when the wallet restarts or PWC is turned off. Click **Forget the saved pairing** and pair again.
- The page keeps its pairing in `localStorage`, which suits a test page only.
- Browser extensions do not use this page: they pair as delegators through the wallet's loopback relay (REQ-021).

## Rebuilding `pwc-client.js`

In a checkout of pwc-spec at the commit above, run `npm ci` in `pwc-client-js/`, then from its parent:

```bash
printf 'export * from "./pwc-client-js/src/index.ts";\n' > entry.ts
```
```bash
npx esbuild@0.25.12 entry.ts --bundle --format=esm --target=es2022 --platform=browser --legal-comments=inline --outfile=pwc-client.js
```
