# PurityWallet Product Specification

## Identity and artwork

Full and short name: **PurityWallet**. Command: `puritywallet`.
Release version: **1.2.0**, shared by the application, archives, native installers and bundles.
Website: https://bitcoininstitute.com.au.

Retain internal Java package names and compatible third-party import identifiers.
Use the existing blue-and-white PurityWallet logo from the local mobile project, scaled to the required sizes, for application icons, system tray icons, welcome and about screens, dialogs, notifications and PurityWallet wallet-model views.
Keep other wallet vendors' artwork and hardware-wallet menu names unchanged.

## Bitcoin Purity mainnet

Default Electrum: `ssl://electrum.bitcoinpurity.org:50002`.
Explorer and fallback broadcast: https://mempool.bitcoinpurity.org.
Preserve shared addresses, PSBT, `bitcoin:` payment URIs and amount encoding.

Activation height: **961637**.
Pinned activation hash: `0000000000000000003ea74f4dafdda7ed4e02c4c1ccb9768e0ca4f9e1a35159`.
ASERT anchor height: **961632**; target block spacing: **600 seconds**; half-life: **86400 seconds**.

Keep Bitcoin-only checkpoints and services out of the Purity mainnet path, and do not display BTC market prices as Purity prices.
Purity signet is supported with its own fork profile and services. Bitcoin testnet3/testnet4 cannot start as Purity networks. Keep regtest for development.

## Distribution and licensing

Desktop and headless editions both use the PurityWallet product name and the `puritywallet` launcher.
Retain the upstream Apache 2.0 LICENSE and copyright notices. Distributions include origin and modification notices.
Use multi-resolution PurityWallet icons in macOS ICNS, Windows ICO and Linux PNG resources.
Bundle Eclipse Temurin 25.0.5.1+2 in PurityWallet distributions. Pin release builds and CI to that exact JDK.

## Documentation

All project documentation, including requirements, architecture, API contracts, migration reports and task records, is written in English.

Release 1.2.0 includes a Windows x64 MSI and a macOS Apple Silicon DMG, each built on its target platform and supplied with a SHA-256 checksum. Installer filenames and metadata use version `1.2.0`.

macOS CI builds an Apple Silicon (`arm64`) DMG alongside Windows MSI validation on PRs targeting master, pushes to master and manual dispatch. Each DMG contains `puritywallet.app` and an Applications shortcut. Before uploading the DMG and SHA-256 as Actions artifacts, CI mounts the image and verifies the application's version, architecture, bundle identity and ad hoc signature. These builds do not require Apple credentials and are not notarized.

Signing private keys, certificates containing private keys, passwords and notarization credentials must remain outside GitHub repository contents, Secrets, logs and artifacts. Official signing and notarization run locally. Both automatic and manually dispatched GitHub packaging workflows use credential-free ad hoc macOS signing only.

Push the CI configuration to master to trigger installer generation. Official signing and notarization are deferred until the Apple Developer account's organization conversion is complete; keys and passwords remain on the local machine.

# Product specification

## REQ-010: Automatic PR validation — adopted
GitHub Actions validates opened, reopened and updated PRs targeting master and pushes to master with one CI workflow (REQ-015). Its tests job runs the pinned Java 25 regression suite and desktop tests under Xvfb with isolated test homes. Its Windows job runs regression and packaging checks, builds an unsigned MSI, installs it and verifies the installed version. The workflow supports manual dispatch, use read-only repository permissions and retain test reports. CI acceptance requires successful runs for the current PR revision; a rejected dispatch or an empty checks list is not a pass. No release publication or dependency-source changes are included.

## REQ-001: PurityWallet brand — adopted
Use PurityWallet for visible application, CLI and package names. Derive desktop icons from the mobile blue master. Preserve Java packages, dependency coordinates, application identities, storage paths, wallet formats, upstream attribution and licenses. Help, issues and releases use https://github.com/PurityWallet/PurityWalletPC. Disable upstream automatic version checks and hide their switch; offer manual releases access.

## REQ-002: Purity defaults — adopted
Bundle only Purity public Electrum endpoints: ssl://electrum.bitcoinpurity.org:50002 (mainnet) and ssl://electrum.bitcoinpurity.org:60002 (signet). The predefined explorer is https://mempool.bitcoinpurity.org on mainnet and https://mempool.bitcoinpurity.org/signet on signet; custom explorers and disabling exploration remain available. Preserve explicit custom Electrum/Core connections. Never retry legacy bundled public peers. Use connected-node fee estimates and retain manual fees; do not fetch Bitcoin third-party fees. Hide fiat settings and valuations and stop exchange requests even with saved configurations. Support mainnet, Purity signet and development regtest; unsupported Bitcoin testnets must not appear in the restart menu.

## REQ-003: In-wallet donations — adopted
Donate in About selects an eligible open wallet, including hardware, multisig and watch-only/PSBT workflows. A locked wallet is not eligible (REQ-018 batch 3). Always ask, even with one wallet. One replaceable recipient constant initially contains an invalid placeholder; display an unavailable message until valid. A configured recipient opens the normal Send view with no amount. Cancellation or no eligible wallet makes no payment. Never automatically construct, sign or broadcast a transaction.

## REQ-004: Hide Lightning creation — already satisfied
There are no Lightning, LNDHub or Ark wallet creation entries. Preserve LNURL-auth and lightning: handling.

## REQ-005: Android identity — not adopted
Android-only. Preserve the base release independent desktop identity and storage. No automatic data migration is performed.

## REQ-006: Simplified creation — not adopted
Keep full desktop single-signature, multisig, script-type and hardware configuration. Keep native SegWit single-signature as the existing default. Preserve imports and existing wallets.

## REQ-007: iOS identity — not adopted
Do not introduce iOS extensions/App Groups. Preserve org.bitcoinpurity.puritywallet as the base release macOS Bundle ID.

## REQ-008: Mobile push service — not adopted
Keep existing desktop transaction notifications and their switch, updating visible brand only. Do not register mobile push tokens or connect a remote push backend.

## Acceptance criteria
Fresh and reset defaults offer only Purity services. Explicit custom connections survive configuration reload. Saved external fee, exchange and update preferences cannot activate their services. Manual fees and desktop notification preferences remain available. Rebranding must leave default/XDG/custom storage locations and serialized wallet formats unchanged. Icons and names cover Windows, macOS and Linux. Donation always requires selection and the existing payment review/signing workflow; the shipped placeholder cannot enter payment creation.

## REQ-009: Purity mainnet header verification — adopted
Adapt mainnet validation in this application without changing dependency sources or disabling verification. Use the common checkpoint at 961631 and the consensus-pinned Purity activation block at 961637. Validate the pre-activation headers against the shared target and subsequent headers against Purity Core ASERT (anchor 961632, anchor-parent time at 961631, spacing 600 seconds, half-life 86400 seconds). Preserve Core's activation-only harder-target allowance alongside the exact activation hash. Enforce linkage, claimed PoW/powLimit, seeded eleven-header MTP, future-time bound, Merkle inclusion and cumulative-work reorg checks. Historical proof anchors must come from the same application profile. On first wallet fetch, recheck every stored proof above 961631, including records older than the recent reorg window. Isolate only the mainnet header cache by chain/version; preserve wallet paths and identities. Regtest and unsupported Bitcoin testnet validation delegate to the unchanged dependency; Purity signet uses the application-owned profile in REQ-012. Complete offline regression, full live header synchronization/replay and transaction-proof acceptance before removing the recorded blocker.

## REQ-011: Legacy-chain UTXO and replay warnings
On mainnet and Purity signet, check every UTXO against the corresponding legacy Bitcoin network: mainnet uses https://mempool.space/api and signet uses https://mempool.space/signet/api. Never send signet checks to the mainnet API. Mark an output as shared only when txid, output index, amount and script match an unspent legacy output. Show a prominent warning for each shared output and distinguish checking and unavailable results. On Send, check the actual transaction inputs after coin selection (including automatic selection). Warn clearly when all inputs are shared. Require explicit acknowledgement of replay risk before signing or broadcasting; cancellation must stop the action. An unavailable or malformed check must remain unknown and require an explicit risk acknowledgement to continue. Recheck before protected actions, discard stale results after input/transaction changes, respect offline mode and the configured proxy, and keep regtest and unsupported testnets free of legacy requests. Use the mobile wallet's read-only mempool.space API approach without changing dependency sources or wallet formats.

## REQ-012: Purity signet switching and defaults

Switching to signet must restart successfully rather than exit at the network restriction. Use the signet TLS Electrum and explorer defaults from REQ-002, with exactly one /signet segment in transaction links. Keep network-specific configuration and wallets separate, preserve custom connections/explorers and disabled exploration, and retain mainnet defaults. Authenticate Purity signet's activation block at 327022, validate subsequent headers using its ASERT parameters (anchor 327017, spacing 600 seconds, half-life 86400 seconds), and isolate its header cache from the original Bitcoin signet profile. Do not modify dependency sources or disable transaction verification.

## REQ-013: Versioned signet comparison build

Use 1.1.1 consistently in application, archives and native bundle/installer metadata to distinguish the signet comparison build. Preserve behavior, dependencies and signing policy. Compare normal Chrome download behavior using the recorded DMG checksum. A changed hash does not establish Google review approval or a cleared verdict.

## REQ-014: PWC provider — adopted

PurityWallet desktop serves PWC Core v0.2.1 over LOCAL v0.2.0 and REMOTE v0.2.0 with the PWC Java Provider SDK 0.4.0. Local applications connect through a Unix socket (macOS, Linux) or named pipe (Windows). Both transports support pairing, permissions, wallet reads, PSBT creation, and requests for PSBT and message signatures. The user approves pairing, permissions and signatures in the wallet.

| Item | Specification |
|---|---|
| Switch | Settings → PWC; enabled by default; desktop mode only |
| Provider id | `puritywallet` (mainnet), `puritywallet-signet`, `puritywallet-regtest` |
| Endpoint | The SDK default endpoint directory (`$XDG_RUNTIME_DIR/pwc`, `~/.pwc/run`, `~/Library/Application Support/PWC/run`) or the per-user named pipe |
| Remote pairing | The user opens **Pair Remote App** in Settings → PWC and supplies the app's pairing link; the wallet's relay URLs start with the default relay (REQ-024) and can be changed. The remote app shows the six-digit code after the user approves in PurityWallet. The user compares it with the wallet's code before confirming on the other device. |
| Wallets | Open wallets only; one PWC wallet per wallet file; the master wallet and each non-nested child wallet are accounts |
| Ids | HMAC-SHA256 of the account output descriptor (wallet: of the master descriptor) under a random salt stored in `<data dir>/pwc/id-salt`; first 16 bytes in lower-case hex |
| States | Ready; syncing while history loads; locked behind Lock Wallet. Unopened wallets are not listed |
| Signing accounts | Software single-sig P2WPKH: PSBT and `bip322-simple`; software single-sig P2PKH: `legacy` messages; USB hardware single-sig P2WPKH: PSBT. Other single-sig P2WPKH and P2PKH accounts are read-only; multisig, nested SegWit, Taproot and silent-payment accounts are not exposed (the SDK represents P2WPKH and P2PKH only) |
| Passwords | Asked after approval, in a separate dialog; one decrypted copy per signature, bound to that request, valid 2 minutes, cleared afterwards (REQ-017) |
| Fees and broadcast | Connected-node estimates only; broadcast through the current connection within 30 seconds, `NETWORK_UNAVAILABLE` when offline, unreachable or late (REQ-017) |
| Replay protection | REQ-011 check and acknowledgement before approving a PWC signature; the clearance covers the PWC broadcast of that transaction for 30 minutes; other PWC broadcasts on mainnet and signet get `POLICY_VIOLATION` (REQ-017) |
| Access lifetime | LOCAL and ordinary REMOTE pairings and their grants end when PWC stops; these applications pair and request access again after a wallet restart or when PWC is turned off and on. Browser extension pairings, their websites and the websites' grants are kept (REQ-021). Wallet and account IDs remain stable. |
| Browser extensions | Off by default; see REQ-021 |
| Platforms | linux-x86_64, linux-aarch64, macos-aarch64, windows-x86_64. Intel Macs show PWC as unavailable; CI builds no Intel DMG |

Prompts follow PWC-UX-001: pairing shows the peer process and the six-digit code, with the claimed name marked unverified; permission prompts let the user narrow scopes, accounts, expiry and amount limits; PSBT prompts show the SDK-computed outputs, fee, fee rate, total leaving the account and change; message prompts show the exact message, address and format. Withdrawn prompts close automatically and closing a prompt rejects it. Endpoint errors (already running, name taken, unsafe directory, path too long, I/O) are reported in the PWC page without affecting the rest of the wallet.

## REQ-015: Single CI workflow — adopted

`.github/workflows/ci.yaml` (workflow name `CI`) holds every PR check as three jobs, so one build of a CI service that runs one workflow at a time covers all of them:

| Job | Runner | Checks |
|---|---|---|
| `tests` | `ubuntu-22.04` | Packaging checks, regression and desktop tests under Xvfb |
| `windows-installer` | `windows-2022` | Regression tests, MSI build, silent installation, installed version and PWC native library |
| `macos-dmg` | `macos-15` | Regression tests, Apple Silicon app and DMG, mounted-image checks, ad hoc signature and PWC native library |

Workflow steps that run Gradle receive the read-only `PWC_PACKAGES_TOKEN` secret to download the PWC SDK (REQ-022). CI jobs can run on self-hosted Buildkite agents without a workflow token. The `actions/setup-java` steps use an empty `token` input. Apple Silicon DMGs are built in CI, and the manual Package workflow also builds Intel DMGs.

## REQ-016: Test coverage reports in CI — adopted

Every job of `ci.yaml` runs `:jacocoTestReport` after `:test`. The report covers the main source set under the `:test` suite only; `desktopTest` and `verifyCheckpoint` run without the JaCoCo agent. The interface-only and hardware card driver packages `control`, `glyphfont`, `keystoreimport`, `settings`, `terminal`, `transaction`, `io/ckcard`, `io/keycard` and `io/satochip` are excluded from the report; mixed packages such as `wallet`, `pwc` and the root package are included. Each job prints the line and branch coverage in its log and uploads the HTML and XML report as an artifact:

| Job | Artifact |
|---|---|
| `tests` | `PurityWallet-linux-coverage` |
| `windows-installer` | `PurityWallet-windows-coverage` |
| `macos-dmg` | `PurityWallet-macos-arm64-coverage` |

Coverage never fails a build and is not uploaded to an external service.

## REQ-017: PWC backend never waits — adopted

The PWC Java Provider SDK calls the wallet backend serially and releases its state lock for each call. A slow backend method delays other Core requests. The wallet backend methods run within bounded time independently of the JavaFX thread and user prompts.

| Item | Specification |
|---|---|
| SDK | `org.bitcoinpurity.pwc:pwc-provider-java:0.4.0`, the published jar from GitHub Packages (REQ-022). `local.hello` reports the REQ-014 provider id. |
| Wallet data | Read from an immutable view of the open wallets and the connection, republished by the JavaFX thread after wallet and connection events; no backend method touches JavaFX objects or live wallet models |
| New addresses | Chosen from the view, never handed out twice in a session; the label and gap limit are applied to the wallet on the JavaFX thread without waiting |
| User interaction | Only in the prompt flow, after the user approves and before the prompt is answered: replay acknowledgement, password, device confirmation |
| Hardware signing | The device dialog runs in the PSBT prompt flow; `signPsbt` uses the verified device signatures for that exact PSBT, account and inputs; cancelling, unplugging or a withdrawn prompt rejects the request |
| Kept approvals | A decrypted wallet or device signature is bound to the account and the exact PSBT and inputs (or message, address and format), used once and valid 2 minutes; decrypted keys are cleared after use or expiry |
| Replay clearance | Recorded in the PSBT prompt when the check was absent or the user acknowledged a shared or unknown result; matched to the broadcast by version, lock time, inputs with sequences and outputs; valid 30 minutes and consumed by a successful broadcast |
| Uncleared broadcast | On mainnet and Purity signet, `POLICY_VIOLATION` without a dialog or network request; the user can broadcast from the wallet UI under REQ-011. Regtest needs no clearance |
| Broadcast limit | 30 seconds; timeout or unreachable server `NETWORK_UNAVAILABLE`; server refusal `TRANSACTION_REJECTED`; the txid is returned in display order |
| Errors | Backend methods return valid results or throw `PwcException`; unexpected failures become `INTERNAL_ERROR` (or an empty answer for methods without errors) and are logged |
| Host calls | The remote pairing call runs on a background thread while the user answers on the JavaFX thread. The settings page lists clients and grants and handles revocation and unpairing on the JavaFX thread. |

Acceptance: regression tests first, then an end-to-end regtest run with test wallets and the pwc-spec Python client (`pwc-client-ffi`, `try_spend.py` flow): a self-transfer reaches the mempool, and a second application's `account.getBalance` is answered within 2 seconds while the first application's signing prompt is open.

## REQ-018: Upstream Sparrow security sync — adopted

Upstream Sparrow changes after fork point `d61b2a6` are brought in by batches, security fixes first, as cherry-picks that record the upstream commit. The analysis and batch plan are in the migration report.

| Item | Specification |
|---|---|
| Kept behaviour | PurityWallet branding, Purity network defaults and header validation, removed fiat, external fee and update services, REQ-011 legacy-chain checks, PWC |
| Dependencies | drongo and lark sources are not modified; their pins move to upstream revisions in batch 2 (decision of 2026-11-28) |
| Batch 1 | Tor 0.4.9.5 (`io.matthewnelson.kmp-tor` resources 409.5.0), JavaFX 27.0.1 with the upstream QR camera, macOS save dialog and macOS texture size fixes, Jackson 2.21.8 |
| Bundled JDK | Updated separately by TASK-022 |
| Tor 0.4.9.16 | Not adopted (decision of 2026-11-28): upstream takes it from resources republished under `com.sparrowwallet`; Tor stays at 0.4.9.5 from kmp-tor |
| Batch 2 | drongo `aa75a9b` and lark `631ddbe` (the upstream pins), the Sparrow commits that move the drongo pin, tern 1.1.4; testnet5 cannot start and offers no public servers |
| Batch 3 | Remaining key, wallet file, backup and payment protections, with Flyway 13.12.1 and its validation of wallet database contents before opening; locked wallets are not offered for auth47, LNURL-auth, `bitcoin:` URIs or donations |
| Batch 4 | Upstream proxy, Tor and TLS fixes; Bitcoin Core RPC and PayNym avatars over the tern HTTP client; no auth47, LNURL-auth, payjoin or BIP 353 request while internal Tor is starting |
| Batch 5 | Upstream reorg, proof, response size, batching, gap limit and silent payment scan fixes; Purity checkpoints kept; log `puritywallet.log` capped at 10 MB with one backup; wallet migration V11 still opens in earlier releases |
| Batch 6 | Upstream screen reader and keyboard access in upstream order; remaining send, transaction, device, terminal and Bitcoin Core fixes; jzbar 0.5.0; `1 234,56` unit format; dependencies from Maven Central instead of `code.sparrowwallet.com`; titles say PurityWallet; Bitcoin Purity Core keeps one wallet transaction request at a time |
| 2.5.7 release check | Verify Download does not report a file that holds its own signature as signed directly; the file is checked against the hashes of the signed manifest (`62b2f7e`, the one change of the upstream `2.5.7` tag that the batches left out) |
| Acceptance | Strict dependency verification; regression, desktop and packaging tests pass |

## REQ-019: Show Log File opens the PurityWallet log — adopted

| Item | Specification |
|---|---|
| Menu | Help > Show Log File opens `puritywallet.log` in the PurityWallet state directory (`Storage.getStateHome()`), or reports "Log file unavailable" with that path when it does not exist |
| Directory | The logback `appDir` (`PropertyDefiner`, application `puritywallet`) and `Storage.getStateHome()` (storage name `PurityWallet`) resolve to the same state directory |
| Messages | Error messages that refer to the log name `puritywallet.log` |
| Home with log level | With `-d`, the log is written to the configured home also when `-l` is given: the home is set before the log level starts logging |
| Acceptance | A packaging check ties the menu's file name to the `FILE` appender's file name; a regression test launches with `-l` and `-d` and finds the log in the configured home only |

## REQ-020: Checkpoint gate before packaging — adopted

| Item | Specification |
|---|---|
| Workflow | `.github/workflows/package.yaml` runs on manual dispatch or when a GitHub release is published |
| Gate | The `verify-checkpoint` job runs `./gradlew :verifyCheckpoint` on `ubuntu-22.04` with the pinned Temurin release |
| Packaging | The `build` matrix job `needs: verify-checkpoint`; no package is built when the gate fails |
| Release assets | Match the published tag to the application package version. Build only the Windows x64 MSI and Apple Silicon DMG, then attach both installers and their SHA-256 files to the release after both builds pass |
| PR CI | Unchanged; `ci.yaml` keeps its three jobs and does not contact the live Electrum servers |

## REQ-021: Browser extensions through REMOTE — adopted

Web pages use PurityWallet through a PWC browser extension in bridge mode (PWC-TRANSPORT-BROWSER v0.2.0 §7). The extension pairs over REMOTE as a delegator (PWC-TRANSPORT-REMOTE v0.2.0 §4.6) and forwards each website's requests with its origin; each website is a delegated principal with its own grants (§6.2). On the same computer it reaches the wallet through the wallet's loopback relay (§5.7). The SDK 0.4.0 implements the protocol; the wallet adds the items below. PurityWallet ships no extension; its only public relay is the default of REQ-024.

| Item | Specification |
|---|---|
| Switch | Settings → PWC → **Allow browser extensions**, below Enable PWC and only while it is on; off by default. The first time it is turned on, a confirmation names the port and states what a paired extension may do. Changing it restarts PWC |
| Off | No TCP listener; the Provider refuses delegation, so a `delegator=1` link fails with `DELEGATION_DISABLED` before any prompt and the PWC page says to turn the switch on. Paired extensions stay paired, are marked off in the list and can be unpaired |
| On | Provider config with delegation; loopback relay on `ws://127.0.0.1:27180` (bound to 127.0.0.1 only); REMOTE starts with PWC with the loopback relay as its first relay |
| Port | **Change Port…** accepts 1024–65535 and restarts PWC when the switch is on. Extensions keep the relay they paired with, so the wallet warns before the change that they must pair again |
| Port taken | The relay's I/O error leaves LOCAL running; an error dialog and the PWC page name the port and tell the user to choose another. The wallet never uses a relay another program runs |
| Pairing | **Pair Remote App** with the pasted `pwc-remote:` link (no OS link handler). The relay field starts with the loopback relay and the default relay (REQ-024); the listed relays join the loopback relay, and a changed list restarts REMOTE only. The call runs on a background thread |
| Pairing errors | `INVALID_URI`, `REFUSED`, `EXPIRED`, `RELAY_UNAVAILABLE`, `DELEGATION_DISABLED`, `INVALID_RELAY` each have their own message |
| Delegator prompt | Title **Pair Browser Extension**; the three PWC-UX-001 §7 statements (acts for websites, the wallet trusts the addresses it reports, each website still asks for permission); claimed name marked unverified; relays; six-digit code in large digits; Approve and Reject. The code stays on the PWC page after approval until the next pairing |
| Website prompts | Permission, PSBT and message prompts for a delegated request say "A website asks…" and show the website origin, the extension's claimed name as the path ("browser extension, name not verified") and, for a private window, **Private browsing window**. The permission prompt of an extension or a website outside a private window offers **Until revoked** and says the access is kept across restarts; the grants table shows such grants without expiry as **No expiry**. Other requests, private websites included, keep REQ-014 expiry wording |
| Paired list | Extensions show as "Browser extension, acts for websites"; selecting one lists its websites (origin, private or normal window) and selecting a website shows its grants. **Revoke Website** removes one website and its grants; the extension stays paired. Unpairing an extension warns that its websites (with their count) and their access are removed |
| Persistence | Extension pairings, their websites and the websites' grants survive PWC and wallet restarts. LOCAL and ordinary REMOTE pairings are ended at start and stop; their grants stay in the SDK state as revoked records (Core §6 lets a Provider retain them) and are not shown. Websites in private windows are not kept (SDK) |
| Snapshot | SDK `saveState()` in `<data dir>/pwc/provider-snapshot`, owner-only (as the ID salt and an unencrypted wallet file) and replaced atomically; restored with `Provider.withState`. Written after pairing, revoking, unpairing and stopping, and within one second of a Client change (the SDK has no change callback). An unreadable snapshot is renamed `provider-snapshot.unreadable-*`, PWC starts without pairings and the page says extensions must pair again. A crash within that second can restore access the Client changed meanwhile |

Acceptance: tests first. Service tests: no port while off, `DELEGATION_DISABLED` without a prompt, the relay on 127.0.0.1 only, a taken port, relay lists, snapshot saving and restore. Desktop tests check the delegator pairing prompt, website prompts and the browser switch; the `remote_peer --delegator` end-to-end test was removed with the submodule (REQ-022).

## REQ-022: Use the SDK's published jar — adopted

The wallet depends on the jar pwc-spec publishes instead of building the SDK.

| Item | Specification |
|---|---|
| Repository | `https://maven.pkg.github.com/BitcoinPurity/pwc-spec`, group `org.bitcoinpurity.pwc` only; credentials from `PWC_PACKAGES_USER` and `PWC_PACKAGES_TOKEN` |
| CI | Each Gradle step of `ci.yaml`, `package.yaml` and `dependency-verification.yaml` gets `PWC_PACKAGES_USER: ${{ github.actor }}` and the `PWC_PACKAGES_TOKEN` secret at step level; no Rust toolchain is installed |
| Verification | SHA-512 of `pwc-provider-java-0.4.0.jar` and `.module` in `gradle/verification-metadata.xml` |
| Removed | The `pwc-spec` submodule, `includeBuild`, `.github/actions/setup-pwc-build` and the desktop tests that ran `remote_peer` |
| Packaging | Unchanged: the jar's library for the build platform goes to the runtime `lib` directory |

Acceptance: tests first. Packaging checks, regression tests, desktop tests and `:jpackageImage` pass with the published jar.

## REQ-023: PWC REMOTE test page — adopted

A test tool, not part of any package.

| Item | Specification |
|---|---|
| Location | `tools/pwc-remote-test-page/`: `index.html`, `app.js`, `pwc-client.js`, `relay.mjs`, `package.json` with its lock file, `README.md`, `LICENSE-THIRD-PARTY.txt` |
| Client | `pwc-client-js` of pwc-spec at `015a81e`, bundled by esbuild 0.25.12; pairing kept in the page's `localStorage` |
| Relay | `wss://relay.bitcoinpurity.org`, the page's default (REQ-024), or `relay.mjs` (Node.js, `ws` 8.18.3) on `ws://127.0.0.1:7777` without Internet access; the wallet's loopback relay refuses web pages (REMOTE §5.7) |
| Wallet | Pair Remote App with the page's relay among the Wallet relays; the page is an ordinary REMOTE pairing that ends when PWC stops |
| Requests | Capabilities, session, permissions, wallets, accounts, balances, receive addresses, message signing, any method |

Acceptance: tests first. Packaging checks for the files, the relay address, English text and license notices; a run against the pwc-spec demo wallet in Chromium and against PurityWallet on signet.

## REQ-024: Default public relay — adopted

The wallet and the test page default to one public relay, so a remote pairing needs no relay to be entered. This amends REQ-014, REQ-021 and REQ-023.

| Item | Specification |
|---|---|
| Relay | `wss://relay.bitcoinpurity.org` (`PwcService.DEFAULT_RELAY`) |
| Pair Remote App | **Wallet relays** starts with the default relay; with Allow browser extensions on, with the loopback relay and then the default relay. The user can replace or remove it before pairing |
| Other relays | Once REMOTE runs with a relay other than the loopback relay, the field shows the relays in use, without the default relay |
| Connection | Only a pairing started with the default relay in the list connects to it; PWC start does not. A browser extension pairing uses it with the loopback relay unless the user removes it |
| Test page | `tools/pwc-remote-test-page/index.html` defaults to the same relay; `relay.mjs` remains for use without Internet access |

Acceptance: tests first. A service test for the offered relays with browser extensions off and on and with other relays in use; the packaging check for the page's default relay.
