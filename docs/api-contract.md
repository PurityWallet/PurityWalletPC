# External API Contract

- Product website: https://bitcoininstitute.com.au.
- Electrum JSON-RPC over TLS: `electrum.bitcoinpurity.org:50002`; client name `PurityWallet`.
- Purity signet Electrum JSON-RPC over TLS: `electrum.bitcoinpurity.org:60002`; client name `PurityWallet`. No fallback to original Bitcoin signet peers.
- Purity signet explorer: https://mempool.bitcoinpurity.org/signet; transaction links use `/signet/tx/{txid}` exactly once. Custom explorer templates and disabled exploration remain available.
- Bitcoin Purity Core: compatible with Bitcoin Core RPC. The user selects the node; the pinned Purity activation block validates chain identity before wallet initialization.
- Purity signet chain identity: activation height 327022, hash `00000004b42cf68f94be9dd89b65e44cae31eee382137221b83b5b261d3e3c20`; shared parent 327021, hash `00000013c351c0d13fc2c8b3547413b3ed30854a2434869c064a5076bab6aad6`. ASERT anchor 327017 uses bits `1d154f9b`, parent time 1792401042, spacing 600 seconds and half-life 86400 seconds. Wallet serialization and dependency revisions are unchanged.
- Esplora REST: https://mempool.bitcoinpurity.org/api/ for block data and fallback transaction broadcasting; automatic fees use the connected node.
- Preserve the protocol names for `bitcoin:` payment URIs, PSBT and compatible wallet import formats.
- Do not use Sparrow's update-signing identity or Bitcoin market-price services as a source of Purity prices.

Brand assets and documentation language changes do not change these external interfaces.

The application reports version `1.2.0`, including in its local Electrum adapter banner. Native installer metadata uses the same version `1.2.0`.

The launcher uses the Eclipse Temurin `25.0.5.1+2` runtime bundled with the distribution.

Automatic PR CI uses contents:read permission. Workflows that resolve dependencies pass the read-only repository secret `PWC_PACKAGES_TOKEN` (with the actor as user name) to Gradle, at step level, to download the PWC SDK from GitHub Packages. CI uploads test reports, JaCoCo reports of the `:test` suite, and unsigned Windows installers with SHA-256 files as build artifacts. Package workflow runs the live network checkpoint acceptance check before packaging.

macOS CI adds a `PurityWallet-<version>-macos-arm64` artifact containing a DMG and a SHA-256 file. The app is ad hoc signed without notarization. The workflow has contents:read permission and no Apple secrets; runtime interfaces remain unchanged.

All GitHub packaging workflows must operate without signing private keys, certificates containing private keys, passwords or notarization credentials. Those credentials must not be stored in GitHub repositories or Secrets, printed in logs, or included in artifacts. Official signing and notarization are local operations.

## Legacy-chain checks (REQ-011)
Mainnet uses read-only `GET https://mempool.space/api/tx/{txid}` and `/tx/{txid}/outspends`; Purity signet uses the corresponding paths under `https://mempool.space/signet/api`. The service captures the network-specific base URL when creating its task, with no cross-network fallback. The transaction must identify the requested txid; each checked vout must supply an integer value, hexadecimal scriptpubkey and boolean spent state. Only transaction HTTP 404 means absent; timeouts, other HTTP failures, missing metadata and malformed bodies mean unknown. Requests use the configured proxy, a 10-second request timeout, at most four concurrent transaction groups and no persistent response cache. Only txids are sent; no addresses, keys, PSBTs or signed transactions are submitted. Offline mode, regtest and unsupported testnets make no legacy requests. This service provides advisory replay information and does not replace Purity verification.

## PWC provider (REQ-014)
- PWC Core v0.2.1 runs over LOCAL v0.2.0 (`pwc-local/1`) and REMOTE v0.2.0. The SDK's API contract defines capabilities, limits, method semantics and error codes. Gradle resolves the published `org.bitcoinpurity.pwc:pwc-provider-java:0.4.0` from GitHub Packages.
- Provider id and endpoint: `puritywallet`, `puritywallet-signet` or `puritywallet-regtest`, giving `<endpoint directory>/<id>.sock` on macOS and Linux and `\\.\pipe\pwc-<sid>-<id>` on Windows.
- Account methods:

| Account | Methods beyond reads and addresses |
|---|---|
| Software single-sig P2WPKH | `psbt.create`, `psbt.releaseReservation`, `psbt.sign`, `message.sign` (`bip322-simple`) |
| Software single-sig P2PKH | `message.sign` (`legacy`) |
| USB hardware single-sig P2WPKH | `psbt.create`, `psbt.releaseReservation`, `psbt.sign` |
| Watch-only or airgapped single-sig P2WPKH | `psbt.create`, `psbt.releaseReservation` |
| Watch-only or airgapped single-sig P2PKH | None (`can_sign: false`) |

Multisignature, nested SegWit, Taproot and silent-payment accounts are not listed: the SDK `AccountInfo.scriptType` has only `P2WPKH` and `P2PKH`. A wallet with no listable account is not listed.

- Backend errors: unknown or closed account `ACCOUNT_NOT_FOUND`; locked wallet `WALLET_LOCKED`; history never loaded `SYNC_INCOMPLETE`; no fee estimate (offline) none returned; insufficient funds `INSUFFICIENT_FUNDS`; an encrypted wallet that was not unlocked for the request, or no device signature for the exact approved PSBT, `SIGNER_UNAVAILABLE`; the device dialog cancelled (including when no device is connected), a wrong password or a refused replay acknowledgement rejects the prompt (`USER_REJECTED`); not connected, unreachable server or no answer within 30 seconds `NETWORK_UNAVAILABLE`; server refusal `TRANSACTION_REJECTED`; a mainnet or signet broadcast of a transaction not cleared in a PWC signing prompt `POLICY_VIOLATION`; anything else `INTERNAL_ERROR` without sensitive details.
- `local.hello` reports the provider id of the endpoint (`puritywallet`, `puritywallet-signet` or `puritywallet-regtest`). `transaction.broadcast` submits the transaction through the configured node and returns the txid in display order.
- Fee estimates convert the connected node's sat/vB targets to sat/kvB, using the rate of the largest target not above the requested one; no third-party fee source is used.
- PSBTs created for `psbt.create` are version 0, the only version the SDK signs. On mainnet and Purity signet, signing requires explicit replay-risk acknowledgement if input metadata cannot be verified against the previous transaction.
- The remote application provides a version 1 `pwc-remote:` pairing link. The wallet starts REMOTE with the relay URLs of Pair Remote App, by default `wss://relay.bitcoinpurity.org` (REQ-024), displays the SDK's six-digit authentication code, and delivers the pairing after wallet approval. The remote application displays the same code for the user's confirmation. Relay connections are direct.
- LOCAL and ordinary REMOTE pairing credentials and grants are valid for the current run of PWC. After a wallet restart or after PWC is turned off and on, these clients pair and request grants again. Browser extension pairings follow REQ-021.
- No PWC endpoint is opened on Intel Macs, in terminal mode, or while the switch is off.

## Browser extensions (REQ-021)
- Browser extensions pair over REMOTE v0.2.0 as delegators (§4.6) with a `pwc-remote:` link that carries `delegator=1`. Each website is a delegated principal (§6.2) identified by its origin; its requests use the Core v0.2.1 methods and errors above, with grants of its own.
- With "Allow browser extensions" off (the default), the Provider is created without delegation. A delegator link fails with `DELEGATION_DISABLED` before any prompt, and PWC opens no TCP listener.
- With it on, the loopback relay (§5.7) listens on `ws://127.0.0.1:<port>`, port 27180 by default and 1024–65535 when changed, bound to 127.0.0.1 only. REMOTE uses it as its first relay; the relays of Pair Remote App, by default `wss://relay.bitcoinpurity.org` (REQ-024), are added after it when a pairing is started. A port that cannot be bound leaves LOCAL running and opens no relay.
- Extension pairings, their websites and the websites' grants are kept in `<data dir>/pwc/provider-snapshot` (SDK `saveState` format, owner-only) and restored when PWC starts, so extensions do not pair again. Websites in private windows are not kept. Turning the switch off keeps them; the extension cannot act for websites until the switch is on again.
- Revoking a website (`revokeDelegated`) removes it and its grants; the extension stays paired. Unpairing an extension removes all its websites.

## Upstream Sparrow sync (REQ-018)
- Tor connections use the bundled Tor 0.4.9.5 client, which supports the client protocols the Tor network requires.
- Batch 1 changes no wallet format, Electrum, Core RPC or PWC interface.
- From batch 2, BIP 353 payment instructions are accepted only when every DNS response is authenticated, and only for the payment that names the recipient.
- From batch 2, wallet and keystore imports refuse descriptors that are malformed or do not derive on the standard receive and change chains.
- From batch 2, PSBTs with silent payment outputs are signed only with SIGHASH_ALL, and are refused when an input spends a segwit version 2 or higher output.
- From batch 3, a wallet file whose database holds objects outside the wallet schema is refused, and wallet imports refuse an extended private key in place of an xpub. Wallet files keep their format.
- From batch 4, auth47 and LNURL-auth logins and payjoin requests are refused while internal Tor is starting. A BIP 353 name entered then is resolved once connected.
- From batch 4, a proxy that reports it could not reach the server no longer turns the proxy off, and onion hosts written with a trailing dot are still reached over Tor.
- From batch 4, RSA server certificates are checked against the CA trust store for the key exchange in use, and Bitcoin Core over HTTPS has no BWT fallback.
- From batch 5, wallet databases have migration V11. Flyway ignores a migration newer than it knows, so earlier releases still open these files.
- From batch 5, a server response over 256 million characters closes the connection, and a transaction larger than the maximum block size is skipped.
- From batch 6, the configuration can hold the `SPACE` unit format (`1 234,56`). Bitcoin Purity Core is sent one `gettransaction` request per wallet spend; Bitcoin Core v28 and later is sent JSON-RPC 2.0 batches of 100.
