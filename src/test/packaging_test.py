import pathlib
import hashlib
import struct
import plistlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]

PWC_TOKEN = "PWC_PACKAGES_TOKEN: ${{ secrets.PWC_PACKAGES_TOKEN }}"
PWC_USER = "PWC_PACKAGES_USER: ${{ github.actor }}"

class PackagingTest(unittest.TestCase):
    def assert_only_pwc_packages_secret(self, workflow):
        """The read-only GitHub Packages token for the PWC SDK is the only secret a workflow may use (REQ-022)."""
        self.assertIn(PWC_TOKEN, workflow)
        self.assertIn(PWC_USER, workflow)
        self.assertNotIn("secrets.", workflow.replace("secrets.PWC_PACKAGES_TOKEN", ""))
        for line in workflow.splitlines():
            if "PWC_PACKAGES_TOKEN:" in line:
                self.assertEqual(10, len(line) - len(line.lstrip(" ")), "the token is passed to individual steps only: " + line)

    def test_release_version(self):
        build = (ROOT / "build.gradle").read_text()
        self.assertIn("version = '1.2.2'", build)
        self.assertIn('appVersion = "${version}"', build)
        with (ROOT / "src/main/deploy/package/macos/Info.plist").open("rb") as stream:
            info = plistlib.load(stream)
        self.assertEqual("1.2.2", info["CFBundleShortVersionString"])
        self.assertEqual("1.2.2", info["CFBundleVersion"])

    def test_wallet_launcher_defaults_do_not_enable_oom_heap_dumps(self):
        build = (ROOT / "build.gradle").read_text()
        for setting in ("applicationDefaultJvmArgs", "jvmArgs"):
            defaults = re.findall(rf"(?m)^\s*{setting}\s*\+?=\s*\[([^\]]*)\]", build)
            self.assertTrue(defaults, setting)
            for args in defaults:
                self.assertNotIn("-XX:+HeapDumpOnOutOfMemoryError", args, setting)

    def test_launchers(self):
        self.assertTrue((ROOT / "puritywallet").is_file())
        self.assertTrue((ROOT / "puritywallet.bat").is_file())
        self.assertFalse((ROOT / "sparrow").exists())
        build = (ROOT / "build.gradle").read_text()
        self.assertIn("name = 'puritywallet'", build)
        self.assertIn('imageName = "puritywallet"', build)
        self.assertNotIn("Craig Raw (UPLVMSK9D7)", build)

    def test_builds_pin_the_exact_temurin_release(self):
        for path, java_steps in (
            (".github/workflows/ci.yaml", 3),
            (".github/workflows/package.yaml", 2),
            (".github/actions/update-gradle-verification/action.yaml", 1),
        ):
            with self.subTest(path=path):
                config = (ROOT / path).read_text()
                self.assertEqual(java_steps, config.count("uses: actions/setup-java@"))
                self.assertEqual(["temurin"] * java_steps, re.findall(r"(?m)^ +distribution: '?([^'\n]+)'?$", config))
                self.assertEqual(["25.0.5+100000002.0.LTS"] * java_steps, re.findall(r"(?m)^ +java-version: '([^']+)'", config))

    def test_ci_is_one_workflow_with_three_jobs(self):
        """REQ-015: one workflow, so a CI service that runs one workflow per build covers every check."""
        for name in ["test.yaml", "windows-package.yaml", "macos-package.yaml"]:
            self.assertFalse((ROOT / ".github/workflows" / name).exists(), name)
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("name: CI", workflow)
        self.assertRegex(workflow, r"(?m)^  tests:\n    runs-on: ubuntu-22.04$")
        self.assertRegex(workflow, r"(?m)^  windows-installer:\n    runs-on: windows-2022$")
        self.assertRegex(workflow, r"(?m)^  macos-dmg:\n    runs-on: macos-15$")
        self.assertNotIn("macos-15-intel", workflow)
        self.assertNotIn("matrix:", workflow)

    def test_ci_requests_no_github_token(self):
        """REQ-015: self-hosted Buildkite agents receive no workflow token, so no step may read one (the repository is public)."""
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertNotIn("github.token", workflow)
        self.assertNotIn("GITHUB_TOKEN", workflow)
        # setup-java's token input defaults to github.token
        self.assertEqual(workflow.count("uses: actions/setup-java@"), workflow.count("          token: ''\n"))

    def test_ci_runs_for_pr_updates_master_pushes_and_dispatch(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertRegex(workflow, r"(?m)^  pull_request:\n    branches: \[master\]$")
        self.assertRegex(workflow, r"(?m)^  push:\n    branches:\n      - master$")
        self.assertIn("  workflow_dispatch:", workflow)
        self.assertIn("  contents: read", workflow)
        self.assertNotIn("pull_request_target", workflow)
        self.assert_only_pwc_packages_secret(workflow)

    def test_ci_tests_include_desktop_and_isolated_data(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("submodules: recursive", workflow)
        self.assertIn("python3 src/test/packaging_test.py", workflow)
        self.assertIn("xvfb-run --auto-servernum ./gradlew :test :desktopTest", workflow)
        # Ubuntu 24.04 self-hosted agents name the GTK and ALSA runtimes with a t64 suffix
        self.assertIn("libgtk-3-0t64 libasound2t64", workflow)
        self.assertIn("libgtk-3-0 libasound2", workflow)
        self.assertIn("build/test-results/**", workflow)
        build = (ROOT / "build.gradle").read_text()
        self.assertIn("systemProperty 'puritywallet.home', layout.buildDirectory.dir('test-home')", build)
        self.assertIn("systemProperty 'puritywallet.home', layout.buildDirectory.dir('desktop-test-home')", build)

    def test_ci_builds_and_installs_the_windows_msi(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("./gradlew :test :jacocoTestReport :jpackage", workflow)
        # Buildkite's GitHub Actions runtime does not pass the agent's WIX variable to steps
        self.assertIn("[Environment]::GetEnvironmentVariable('WIX', 'Machine')", workflow)
        self.assertIn("puritywallet-${env:RELEASE_VERSION}-windows-x64.msi", workflow)
        self.assertIn("msiexec.exe", workflow)
        self.assertIn("--version", workflow)
        self.assertIn("actions/upload-artifact@", workflow)

    def test_ci_builds_the_apple_silicon_dmg_only(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("puritywallet-${RELEASE_VERSION}-macos-arm64.dmg", workflow)
        self.assertIn('test "$(lipo -archs "$app/Contents/MacOS/puritywallet")" = arm64', workflow)
        self.assertIn("codesign --verify --deep --strict", workflow)

    def test_package_workflow_verifies_checkpoints_before_building(self):
        """REQ-020: no package is built until the live checkpoint gate passes."""
        workflow = (ROOT / ".github/workflows/package.yaml").read_text()
        self.assertRegex(workflow, r"(?m)^  verify-checkpoint:\n    runs-on: ubuntu-22.04$")
        self.assertRegex(workflow, r"(?m)^  build:\n    needs: verify-checkpoint$")
        self.assertEqual(1, workflow.count("run: ./gradlew :verifyCheckpoint"))
        self.assertEqual(2, workflow.count("submodules: recursive"))
        self.assertNotIn("verifyCheckpoint", (ROOT / ".github/workflows/ci.yaml").read_text())

    def test_package_workflow_builds_and_uploads_published_releases(self):
        workflow = (ROOT / ".github/workflows/package.yaml").read_text()
        self.assertRegex(workflow, r"(?m)^on:\n  workflow_dispatch:\n  release:\n    types: \[published\]$")
        self.assertIn('"$GITHUB_REF_NAME" != "v$version"', workflow)
        self.assertIn("'[\"windows-2022\",\"macos-15\"]'", workflow)
        self.assertIn("github.event_name == 'release' && ':test :jpackage' || 'jpackage'", workflow)
        self.assertRegex(workflow, r"(?m)^  upload-release-assets:\n    if: github\.event_name == 'release'\n    needs: build$")
        self.assertEqual(1, workflow.count("contents: write"))
        self.assertIn('gh release upload "$RELEASE_TAG" "${missing[@]}"', workflow)

    def test_every_dependency_workflow_can_download_the_pwc_sdk(self):
        for name in ["package.yaml", "dependency-verification.yaml"]:
            self.assert_only_pwc_packages_secret((ROOT / ".github/workflows" / name).read_text())

    def test_no_workflow_builds_the_pwc_sdk(self):
        """REQ-022: the wallet uses the SDK's published jar and builds no Rust."""
        self.assertFalse((ROOT / ".github/actions/setup-pwc-build").exists())
        for path in list((ROOT / ".github/workflows").glob("*.yaml")) + list((ROOT / ".github/actions").glob("*/action.yaml")):
            text = path.read_text()
            self.assertNotIn("setup-pwc-build", text, path.name)
            self.assertNotIn("rust-toolchain", text, path.name)

    def test_pwc_sdk_dependency_and_native_library_packaging(self):
        build = (ROOT / "build.gradle").read_text()
        self.assertNotIn("pwc-spec", (ROOT / ".gitmodules").read_text())
        self.assertFalse((ROOT / "pwc-spec").exists())
        self.assertNotIn("includeBuild", (ROOT / "settings.gradle").read_text())
        self.assertIn("url = uri('https://maven.pkg.github.com/BitcoinPurity/pwc-spec')", build)
        self.assertIn("includeGroup 'org.bitcoinpurity.pwc'", build)
        self.assertIn("System.getenv('PWC_PACKAGES_TOKEN')", build)
        self.assertIn("implementation('org.bitcoinpurity.pwc:pwc-provider-java:0.4.0')", build)
        self.assertNotIn("remotePeer", build)
        verification = (ROOT / "gradle/verification-metadata.xml").read_text()
        self.assertIn('<component group="org.bitcoinpurity.pwc" name="pwc-provider-java" version="0.4.0">', verification)
        self.assertEqual(2, build.count('"--enable-native-access=org.bitcoinpurity.pwc.provider"'))
        self.assertIn("glob:/org.bitcoinpurity.pwc.provider/org/bitcoinpurity/pwc/provider/native/**", build)
        self.assertIn("'pwc-provider-java-'   : \"org/bitcoinpurity/pwc/provider/native/${pwcPlatform}/*\"", build)
        self.assertIn("-Djava.library.path=$ROOTDIR\\\\runtime\\\\lib", build)
        self.assertIn("requires org.bitcoinpurity.pwc.provider;", (ROOT / "src/main/java/module-info.java").read_text())
        self.assertIn("PWC-Provider-SDK-MIT.txt", (ROOT / "NOTICE").read_text())
        self.assertIn("MIT License", (ROOT / "THIRD-PARTY-LICENSES/PWC-Provider-SDK-MIT.txt").read_text())

    def test_packaged_apps_load_the_pwc_library_from_the_runtime(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("runtime\\lib\\pwc_provider_jni.dll", workflow)
        # On Windows the SDK 0.2.0 demo listens on the named pipe and never exits, so the check must not wait for it
        self.assertNotIn("cannot determine the endpoint directory", workflow)
        self.assertNotIn("pwccheck.exe') -Wait", workflow)
        self.assertIn("Stop-Process -Id $pwccheck.Id", workflow)
        # Self-hosted agents keep installed products between runs, so the test install must always be removed
        uninstall = workflow.index("name: Uninstall the test installation")
        self.assertIn("if: always()", workflow[uninstall:uninstall + 120])
        self.assertIn('msiexec.exe -ArgumentList "/x', workflow[uninstall:])
        self.assertIn("libpwc_provider_jni.dylib", workflow)
        self.assertIn("pwc-provider listening on", workflow)
        # macOS limits socket paths to 104 bytes, which runner temporary directories can exceed
        self.assertIn('pwc_dir="$(mktemp -d /tmp/pwc.XXXXXX)"', workflow)

    def test_ci_reports_regression_test_coverage_in_every_job(self):
        workflow = (ROOT / ".github/workflows/ci.yaml").read_text()
        self.assertIn("./gradlew :test :desktopTest :jacocoTestReport", workflow)
        self.assertEqual(2, workflow.count("./gradlew :test :jacocoTestReport :jpackage"))
        for name in ("linux", "windows", "macos-arm64"):
            artifact = workflow.index(f"name: PurityWallet-{name}-coverage")
            self.assertIn("build/reports/jacoco/test/", workflow[artifact:artifact + 200])
        build = (ROOT / "build.gradle").read_text()
        self.assertIn("id 'jacoco'", build)
        self.assertIn("xml.required = true", build)
        self.assertIn("html.required = true", build)
        # Coverage is reported only, and only for the :test suite
        self.assertNotIn("jacocoTestCoverageVerification", build)
        self.assertEqual(2, build.count("jacoco.enabled = false"))
        # JavaFX and terminal interface packages and hardware card drivers are left out of the report
        for package in ("control", "glyphfont", "keystoreimport", "settings", "terminal", "transaction", "io/ckcard", "io/keycard", "io/satochip"):
            self.assertIn(f"'com/sparrowwallet/sparrow/{package}/**'", build)
        verification = (ROOT / "gradle/verification-metadata.xml").read_text()
        self.assertIn('id="A413F67D71BEEC23ADD0CE0ACB43338E060CF9FA" group="org.jacoco"', verification)
        self.assertIn("pub    CB43338E060CF9FA", (ROOT / "gradle/verification-keyring.keys").read_text())

    def test_macos_identity(self):
        with (ROOT / "src/main/deploy/package/macos/Info.plist").open("rb") as f:
            info = plistlib.load(f)
        self.assertEqual("puritywallet", info["CFBundleExecutable"])
        self.assertEqual("PurityWallet", info["CFBundleName"])
        self.assertEqual("org.bitcoinpurity.puritywallet", info["CFBundleIdentifier"])

    def test_bundled_runtime_libraries_carry_upstream_batch_1(self):
        """REQ-018 batch 1: Tor 0.4.9.5 from the kmp-tor project, JavaFX 27.0.1 and Jackson 2.21.8."""
        build = (ROOT / "build.gradle").read_text()
        self.assertIn("id 'io.matthewnelson.kmp.tor.resource-filterjar' version '409.5.0'", build)
        self.assertIn('implementation("io.matthewnelson.kmp-tor:resource-exec-tor-gpl:409.5.0")', build)
        self.assertNotIn("com.sparrowwallet:resource-exec-tor", build)
        self.assertRegex(build, r'(?m)^javafx \{\n    version = "27\.0\.1"$')
        self.assertIn("implementation('com.fasterxml.jackson.core:jackson-databind:2.21.8')", build)
        # With JavaFX 27 the macOS Metal pipeline leaves windows wider than 4096 pixels blank at the default texture limit
        self.assertEqual(2, build.count('"-Dprism.maxTextureSize=8192"'))
        self.assertIn('["-Dprism.lcdtext=false", "-Dprism.maxTextureSize=8192", "-Xdock:name=PurityWallet"]', build)

    def test_log_is_capped_and_keeps_the_puritywallet_name(self):
        """REQ-018 batch 5: the log rolls at 10 MB to one backup, under PurityWallet's own name."""
        import xml.etree.ElementTree as ET
        config = ET.parse(ROOT / "src/main/resources/logback.xml").getroot()
        appender = next(a for a in config.iter("appender") if a.get("name") == "FILE")
        self.assertEqual("ch.qos.logback.core.rolling.RollingFileAppender", appender.get("class"))
        self.assertEqual("${appDir}/puritywallet.log", appender.findtext("file"))
        self.assertEqual("${appDir}/puritywallet.%i.log", appender.findtext("rollingPolicy/fileNamePattern"))
        self.assertEqual(("1", "1"), (appender.findtext("rollingPolicy/minIndex"), appender.findtext("rollingPolicy/maxIndex")))
        self.assertEqual("10MB", appender.findtext("triggeringPolicy/maxFileSize"))

    def test_show_log_file_opens_the_file_logback_writes(self):
        """REQ-019: Help > Show Log File opens the FILE appender's log in the state directory logback writes to."""
        import xml.etree.ElementTree as ET
        config = ET.parse(ROOT / "src/main/resources/logback.xml").getroot()
        app_dir = next(d for d in config.iter("define") if d.get("name") == "appDir")
        self.assertEqual("com.sparrowwallet.drongo.PropertyDefiner", app_dir.get("class"))
        wallet = (ROOT / "src/main/java/com/sparrowwallet/sparrow/SparrowWallet.java").read_text()
        self.assertIn("STORAGE_NAME = APP_NAME;", wallet)
        app_name = re.search(r'APP_NAME = "([^"]+)";', wallet).group(1)
        # ApplicationDir lowercases the name for every state directory, so both resolve to the same folder
        self.assertEqual(app_name.lower(), app_dir.findtext("application").lower())
        appender = next(a for a in config.iter("appender") if a.get("name") == "FILE")
        log_name = appender.findtext("file").removeprefix("${appDir}/")
        controller = (ROOT / "src/main/java/com/sparrowwallet/sparrow/AppController.java").read_text()
        expected = f'new File(Storage.getStateHome(), "{log_name}")'
        self.assertTrue(expected in controller, "AppController.showLogFile must use " + expected)
        self.assertFalse("sparrow.log" in controller, "AppController must not name sparrow.log")

    def test_license_and_release_notices(self):
        self.assertIn("Apache License", (ROOT / "LICENSE").read_text())
        self.assertIn("Sparrow", (ROOT / "NOTICE").read_text())
        self.assertIn("copyDistributionNotices", (ROOT / "build.gradle").read_text())

class BrandingTest(unittest.TestCase):
    def test_canonical_mobile_logo_is_preserved(self):
        logo = ROOT / "src/main/resources/image/puritywallet-logo.png"
        self.assertEqual("4c77b0cf5d54172a5194ba6f97c616f6848e0f52e3ac3e916630c24a906f0111", hashlib.sha256(logo.read_bytes()).hexdigest())

    def test_no_sparrow_artwork_or_ui_references_remain(self):
        image_root = ROOT / "src/main/resources/image"
        self.assertEqual([], list(image_root.rglob("sparrow*")))
        for base in ["src/main/java", "src/main/resources"]:
            for path in (ROOT / base).rglob("*"):
                if path.suffix not in {".java", ".fxml", ".css"}:
                    continue
                content = path.read_text()
                self.assertNotIn("DialogImage.Type.SPARROW", content, str(path))
                self.assertNotIn('type="SPARROW"', content, str(path))
                self.assertNotRegex(content, r'/image/[^"\s]*sparrow', str(path))

    def test_desktop_icons_preserve_the_transparent_background(self):
        paths = list((ROOT / "src/main/resources/image").glob("puritywallet*.png"))
        paths.append(ROOT / "src/main/deploy/package/linux/puritywallet.png")
        for path in paths:
            self.assertEqual(6, path.read_bytes()[25], str(path))

    def test_windows_icon_contains_multiple_png_sizes(self):
        icon = (ROOT / "src/main/deploy/package/windows/puritywallet.ico").read_bytes()
        reserved, kind, count = struct.unpack_from("<HHH", icon)
        self.assertEqual((0, 1, 5), (reserved, kind, count))
        sizes = []
        for i in range(count):
            width, height, colors, reserved, planes, depth, length, offset = struct.unpack_from("<BBBBHHII", icon, 6 + i * 16)
            data = icon[offset:offset + length]
            self.assertTrue(data.startswith(b"\x89PNG\r\n\x1a\n"))
            png_size = struct.unpack_from(">II", data, 16)
            size = width or 256
            self.assertEqual((size, size), png_size)
            sizes.append(size)
        self.assertEqual([16, 32, 64, 128, 256], sizes)

    def test_macos_icon_contains_full_resolution_artwork(self):
        icon = (ROOT / "src/main/deploy/package/macos/puritywallet.icns").read_bytes()
        self.assertEqual(b"icns", icon[:4])
        self.assertEqual(len(icon), struct.unpack_from(">I", icon, 4)[0])
        offset = 8
        sizes = set()
        while offset < len(icon):
            length = struct.unpack_from(">I", icon, offset + 4)[0]
            data = icon[offset + 8:offset + length]
            if data.startswith(b"\x89PNG\r\n\x1a\n"):
                sizes.add(struct.unpack_from(">II", data, 16))
            offset += length
        self.assertTrue({(16, 16), (32, 32), (128, 128), (256, 256), (512, 512), (1024, 1024)} <= sizes)

class DocumentationTest(unittest.TestCase):
    def test_pwc_remote_test_page(self):
        """REQ-023: a page that pairs with the wallet over REMOTE directly, through a relay that accepts web pages."""
        tool = ROOT / "tools/pwc-remote-test-page"
        for name in ["index.html", "app.js", "pwc-client.js", "relay.mjs", "package.json", "package-lock.json", "README.md", "LICENSE-THIRD-PARTY.txt"]:
            self.assertTrue((tool / name).is_file(), name)
        self.assertIn('value="wss://relay.bitcoinpurity.org"', (tool / "index.html").read_text())
        self.assertNotIn("27180", (tool / "app.js").read_text())
        relay = (tool / "relay.mjs").read_text()
        self.assertIn('host: "127.0.0.1"', relay)
        self.assertIn('"ws": "8.18.3"', (tool / "package.json").read_text())
        readme = (tool / "README.md").read_text()
        self.assertIn("pwc-spec", readme)
        self.assertIn("015a81e", readme)
        self.assertNotRegex(readme, r"[\u3400-\u9fff]")
        for name in ["index.html", "app.js", "relay.mjs"]:
            self.assertNotRegex((tool / name).read_text(), r"[\u3400-\u9fff]", name)
        notices = (tool / "LICENSE-THIRD-PARTY.txt").read_text()
        self.assertIn("Bitcoin Purity contributors", notices)
        self.assertIn("Paul Miller", notices)
        ignored = (ROOT / ".gitignore").read_text().splitlines()
        self.assertIn("node_modules/", ignored)
        self.assertIn(".DS_Store", ignored)

    def test_project_documentation_is_english(self):
        paths = list((ROOT / "docs").rglob("*.md")) + list((ROOT / "input").rglob("*.md"))
        paths += list(ROOT.glob("*.md"))
        for path in paths:
            self.assertNotRegex(path.read_text(), r"[\u3400-\u9fff]", str(path))

if __name__ == "__main__":
    unittest.main()
