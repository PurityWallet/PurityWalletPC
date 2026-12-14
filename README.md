<!-- Modified for PurityWallet on 2026-10-27; see LICENSE and NOTICE. -->
# PurityWallet

Current release version: **1.2.0**.

PurityWallet is a desktop wallet for the **Bitcoin Purity** blockchain, derived from Sparrow Wallet. Its full and short product names are both **PurityWallet**.

Website: [bitcoininstitute.com.au](https://bitcoininstitute.com.au).
Source and releases: [PurityWallet/PurityWalletPC](https://github.com/PurityWallet/PurityWalletPC).

## Build and run

Use Eclipse Temurin **25.0.5.1+2** (the release JDK), with `JAVA_HOME` pointing to it.
Gradle downloads the PWC Java Provider SDK from GitHub Packages, which requires a token even for public packages. Set `PWC_PACKAGES_USER` to your GitHub user name and `PWC_PACKAGES_TOKEN` to a token with the `read:packages` scope.

```sh
git clone --recursive https://github.com/PurityWallet/PurityWalletPC.git
cd PurityWalletPC
./gradlew test
python3 src/test/packaging_test.py
./puritywallet
```

On Windows use `puritywallet.bat`. Packaged executables are `puritywallet` / `puritywallet.exe`.

```sh
./puritywallet --help
./puritywallet --version
./puritywallet --dir /path/to/puritywallet
./puritywallet --terminal
./gradlew jpackage
```

Distributions are generated under `build/jpackage`. See [build documentation](docs/reproducible.md).

To pair an app on another device, open **Settings → PWC → Pair Remote App**, paste the app's pairing link, and keep or change the wallet's relay URLs, which start with `wss://relay.bitcoinpurity.org`. After approving in PurityWallet, verify the six-digit code in the remote app. The app requests wallet access separately. These pairings and grants end when PWC stops.

To try PWC REMOTE from a browser without an extension, see [tools/pwc-remote-test-page](tools/pwc-remote-test-page/README.md).

To let websites use the wallet through a PWC browser extension, turn on **Settings → PWC → Allow browser extensions** (off by default). PurityWallet then listens on `127.0.0.1` port 27180 (changeable) for extensions on the same computer. Paste the extension's pairing link into **Pair Remote App** and compare the six-digit code. Each website asks for its own access; manage websites under **Paired applications**. Extension pairings and website access are kept across restarts.

CI builds Windows x64 MSI installers and macOS Apple Silicon DMGs for PRs targeting `master` and pushes to `master`; manual dispatch is also available. Download installers and SHA-256 files from each successful workflow run's **Artifacts** section in [GitHub Actions](https://github.com/PurityWallet/PurityWalletPC/actions). macOS CI apps use ad hoc signatures without Apple notarization.

## Bitcoin Purity

- Public Electrum: `ssl://electrum.bitcoinpurity.org:50002`.
- Explorer and fallback broadcast: [mempool.bitcoinpurity.org](https://mempool.bitcoinpurity.org).
- Private Electrum and Bitcoin Purity Core nodes can also be configured.
- Mainnet headers are validated forward from the shared checkpoint **961631**, with the fixed Purity activation hash at **961637** and integer **ASERT** (600-second spacing, one-day half-life).
- Bitcoin-compatible addresses, PSBT, `bitcoin:` payment URIs and BTC/sats amount encoding are retained, matching the existing mobile PurityWallet. BTC market-price sources and Sparrow automatic updates are disabled.
- Bitcoin testnet, testnet4 and Signet are not configured as Purity networks; startup rejects them. Development regtest remains available with `--network regtest`.

## Application data

PurityWallet has its own application identity and never automatically imports Sparrow configuration or wallets.

| Platform | Default home |
| --- | --- |
| macOS / Linux | `~/.puritywallet` |
| Windows | `%APPDATA%/PurityWallet` |

The existing XDG directory mechanism is retained with the `puritywallet` directory name. Logs are named `puritywallet.log`. The home override is `-Dpuritywallet.home=...`; the network environment variable is `PURITYWALLET_NETWORK`.

## Brand assets

Application and UI icons reuse the mobile PurityWallet project's transparent blue-and-white logo. See [asset provenance and sizes](docs/branding.md). All project documentation is maintained in English.

## License and attribution

The actual upstream Sparrow Wallet source is licensed under **Apache License 2.0**, not GPLv2. PurityWallet retains the original [LICENSE](LICENSE), upstream attribution and the modification statement in [NOTICE](NOTICE). ASERT-related MIT attribution is included under [THIRD-PARTY-LICENSES](THIRD-PARTY-LICENSES).

Distribution images include these notices in the bundled runtime's `legal/puritywallet` directory. Dependencies retain their own licenses. Internal Java package names, wallet-file magic and hardware-wallet menu names remain compatible with upstream.

## Mobile requirement adaptation and verification

Fees use the connected node; manual fees remain available. Fiat controls and automatic update checks are unavailable. About Donate selects an open wallet and uses the normal amount-free Send workflow; the shipped invalid recipient placeholder prevents payment until configured.

```sh
./gradlew :test
./gradlew :desktopTest
./gradlew :verifyCheckpoint
```

The desktop tests require a graphical session. The network gate performs read-only checkpoint and full mainnet sync/replay/inclusion-proof checks in an isolated home. See [migration results](docs/migration-report.md) and the [task index](docs/tasks/README.md).
