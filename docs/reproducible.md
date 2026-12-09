<!-- Modified for PurityWallet on 2026-10-27; see LICENSE and NOTICE. -->
# PurityWallet builds

Build with the pinned JDK and dependency commits below. PurityWallet binaries
must be compared with a matching PurityWallet source revision; Sparrow release
binaries and signing keys do not authenticate PurityWallet releases.

The inherited build process is described below. Cross-platform reproducibility
and signed releases must be verified separately for each PurityWallet release.

## Reproducing a release

### Install Java

Because PurityWallet bundles a Java runtime in the release binaries, it is essential to have the same version of Java installed when creating the release.
The inherited Sparrow build used Eclipse Temurin 18.0.1+10 for Sparrow v1.6.6 through v1.9.1, and 22.0.2+9 for Sparrow v2.0.0 through v2.3.1. The current PurityWallet build uses Eclipse Temurin 25.0.5.1+2.

Note: Do not install Java using a system package manager (e.g. apt, dnf, rpm). 
Linux packages replace the JDK's bundled `cacerts` file with a symlink to the system CA certificates, which differ from those in the release tarballs and will produce a non-reproducible build.

#### Java from Adoptium github repo

It is available for all supported platforms from [Eclipse Temurin 25.0.5.1+2](https://github.com/adoptium/temurin25-binaries/releases/tag/jdk-25.0.5.1%2B2).

For reference, the downloads are as follows:
- [Linux x64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz)
- [Linux aarch64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_aarch64_linux_hotspot_25.0.5.1_2.tar.gz)
- [macOS x64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_mac_hotspot_25.0.5.1_2.tar.gz)
- [macOS aarch64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_aarch64_mac_hotspot_25.0.5.1_2.tar.gz)
- [Windows x64](https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_windows_hotspot_25.0.5.1_2.zip)

On Linux, extract the tarball and set `JAVA_HOME` to use it for the build:
```shell
tar -xzf OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz
export JAVA_HOME="$PWD/jdk-25.0.5.1+2"
export PATH="$JAVA_HOME/bin:$PATH"
```

#### Using a local JDK with SDKMAN

With [SDKMAN](https://sdkman.io/), register the extracted JDK from Adoptium under the name in `.sdkmanrc`. Set `JAVA_HOME` to the extracted JDK home first. On macOS, use the `Contents/Home` directory inside the extracted bundle.

```shell
sdk install java 25.0.5.1-2-temurin "$JAVA_HOME"
sdk env
```

### Other requirements

Install Rust **1.97.0** with Cargo and the host C compiler and linker. Gradle builds the PWC SDK from the pinned `pwc-spec` submodule and uses its Cargo lockfile for the JNI library. Set `CARGO` to the absolute Cargo executable if Gradle cannot find Cargo on `PATH`.

Other packages may also be necessary to build depending on the platform. On Debian/Ubuntu systems:
```shell
sudo apt install -y rpm fakeroot binutils
```

### Building the binaries

First, assign a temporary variable in your shell for the specific release you want to build. For the current one specify:

```shell
GIT_TAG="<PurityWallet release tag>"
```

The project can then be initially cloned as follows:

```shell
git clone --recursive --branch "${GIT_TAG}" https://github.com/PurityWallet/PurityWalletPC.git
```

If you already have the PurityWalletPC repo cloned, fetch all new updates and checkout the release. For this, change into your local PurityWalletPC folder and execute:

```shell
cd {yourPathToPurityWalletPC}/PurityWalletPC
git pull --recurse-submodules
git checkout "${GIT_TAG}"
```

Note - there is an additional step if you updated rather than initially cloned your repo at `GIT_TAG`. 
This is due to the Git submodules which need to be checked out to the commit state they had at the time of the release. 
Only then your build will be comparable to the provided one in the release section of Github. 
To checkout the submodule to the correct commit for `GIT_TAG`, additionally run:

```shell
git submodule update --checkout
```

Thereafter, building should be straightforward. If not already done, change into the PurityWalletPC folder and run:

```shell
cd {yourPathToPurityWalletPC}/PurityWalletPC  # if you aren't already in the PurityWalletPC folder
./gradlew jpackage
```

The binaries (and installers) will be placed in the `build/jpackage` folder.

### Verifying the binaries are identical

Verify the built binaries against the released binaries on https://github.com/PurityWallet/PurityWalletPC/releases.

Note that you will be verifying the files in the `build/jpackage/puritywallet` folder against either the `.tar.gz` or `.zip` releases.
Download either of these depending on your platform and extract the contents to a folder (in the following example, `/tmp`).
Then compare all of the folders and files recursively:

```shell
diff -r build/jpackage/puritywallet /tmp/puritywallet
```

This command should have no output indicating that the two folders (and all their contents) are identical.

If there is output, please open an issue with detailed instructions to reproduce, including build system platform.

## Windows x64 MSI installer

Windows MSI packaging requires a Windows host, the pinned Temurin 25.0.5.1+2 JDK and WiX Toolset 3.x (`candle.exe` and `light.exe` on PATH). The current custom WiX template uses the WiX 3 schema.

Run on Windows:

```powershell
python src/test/packaging_test.py
./gradlew :test :jpackage
```

The Windows build is the `windows-installer` job of the CI workflow, `.github/workflows/ci.yaml`. It runs on `windows-2022`, tests the project, builds an MSI, installs it on the disposable runner and checks the installed `puritywallet.exe --version` output. It uploads `puritywallet-1.2.0-windows-x64.msi` and its SHA-256 file. MSI product metadata uses the same version `1.2.0`. The installer is not Authenticode-signed.

A push to `codex/puritywallet-windows-1.0.0b` starts the CI workflow; it can also be dispatched manually once the workflow is registered on the repository's default branch. Publishing the current local changes to GitHub requires user approval before any push. The workflow does not create a public release or merge changes.

The first verified Windows build is [run 40490528703](https://github.com/PurityWallet/PurityWalletPC/actions/runs/40490528703), built from commit `e47afe4d7a8441fe3d0ce1300fdba736d1b746e7`. Its MSI passed installation and installed-version checks on the Windows runner. Artifact size and checksums are recorded in [TASK-004](tasks/TASK-004.md).

## macOS CI DMGs

The `macos-dmg` job of the CI workflow (`.github/workflows/ci.yaml`) runs alongside Windows packaging for PRs targeting master, pushes to master and manual dispatch. A native `macos-15` runner builds the Apple Silicon package with Temurin 25.0.5.1+2; CI builds no Intel package. Gradle runs regression tests and produces `build/jpackage/puritywallet.app`; the workflow applies an ad hoc signature and creates a compressed DMG containing the app and an Applications shortcut.

CI mounts the DMG read-only and checks the launcher architecture, bundle identifier, bundle versions, code signature and `--version` output before uploading. Download `PurityWallet-1.2.0-macos-arm64` from the successful run's **Artifacts** section. It contains `puritywallet-1.2.0-macos-arm64.dmg` and its `.sha256` file. Extract both into the same directory and run `shasum -a 256 -c puritywallet-1.2.0-macos-arm64.dmg.sha256` to verify the checksum.

These artifacts are ad hoc signed, without Developer ID signing or Apple notarization. Neither the CI workflow nor the manually dispatched `Package` workflow uses Apple signing credentials; both can create macOS DMGs without them. Official signing and notarization must run locally. Never upload signing private keys, certificates containing private keys, passwords or notarization credentials to GitHub repositories, Secrets, logs or artifacts. No GitHub Release is created by these workflows.

Official signing and notarization are deferred until the Apple Developer account's organization conversion is complete. CI installer generation can proceed in the meantime.
