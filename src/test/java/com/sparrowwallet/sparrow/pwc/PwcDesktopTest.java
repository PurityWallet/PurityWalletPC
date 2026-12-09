package com.sparrowwallet.sparrow.pwc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrowwallet.sparrow.event.WalletHistoryFailedEvent;
import com.sparrowwallet.sparrow.event.WalletHistoryFinishedEvent;
import com.sparrowwallet.sparrow.event.WalletHistoryStartedEvent;
import com.sparrowwallet.drongo.KeyPurpose;
import com.sparrowwallet.drongo.Network;
import com.sparrowwallet.drongo.address.Address;
import com.sparrowwallet.drongo.crypto.Bip322;
import com.sparrowwallet.drongo.Utils;
import com.sparrowwallet.drongo.protocol.ScriptType;
import com.sparrowwallet.drongo.protocol.Sha256Hash;
import com.sparrowwallet.drongo.protocol.Transaction;
import com.sparrowwallet.drongo.psbt.PSBT;
import com.sparrowwallet.drongo.wallet.Keystore;
import com.sparrowwallet.drongo.wallet.StandardAccount;
import com.sparrowwallet.drongo.wallet.Wallet;
import com.sparrowwallet.sparrow.AppServices;
import com.sparrowwallet.sparrow.InteractionServices;
import com.sparrowwallet.sparrow.io.Config;
import com.sparrowwallet.sparrow.io.Storage;
import com.sparrowwallet.sparrow.settings.PwcSettingsController;
import com.sparrowwallet.sparrow.wallet.WalletForm;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.bitcoinpurity.pwc.provider.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import com.sparrowwallet.sparrow.control.UnlabeledToggleSwitch;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/** The PWC prompts and settings page in a real JavaFX toolkit (run by {@code desktopTest}, under Xvfb in CI). */
@EnabledIfSystemProperty(named = "purity.ui.tests", matches = "true")
class PwcDesktopTest {
    private static final PeerInfo PEER = new PeerInfo(42, Path.of("/usr/bin/trader"));
    private static final Requester REQUESTER = new Requester("cl-1", "Trader", PEER, null, null);
    private static final List<String> alerts = new CopyOnWriteArrayList<>();
    private static volatile ButtonType alertAnswer = ButtonType.OK;
    private static Stage owner;

    @TempDir
    File dir;

    @BeforeAll
    static void startDesktop() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            started.countDown();
        });
        assertTrue(started.await(10, TimeUnit.SECONDS));
        onFx(() -> {
            AppServices.initialize(new Application() {
                public void start(Stage stage) {}
            }, new InteractionServices() {
                public Optional<ButtonType> showAlert(String title, String content, Alert.AlertType type, Node graphic, ButtonType... buttons) {
                    alerts.add(title + ": " + content);
                    return Optional.of(alertAnswer);
                }

                public Optional<String> requestPassphrase(String name, Keystore keystore) {
                    return Optional.empty();
                }
            });
            owner = new Stage();
            owner.setScene(new Scene(new StackPane(), 600, 460));
            owner.show();
            return null;
        });
    }

    @BeforeEach
    void regtest() {
        Network.set(Network.REGTEST);
        alerts.clear();
        alertAnswer = ButtonType.OK;
    }

    @AfterAll
    static void closeDesktop() throws Exception {
        onFx(() -> {
            owner.close();
            return null;
        });
        Platform.exit();
    }

    private static <T> T onFx(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get(30, TimeUnit.SECONDS);
    }

    /** Shows the dialog, runs {@code whileShown} once it is on screen, and returns its result. A failed check closes the dialog and is rethrown. */
    private static Boolean show(Callable<PwcPromptDialog> create, Consumer<PwcPromptDialog> whileShown) throws Exception {
        Throwable[] failure = new Throwable[1];
        Boolean result = onFx(() -> {
            PwcPromptDialog dialog = create.call();
            dialog.initOwner(owner);
            dialog.addEventHandler(DialogEvent.DIALOG_SHOWN, event -> Platform.runLater(() -> {
                try {
                    whileShown.accept(dialog);
                } catch(Throwable e) {
                    failure[0] = e;
                    dialog.close();
                }
            }));
            return dialog.showAndWait().orElse(null);
        });
        if(failure[0] instanceof Error error) {
            throw error;
        }
        if(failure[0] != null) {
            throw new IllegalStateException(failure[0]);
        }
        return result;
    }

    private static List<Node> nodes(Node root) {
        Set<Node> found = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Node> pending = new ArrayDeque<>(List.of(root));
        while(!pending.isEmpty()) {
            Node node = pending.pop();
            if(found.add(node)) {
                if(node instanceof Parent parent) {
                    pending.addAll(parent.getChildrenUnmodifiable());
                }
                if(node instanceof ScrollPane scroll && scroll.getContent() != null) {
                    pending.add(scroll.getContent());
                }
                if(node instanceof TitledPane titled && titled.getContent() != null) {
                    pending.add(titled.getContent());
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static String allText(Node root) {
        StringBuilder text = new StringBuilder();
        for(Node node : nodes(root)) {
            if(node instanceof Labeled labeled && labeled.getText() != null) {
                text.append(labeled.getText()).append('\n');
            }
            if(node instanceof TextInputControl input) {
                text.append(input.getText()).append('\n');
            }
        }
        return text.toString();
    }

    private static List<CheckBox> checkBoxes(Node root) {
        return nodes(root).stream().filter(CheckBox.class::isInstance).map(CheckBox.class::cast).toList();
    }

    private static void snapshot(PwcPromptDialog dialog, String name) {
        try {
            Path qa = Path.of("build/qa");
            Files.createDirectories(qa);
            ImageIO.write(SwingFXUtils.fromFXImage(dialog.getDialogPane().snapshot(null, null), null), "png", qa.resolve(name).toFile());
        } catch(Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void pairingShowsTheCodeAndTheReportedApplicationAndNeverApprovesByDefault() throws Exception {
        Boolean result = show(() -> new PwcPairingDialog(new PairingRequest("Trader", "Claims to trade", "123456", PEER), () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertTrue(text.contains("123 456"), text);
            assertTrue(text.contains("/usr/bin/trader (process 42)"), text);
            assertTrue(text.contains("\"Trader\" (not verified)"), text);
            assertFalse(dialog.approveButton().isDefaultButton());
            assertFalse(((Button)dialog.getDialogPane().lookupButton(PwcPromptDialog.REJECT)).isDefaultButton());
            snapshot(dialog, "pwc-pairing.png");
            dialog.approveButton().fire();
        });
        assertEquals(Boolean.TRUE, result);
    }

    @Test
    void closingThePromptRejectsIt() throws Exception {
        AtomicBoolean withdrawn = new AtomicBoolean();
        PwcPromptDialog[] shown = new PwcPromptDialog[1];
        Boolean result = show(() -> new PwcPairingDialog(new PairingRequest("Trader", null, "123456", PEER), withdrawn::get), dialog -> {
            shown[0] = dialog;
            dialog.close();
        });
        assertEquals(Boolean.FALSE, result);
        assertFalse(shown[0].isWithdrawn());
    }

    @Test
    void aWithdrawnPromptClosesByItself() throws Exception {
        AtomicBoolean withdrawn = new AtomicBoolean();
        PwcPromptDialog[] shown = new PwcPromptDialog[1];
        Boolean result = show(() -> new PwcPairingDialog(new PairingRequest("Trader", null, "123456", PEER), withdrawn::get), dialog -> {
            shown[0] = dialog;
            withdrawn.set(true);
        });
        assertEquals(Boolean.FALSE, result);
        assertTrue(shown[0].isWithdrawn());
    }

    @Test
    void psbtPromptShowsComputedAmountsAndNeedsTheTestNetworkAcknowledged() throws Exception {
        PsbtSignRequest request = new PsbtSignRequest(REQUESTER, "acc", "regtest", List.of(1), 2,
                List.of(new OutputSummary("bcrt1qpaymentaddressxx", "0014", 250_000, false), new OutputSummary("bcrt1qchangeaddress", "0014", 99_000, true)),
                1_000, 1_250, new byte[0]);
        Boolean result = show(() -> new PwcPsbtDialog(request, "Main — Deposit", 500_000, () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertTrue(text.contains("bcrt 1qpa ymen tadd ress xx"), text);
            assertTrue(text.contains("0.00250000 BTC (250,000 sat)"), text);
            assertTrue(text.contains("0.00001000 BTC (1,000 sat) at 1.25 sat/vB"), text);
            assertTrue(text.contains("0.00251000 BTC (251,000 sat)"), "total leaving the account");
            assertTrue(text.contains("Change returning to this account (1)"), text);
            assertTrue(text.contains("inputs #2 of 2"), text);
            assertTrue(text.contains("does not send"), text);
            assertTrue(dialog.approveButton().isDisabled(), "the test network warning must be acknowledged first");
            snapshot(dialog, "pwc-psbt.png");
            checkBoxes(dialog.getDialogPane()).forEach(box -> box.setSelected(true));
            assertFalse(dialog.approveButton().isDisabled());
            dialog.approveButton().fire();
        });
        assertEquals(Boolean.TRUE, result);
    }

    @Test
    void messagePromptMarksInvisibleCharacters() throws Exception {
        MessageSignRequest request = new MessageSignRequest(REQUESTER, "acc", "regtest", "bcrt1qaddress", "Pay​me ", MessageFormat.BIP322_SIMPLE);
        Boolean result = show(() -> new PwcMessageDialog(request, "Main — Deposit", () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertTrue(text.contains("Pay​me "), "the exact message is shown");
            assertTrue(text.contains("U+200B"), text);
            assertEquals(2, checkBoxes(dialog.getDialogPane()).size(), "invisible characters and the test network each need an acknowledgement");
            dialog.close();
        });
        assertEquals(Boolean.FALSE, result);
    }

    @Test
    void permissionPromptNarrowsTheGrant() throws Exception {
        Instant requestedExpiry = Instant.now().plusSeconds(90 * 24 * 3600);
        PermissionRequest request = new PermissionRequest(REQUESTER, List.of("wallets:read", "balances:read", "psbt:sign"), null, List.of(), List.of(),
                requestedExpiry, new GrantConstraints(100_000L, null));
        List<PwcPermissionDialog.Account> accounts = List.of(new PwcPermissionDialog.Account("a1", "Main — Deposit"), new PwcPermissionDialog.Account("a2", "Main — Account #1"));
        PwcPermissionDialog[] shown = new PwcPermissionDialog[1];
        Boolean result = show(() -> new PwcPermissionDialog(request, "regtest", accounts, false, () -> false), dialog -> {
            shown[0] = (PwcPermissionDialog)dialog;
            List<CheckBox> boxes = checkBoxes(dialog.getDialogPane());
            boxes.stream().filter(box -> box.getText().startsWith("See balances")).findFirst().orElseThrow().setSelected(false);
            boxes.stream().filter(box -> box.getText().equals("Main — Account #1")).findFirst().orElseThrow().setSelected(false);
            TextField limit = (TextField)dialog.getDialogPane().lookupAll(".text-field").iterator().next();
            limit.setText("200000");
            assertTrue(dialog.approveButton().isDisabled(), "the limit cannot be raised above the request");
            limit.setText("50000");
            assertFalse(dialog.approveButton().isDisabled());
            snapshot(dialog, "pwc-permission.png");
            dialog.approveButton().fire();
        });
        assertEquals(Boolean.TRUE, result);
        GrantChoice choice = onFx(() -> shown[0].choice());
        assertEquals("regtest", choice.network());
        assertEquals(List.of("wallets:read", "psbt:sign"), choice.scopes());
        assertEquals(List.of("a1"), choice.accountIds());
        assertEquals(requestedExpiry, choice.expiresAt());
        assertEquals(50_000L, choice.constraints().maxAmountSatsPerRequest());
    }

    @Test
    void permissionForAnotherNetworkCanOnlyBeRejected() throws Exception {
        PermissionRequest request = new PermissionRequest(REQUESTER, List.of("wallets:read"), "mainnet", List.of(), List.of(), null, null);
        Boolean result = show(() -> new PwcPermissionDialog(request, "regtest", List.of(), false, () -> false), dialog -> {
            assertTrue(dialog.approveButton().isDisabled());
            assertTrue(allText(dialog.getDialogPane()).contains("You can only reject"));
            dialog.close();
        });
        assertEquals(Boolean.FALSE, result);
    }

    /** Polls for a shown PWC dialog and fires one of its buttons. */
    private static void answerWhenShown(ButtonType button, Consumer<DialogPane> check) throws Exception {
        for(int i = 0; i < 200; i++) {
            boolean answered = onFx(() -> {
                for(Window window : List.copyOf(Window.getWindows())) {
                    if(window.isShowing() && window.getScene() != null && window.getScene().getRoot() instanceof DialogPane pane
                            && pane.lookupButton(button) instanceof Button selected) {
                        check.accept(pane);
                        checkBoxes(pane).stream().filter(box -> box.getStyle().contains("-fx-accent")).forEach(box -> box.setSelected(true));
                        selected.fire();
                        return true;
                    }
                }
                return false;
            });
            if(answered) {
                return;
            }
            Thread.sleep(100);
        }
        fail("No PWC dialog was shown for " + button.getText());
    }

    private static int freePort() throws Exception {
        try(java.net.ServerSocket socket = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    private static final String KEPT = "This access is kept when PurityWallet restarts";

    private static final String[] DELEGATOR_STATEMENTS = {"This application will act for websites.",
            "The wallet will trust the website addresses it reports.", "Each website will still ask for its own permission."};

    @Test
    void delegatorPairingStatesWhatItMeansAndShowsTheCode() throws Exception {
        RemotePairingRequest request = new RemotePairingRequest("Shop Helper", List.of("ws://127.0.0.1:27180"), "084418", "ab".repeat(32));
        Boolean result = show(() -> new PwcPairingDialog(request, true, () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            for(String statement : DELEGATOR_STATEMENTS) {
                assertTrue(text.contains(statement), text);
            }
            assertTrue(text.contains("084 418"), text);
            assertTrue(text.contains("\"Shop Helper\" (not verified)"), text);
            assertTrue(text.contains("ws://127.0.0.1:27180"), text);
            assertEquals("Pair Browser Extension", dialog.getTitle());
            assertNotNull(dialog.getDialogPane().lookupButton(PwcPromptDialog.REJECT));
            assertFalse(dialog.approveButton().isDefaultButton());
            snapshot(dialog, "pwc-delegator-pairing.png");
            dialog.close();
        });
        assertEquals(Boolean.FALSE, result);

        show(() -> new PwcPairingDialog(request, false, () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertFalse(text.contains(DELEGATOR_STATEMENTS[0]), text);
            assertTrue(text.contains("084 418"), text);
            dialog.close();
        });
    }

    @Test
    void delegatedRequestsShowTheWebsiteAndTheExtensionItCameThrough() throws Exception {
        Requester website = new Requester("cl-site", "Shop Helper", new PeerInfo(null, null), new RemotePeer("ab".repeat(32), List.of("ws://127.0.0.1:27180")),
                new Delegation("https://shop.example", true, "cl-ext", "Shop Helper"));
        List<Callable<PwcPromptDialog>> dialogs = List.of(
                () -> new PwcPermissionDialog(new PermissionRequest(website, List.of("wallets:read"), null, List.of(), List.of(), null, null), "regtest", List.of(), false, () -> false),
                () -> new PwcPsbtDialog(new PsbtSignRequest(website, "acc", "regtest", List.of(0), 1,
                        List.of(new OutputSummary("bcrt1qpaymentaddressxx", "0014", 250_000, false)), 1_000, 1_250, new byte[0]), "Main — Deposit", 500_000, () -> false),
                () -> new PwcMessageDialog(new MessageSignRequest(website, "acc", "regtest", "bcrt1qaddress", "Hello", MessageFormat.BIP322_SIMPLE), "Main — Deposit", () -> false));
        for(Callable<PwcPromptDialog> create : dialogs) {
            show(create, dialog -> {
                String text = allText(dialog.getDialogPane());
                assertTrue(text.contains("https://shop.example"), text);
                assertTrue(text.contains("\"Shop Helper\" (browser extension, name not verified)"), text);
                assertTrue(text.contains("Private browsing window"), text);
                assertTrue(dialog.getDialogPane().getHeaderText().startsWith("A website asks"), dialog.getDialogPane().getHeaderText());
                assertFalse(text.contains("Remote application"), text);
                if(dialog instanceof PwcPermissionDialog) {
                    assertTrue(text.contains("Until PWC stops") && !text.contains(KEPT), "the SDK saves no website in a private window: " + text);
                    snapshot(dialog, "pwc-delegated-permission.png");
                }
                dialog.close();
            });
        }
        PermissionRequest normal = new PermissionRequest(new Requester("cl-site", "Shop", new PeerInfo(null, null), null,
                new Delegation("https://shop.example", false, "cl-ext", "Shop Helper")), List.of("wallets:read"), null, List.of(), List.of(), null, null);
        show(() -> new PwcPermissionDialog(normal, "regtest", List.of(), true, () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertFalse(text.contains("Private browsing window"), text);
            assertTrue(text.contains("Until revoked") && text.contains(KEPT) && !text.contains("Until PWC stops"), text);
            dialog.close();
        });
        show(() -> new PwcPermissionDialog(new PermissionRequest(REQUESTER, List.of("wallets:read"), null, List.of(), List.of(), null, null), "regtest", List.of(), false, () -> false), dialog -> {
            String text = allText(dialog.getDialogPane());
            assertTrue(text.contains("/usr/bin/trader (process 42)") && !text.contains("Website"), text);
            assertTrue(text.contains("Until PWC stops") && !text.contains(KEPT), text);
            assertTrue(dialog.getDialogPane().getHeaderText().startsWith("An application asks"));
            dialog.close();
        });
    }

    private static Parent showSettings() throws Exception {
        return onFx(() -> {
            FXMLLoader loader = new FXMLLoader(AppServices.class.getResource("settings/pwc.fxml"));
            Parent root = loader.load();
            ((PwcSettingsController)loader.getController()).initializeView(Config.get());
            owner.setScene(new Scene(root, 820, 900));
            root.applyCss();
            root.layout();
            return root;
        });
    }

    /**
     * Pairs {@code remote_peer --delegator} through the settings page, checks the prompt's statements and code against
     * the code the extension computes, and grants the website it acts for. Returns the extension's client id.
     */
    private static String pairExtensionAndGrantAWebsite(PwcService service, String relay) throws Exception {
        Process peer = new ProcessBuilder(System.getProperty("pwc.remotePeer"), "--delegator", "--relay", relay)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        ObjectMapper json = new ObjectMapper();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try(var output = peer.inputReader()) {
            Callable<JsonNode> next = () -> reader.submit(() -> json.readTree(output.readLine())).get(60, TimeUnit.SECONDS);
            String link = next.call().get("uri").asText();
            assertTrue(link.contains("delegator=1"), link);
            Parent root = showSettings();
            onFx(() -> {
                Button pair = (Button)root.lookup("#pairRemote");
                assertFalse(pair.isDisabled());
                Platform.runLater(pair::fire);
                return null;
            });
            answerWhenShown(ButtonType.NEXT, pane -> {
                assertEquals(relay, ((TextArea)pane.lookup(".text-area")).getText(), "the loopback relay is offered");
                ((TextField)pane.lookup(".text-field")).setText(link);
            });
            String[] prompt = new String[1];
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> prompt[0] = allText(pane));
            String sas = next.call().get("sas").asText();
            for(String statement : DELEGATOR_STATEMENTS) {
                assertTrue(prompt[0].contains(statement), prompt[0]);
            }
            assertTrue(prompt[0].contains("\"Remote test client\" (not verified)"), prompt[0]);
            assertTrue(prompt[0].contains(PwcPairingDialog.formatCode(sas)), "the wallet shows the code the extension shows: " + prompt[0]);
            assertEquals(PwcPairingDialog.formatCode(sas), onFx(() -> ((Label)root.lookup("#remoteCode")).getText()));

            String website = next.call().get("delegate").get("client_id").asText();
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> {
                String text = allText(pane);
                assertTrue(text.contains("https://shop.example"), text);
                assertTrue(text.contains("\"Remote test client\" (browser extension, name not verified)"), text);
                assertTrue(pane.getHeaderText().startsWith("A website asks"), pane.getHeaderText());
                assertTrue(text.contains("Until revoked") && text.contains(KEPT), "a website keeps its access across restarts: " + text);
            });
            assertEquals("completed", next.call().get("operation").get("state").asText());
            assertTrue(next.call().get("done").asBoolean());
            assertTrue(peer.waitFor(20, TimeUnit.SECONDS));
            assertEquals(0, peer.exitValue());
            String extension = service.pairedClients().stream().filter(client -> service.delegatedPrincipals(client.clientId()).stream()
                    .anyMatch(principal -> principal.clientId().equals(website))).findFirst().orElseThrow().clientId();
            assertTrue(service.grants().stream().anyMatch(grant -> grant.clientId().equals(website) && grant.scopes().equals(List.of("wallets:read"))));
            return extension;
        } finally {
            peer.destroyForcibly();
            reader.shutdownNow();
        }
    }

    private static PwcService browserService(PwcHost host, File dir, String providerId, int port) throws Exception {
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(host, new File(dir, "pwc"), endpoints, providerId, PwcPromptHandler::new);
        service.setBrowserExtensions(true, port);
        var field = AppServices.class.getDeclaredField("pwcService");
        field.setAccessible(true);
        field.set(AppServices.get(), service);
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertEquals("ws://127.0.0.1:" + port, service.getRelayUrl());
        return service;
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void aBrowserExtensionPairsThroughTheLoopbackRelayAndTheWalletManagesItsWebsites() throws Exception {
        FakeHost host = new FakeHost();
        host.forms.add(new WalletForm(new Storage(new File(dir, "shop")), PwcTestWallets.software("Shop", ScriptType.P2WPKH)));
        int port = freePort();
        String relay = "ws://127.0.0.1:" + port;
        String providerId = "pwc-ext-" + UUID.randomUUID().toString().substring(0, 8);
        Config config = Config.get();
        boolean browser = config.isPwcBrowserEnabled();
        config.setPwcBrowserEnabled(true);
        PwcService[] service = {browserService(host, dir, providerId, port)};
        try {
            // The wallet lists the extension and its website, and revokes the website alone.
            String first = pairExtensionAndGrantAWebsite(service[0], relay);
            Parent root = showSettings();
            onFx(() -> {
                assertEquals("Listening at " + relay, ((Label)root.lookup("#browserStatus")).getText());
                @SuppressWarnings("unchecked")
                TableView<PairedClient> clients = (TableView<PairedClient>)root.lookup("#clients");
                assertEquals(1, clients.getItems().size());
                assertTrue(clients.getItems().getFirst().isDelegator());
                assertEquals("Browser extension, acts for websites", clients.getColumns().get(1).getCellData(0));
                clients.getSelectionModel().selectFirst();
                @SuppressWarnings("unchecked")
                TableView<DelegatedPrincipal> websites = (TableView<DelegatedPrincipal>)root.lookup("#websites");
                assertEquals(List.of("https://shop.example"), websites.getItems().stream().map(DelegatedPrincipal::origin).toList());
                @SuppressWarnings("unchecked")
                TableView<Grant> grants = (TableView<Grant>)root.lookup("#grants");
                assertTrue(grants.getItems().isEmpty(), "the extension itself holds no grant");
                websites.getSelectionModel().selectFirst();
                assertEquals(1, grants.getItems().size());
                assertEquals(List.of("wallets:read"), grants.getItems().getFirst().scopes());
                assertEquals("No expiry", grants.getColumns().get(2).getCellData(0));
                Files.createDirectories(Path.of("build/qa"));
                ImageIO.write(SwingFXUtils.fromFXImage(root.snapshot(null, null), null), "png", Path.of("build/qa/pwc-settings-extension.png").toFile());

                String website = websites.getItems().getFirst().clientId();
                ((Button)root.lookup("#revokeWebsite")).fire();
                assertTrue(websites.getItems().isEmpty());
                assertTrue(grants.getItems().isEmpty());
                assertTrue(service[0].grants().stream().noneMatch(grant -> grant.clientId().equals(website)));
                assertEquals(List.of(first), service[0].pairedClients().stream().map(PairedClient::clientId).toList(), "the extension stays paired");
                return null;
            });

            // A second extension and its website outlast a restart, without pairing again.
            String second = pairExtensionAndGrantAWebsite(service[0], relay);
            service[0].stop();
            service[0] = browserService(host, dir, providerId, port);
            assertEquals(Set.of(first, second), service[0].pairedClients().stream().map(PairedClient::clientId).collect(java.util.stream.Collectors.toSet()));
            assertTrue(service[0].pairedClients().stream().allMatch(PairedClient::isDelegator));
            List<DelegatedPrincipal> restored = service[0].delegatedPrincipals(second);
            assertEquals(List.of("https://shop.example"), restored.stream().map(DelegatedPrincipal::origin).toList());
            assertTrue(service[0].grants().stream().anyMatch(grant -> grant.clientId().equals(restored.getFirst().clientId())));
            assertEquals(List.of(relay), service[0].getRemoteRelays());

            // Unpairing the extension removes its websites, and the confirmation says so.
            Parent restarted = showSettings();
            onFx(() -> {
                @SuppressWarnings("unchecked")
                TableView<PairedClient> clients = (TableView<PairedClient>)restarted.lookup("#clients");
                clients.getItems().stream().filter(client -> client.clientId().equals(second)).findFirst().ifPresent(clients.getSelectionModel()::select);
                ((Button)restarted.lookup("#unpair")).fire();
                return null;
            });
            assertTrue(alerts.getLast().contains("Every website it acts for (1) is removed too"), alerts.getLast());
            assertTrue(service[0].delegatedPrincipals(second).isEmpty());
            assertTrue(service[0].grants().stream().noneMatch(grant -> grant.clientId().equals(restored.getFirst().clientId())));
            assertEquals(List.of(first), service[0].pairedClients().stream().map(PairedClient::clientId).toList());
        } finally {
            service[0].stop();
            config.setPwcBrowserEnabled(browser);
            var field = AppServices.class.getDeclaredField("pwcService");
            field.setAccessible(true);
            field.set(AppServices.get(), null);
        }
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void allowingBrowserExtensionsAsksOnceRestartsPwcAndFollowsThePort() throws Exception {
        Config config = Config.get();
        boolean pwc = config.isPwcEnabled(), browser = config.isPwcBrowserEnabled(), confirmed = config.isPwcBrowserConfirmed();
        int previousPort = config.getPwcBrowserPort();
        int port = freePort();
        config.setPwcEnabled(true);
        config.setPwcBrowserEnabled(false);
        config.setPwcBrowserConfirmed(false);
        config.setPwcBrowserPort(port);
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(new FakeHost(), new File(dir, "pwc"), endpoints, "pwc-switch-" + UUID.randomUUID().toString().substring(0, 8), PwcPromptHandler::new);
        var serviceField = AppServices.class.getDeclaredField("pwcService");
        serviceField.setAccessible(true);
        serviceField.set(AppServices.get(), service);
        var hostField = AppServices.class.getDeclaredField("pwcHost");
        hostField.setAccessible(true);
        hostField.set(AppServices.get(), new AppPwcHost());
        try {
            AppServices.get().setPwcEnabled(true);
            assertNull(service.getRelayUrl());
            Parent root = showSettings();
            UnlabeledToggleSwitch extensions = (UnlabeledToggleSwitch)root.lookup("#browserEnabled");
            Label status = (Label)root.lookup("#browserStatus");
            onFx(() -> {
                Label label = root.lookupAll(".label").stream().filter(node -> node instanceof Label l && "Allow browser extensions:".equals(l.getText()))
                        .map(Label.class::cast).findFirst().orElseThrow();
                assertTrue(label.getWidth() >= label.prefWidth(-1), "the switch's label is not cut off");
                assertEquals("Off (port " + port + ")", status.getText());
                alertAnswer = ButtonType.CANCEL;
                extensions.setSelected(true);
                assertFalse(extensions.isSelected(), "cancelling the confirmation leaves the switch off");
                assertFalse(config.isPwcBrowserEnabled());
                assertNull(service.getRelayUrl());

                alertAnswer = ButtonType.OK;
                extensions.setSelected(true);
                assertTrue(alerts.getLast().contains("127.0.0.1 port " + port), alerts.getLast());
                assertTrue(config.isPwcBrowserEnabled() && config.isPwcBrowserConfirmed());
                assertEquals("ws://127.0.0.1:" + port, service.getRelayUrl());
                assertEquals("Listening at ws://127.0.0.1:" + port, status.getText());

                extensions.setSelected(false);
                assertNull(service.getRelayUrl());
                extensions.setSelected(true);
                assertEquals(2, alerts.size(), "the confirmation is asked once");
                assertEquals("ws://127.0.0.1:" + port, service.getRelayUrl());
                return null;
            });

            int newPort = freePort();
            onFx(() -> {
                Platform.runLater(((Button)root.lookup("#changePort"))::fire);
                return null;
            });
            answerWhenShown(ButtonType.OK, pane -> {
                TextField editor = (TextField)pane.lookup(".text-field");
                editor.setText("80");
                assertTrue(pane.lookupButton(ButtonType.OK).isDisabled(), "ports below 1024 are refused");
                editor.setText(String.valueOf(newPort));
            });
            // The FX thread finishes the Change Port action after the dialog closes.
            assertEquals(newPort, onFx(config::getPwcBrowserPort));
            assertEquals("ws://127.0.0.1:" + newPort, service.getRelayUrl());
            assertEquals("Listening at ws://127.0.0.1:" + newPort, onFx(status::getText));
        } finally {
            service.stop();
            config.setPwcEnabled(pwc);
            config.setPwcBrowserEnabled(browser);
            config.setPwcBrowserConfirmed(confirmed);
            config.setPwcBrowserPort(previousPort);
            serviceField.set(AppServices.get(), null);
            hostField.set(AppServices.get(), null);
        }
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void settingsPairsARemoteApplicationThroughALoopbackRelay() throws Exception {
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(new FakeHost(), new File(dir, "pwc"), endpoints,
                "pwc-remote-" + UUID.randomUUID().toString().substring(0, 8), PwcPromptHandler::new);
        var field = AppServices.class.getDeclaredField("pwcService");
        field.setAccessible(true);
        field.set(AppServices.get(), service);
        Process peer = null;
        ExecutorService reader = Executors.newSingleThreadExecutor();
        try {
            service.start();
            assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
            peer = new ProcessBuilder(System.getProperty("pwc.remotePeer"))
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start();
            ObjectMapper json = new ObjectMapper();
            try(var output = peer.inputReader()) {
                JsonNode invitation = reader.submit(() -> json.readTree(output.readLine())).get(15, TimeUnit.SECONDS);
                String link = invitation.get("uri").asText();
                String relay = invitation.get("relay").asText();
                Label status = onFx(() -> {
                    FXMLLoader loader = new FXMLLoader(AppServices.class.getResource("settings/pwc.fxml"));
                    Parent root = loader.load();
                    ((PwcSettingsController)loader.getController()).initializeView(Config.get());
                    owner.setScene(new Scene(root, 760, 620));
                    Button pair = (Button)root.lookup("#pairRemote");
                    assertFalse(pair.isDisabled());
                    Platform.runLater(pair::fire);
                    return (Label)root.lookup("#remoteStatus");
                });
                answerWhenShown(ButtonType.NEXT, pane -> {
                    ((TextField)pane.lookup(".text-field")).setText(link);
                    ((TextArea)pane.lookup(".text-area")).setText(relay);
                });
                answerWhenShown(PwcPromptDialog.APPROVE, pane -> {
                    String text = allText(pane);
                    assertTrue(text.contains("Remote test client") && text.contains("not verified"), text);
                    assertTrue(text.contains(relay), text);
                });
                assertTrue(peer.waitFor(20, TimeUnit.SECONDS), "the remote client completed its requests and unpaired");
                assertEquals(0, peer.exitValue());
                String sas = json.readTree(output.readLine()).get("sas").asText();
                assertTrue(json.readTree(output.readLine()).get("session").get("client_id").asText().startsWith("cl-"));
                assertTrue(json.readTree(output.readLine()).get("done").asBoolean());
                assertTrue(onFx(status::getText).contains(PwcPairingDialog.formatCode(sas)));
                assertEquals(List.of(relay), service.getRemoteRelays());
                assertTrue(service.grants().isEmpty());
            }
        } finally {
            if(peer != null) {
                peer.destroyForcibly();
            }
            reader.shutdownNow();
            service.stop();
            field.set(AppServices.get(), null);
        }
        assertTrue(service.getRemoteRelays().isEmpty());
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void promptsAnswerTheProviderAndTheSettingsPageManagesThePairing() throws Exception {
        FakeHost host = new FakeHost();
        Wallet wallet = PwcTestWallets.software("Desktop", ScriptType.P2WPKH);
        PwcTestWallets.fund(wallet, 0, 300_000, 900);
        host.forms.add(new WalletForm(new Storage(new File(dir, "desktop")), wallet));
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(host, new File(dir, "pwc"), endpoints, "pwc-desktop-" + UUID.randomUUID().toString().substring(0, 8), PwcPromptHandler::new);
        var field = AppServices.class.getDeclaredField("pwcService");
        field.setAccessible(true);
        field.set(AppServices.get(), service);
        service.start();
        ExecutorService client = Executors.newSingleThreadExecutor();
        try {
            assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
            String accountId = service.getBackend().getIds().accountId(wallet);
            Address address = wallet.getFreshNode(KeyPurpose.RECEIVE).getAddress();

            Future<JsonNode> session = client.submit(() -> {
                LocalTestClient local = LocalTestClient.connect(service.getEndpoint());
                local.hello();
                local.pair("Desktop Test", "135790");
                JsonNode grant = local.await(local.call("session.requestPermissions", Map.of("scopes", List.of("wallets:read", "messages:sign", "psbt:sign"),
                        "idempotency_key", UUID.randomUUID().toString())));
                assertEquals("completed", grant.get("state").asText(), grant.toString());
                JsonNode signed = local.await(local.call("message.sign", Map.of("account_id", accountId, "address", address.toString(), "message", "Desktop test",
                        "format", "bip322-simple", "idempotency_key", UUID.randomUUID().toString())));
                JsonNode refused = local.await(local.call("message.sign", Map.of("account_id", accountId, "address", address.toString(), "message", "Refuse me",
                        "format", "bip322-simple", "idempotency_key", UUID.randomUUID().toString())));
                local.close();
                return new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().set("signed", signed).deepCopy();
            });
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> assertTrue(allText(pane).contains("135 790"), allText(pane)));
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> assertTrue(allText(pane).contains("Desktop — "), allText(pane)));
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> assertTrue(allText(pane).contains("Desktop test"), allText(pane)));
            answerWhenShown(PwcPromptDialog.REJECT, pane -> assertTrue(allText(pane).contains("Refuse me"), allText(pane)));
            JsonNode signed = session.get(60, TimeUnit.SECONDS).get("signed");
            assertEquals("completed", signed.get("state").asText(), signed.toString());
            String signature = signed.get("result").get("signature").asText();
            assertTrue(Bip322.verifyMessageBip322(ScriptType.P2WPKH, address, "Desktop test", signature));
            assertEquals(1, service.pairedClients().size());

            onFx(() -> {
                FXMLLoader loader = new FXMLLoader(AppServices.class.getResource("settings/pwc.fxml"));
                Parent root = loader.load();
                ((PwcSettingsController)loader.getController()).initializeView(Config.get());
                owner.setScene(new Scene(root, 760, 560));
                root.applyCss();
                root.layout();
                assertTrue(((Label)root.lookup("#status")).getText().startsWith("Listening at"), ((Label)root.lookup("#status")).getText());
                @SuppressWarnings("unchecked")
                TableView<PairedClient> clients = (TableView<PairedClient>)root.lookup("#clients");
                assertEquals(1, clients.getItems().size());
                clients.getSelectionModel().selectFirst();
                @SuppressWarnings("unchecked")
                TableView<Grant> grants = (TableView<Grant>)root.lookup("#grants");
                assertEquals(1, grants.getItems().size());
                assertTrue(grants.getItems().getFirst().accountIds().contains(accountId));
                Path qa = Path.of("build/qa");
                Files.createDirectories(qa);
                ImageIO.write(SwingFXUtils.fromFXImage(root.snapshot(null, null), null), "png", qa.resolve("pwc-settings.png").toFile());

                grants.getSelectionModel().selectFirst();
                ((Button)root.lookup("#revoke")).fire();
                assertEquals(GrantStatus.REVOKED, service.grants().getFirst().status());
                ((Button)root.lookup("#unpair")).fire();
                assertEquals(List.of(), service.pairedClients());
                assertEquals(0, clients.getItems().size());
                return null;
            });
        } finally {
            client.shutdownNow();
            service.stop();
            field.set(AppServices.get(), null);
        }
    }

    /** Pairs an application and grants it the scopes on every account, answering both prompts in the wallet. */
    private static LocalTestClient.Credentials pairAndGrant(PwcService service, ExecutorService client, String name, String code, List<String> scopes) throws Exception {
        Future<LocalTestClient.Credentials> paired = client.submit(() -> {
            try(LocalTestClient local = LocalTestClient.connect(service.getEndpoint())) {
                local.hello();
                LocalTestClient.Credentials credentials = local.pair(name, code);
                JsonNode grant = local.await(local.call("session.requestPermissions", Map.of("scopes", scopes, "network", "regtest",
                        "idempotency_key", UUID.randomUUID().toString())));
                assertEquals("completed", grant.get("state").asText(), grant.toString());
                return credentials;
            }
        });
        answerWhenShown(PwcPromptDialog.APPROVE, pane -> assertTrue(allText(pane).contains(name), allText(pane)));
        answerWhenShown(PwcPromptDialog.APPROVE, pane -> {});
        return paired.get(30, TimeUnit.SECONDS);
    }

    private static LocalTestClient session(PwcService service, LocalTestClient.Credentials credentials) throws Exception {
        LocalTestClient local = LocalTestClient.connect(service.getEndpoint());
        local.hello();
        local.authenticate(credentials);
        return local;
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void theDeviceSignsInThePromptWhileAnotherApplicationIsAnswered() throws Exception {
        FakeHost host = new FakeHost();
        Wallet software = PwcTestWallets.software("Device", ScriptType.P2WPKH);
        Wallet device = PwcTestWallets.hardware(software);
        PwcTestWallets.fund(device, 0, 300_000, 900);
        host.forms.add(new WalletForm(new Storage(new File(dir, "device")), device));

        CountDownLatch deviceAsked = new CountDownLatch(1);
        CountDownLatch confirmed = new CountDownLatch(1);
        AtomicBoolean onFxThread = new AtomicBoolean();
        PwcPromptHandler.DeviceSigner fakeDevice = (wallet, psbt, withdrawn) -> {
            onFxThread.set(Platform.isFxApplicationThread());
            deviceAsked.countDown();
            try {
                //The user confirms on the device; this fake holds the JavaFX thread meanwhile, which no backend call may need
                assertTrue(confirmed.await(30, TimeUnit.SECONDS));
                PSBT signed = new PSBT(psbt.serialize());
                software.copy().sign(signed);
                return signed;
            } catch(Exception e) {
                throw new IllegalStateException(e);
            }
        };
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(host, new File(dir, "pwc"), endpoints, "pwc-device-" + UUID.randomUUID().toString().substring(0, 8),
                (s, b) -> new PwcPromptHandler(s, b, fakeDevice));
        service.start();
        ExecutorService clients = Executors.newFixedThreadPool(2);
        try {
            assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
            String accountId = service.getBackend().getIds().accountId(device);
            LocalTestClient.Credentials trader = pairAndGrant(service, clients, "Trader", "111111", List.of("wallets:read", "psbt:sign", "transactions:broadcast"));
            LocalTestClient.Credentials watcher = pairAndGrant(service, clients, "Watcher", "222222", List.of("wallets:read", "balances:read"));

            byte[] foreign = PwcTestWallets.software("Other", ScriptType.P2WPKH, PwcTestWallets.OTHER_SEED).getFreshNode(KeyPurpose.RECEIVE).getOutputScript().getProgram();
            CreatedPsbt created = service.getBackend().createPsbt(accountId, new CreateRequest(List.of(new TxOut(100_000, foreign)), 2_000, null, true), Set.of());
            Future<JsonNode> signing = clients.submit(() -> {
                try(LocalTestClient local = session(service, trader)) {
                    return local.await(local.call("psbt.sign", Map.of("account_id", accountId, "psbt", Base64.getEncoder().encodeToString(created.psbt()),
                            "idempotency_key", UUID.randomUUID().toString())));
                }
            });
            answerWhenShown(PwcPromptDialog.APPROVE, pane -> assertTrue(allText(pane).contains("100 000") || allText(pane).contains("100,000"), allText(pane)));
            assertTrue(deviceAsked.await(30, TimeUnit.SECONDS), "the device is asked after the approval");
            assertTrue(onFxThread.get(), "in the prompt flow");
            assertFalse(signing.isDone(), "the prompt is answered only once the device has signed");

            try(LocalTestClient local = session(service, watcher)) {
                long start = System.nanoTime();
                JsonNode balance = local.call("account.getBalance", Map.of("account_id", accountId));
                Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
                assertTrue(elapsed.compareTo(Duration.ofSeconds(2)) < 0, "a second application waited " + elapsed + " during the device confirmation");
                assertEquals("300000", balance.get("confirmed_sats").asText(), balance.toString());
            }
            confirmed.countDown();

            JsonNode signed = signing.get(60, TimeUnit.SECONDS);
            assertEquals("completed", signed.get("state").asText(), signed.toString());
            assertEquals(0, signed.get("result").get("signed_input_indexes").get(0).asInt());
            PSBT psbt = new PSBT(Base64.getDecoder().decode(signed.get("result").get("psbt").asText()));
            device.finalise(psbt);
            Transaction transaction = psbt.extractTransaction();

            try(LocalTestClient local = session(service, trader)) {
                JsonNode broadcast = local.await(local.call("transaction.broadcast", Map.of("account_id", accountId,
                        "raw_transaction", Utils.bytesToHex(transaction.bitcoinSerialize()), "idempotency_key", UUID.randomUUID().toString())));
                assertEquals("completed", broadcast.get("state").asText(), broadcast.toString());
                assertEquals(transaction.getTxId().toString(), broadcast.get("result").get("txid").asText());
            }
            assertEquals(List.of(transaction.getTxId()), host.broadcasts.stream().map(Transaction::getTxId).toList());
        } finally {
            confirmed.countDown();
            clients.shutdownNow();
            service.stop();
        }
    }

    /** The application host whose connection state, like {@code AppServices.isConnected()}, may only be read on the JavaFX thread. */
    private static final class FxOnlyHost extends AppPwcHost {
        private final List<WalletForm> forms;
        final List<Transaction> sent = new CopyOnWriteArrayList<>();

        FxOnlyHost(List<WalletForm> forms) {
            this.forms = forms;
        }

        @Override
        public List<WalletForm> openWalletForms() {
            return forms;
        }

        @Override
        protected boolean connected() {
            if(!Platform.isFxApplicationThread()) {
                throw new IllegalStateException("Service must only be used from the FX Application Thread");
            }
            return true;
        }

        @Override
        protected Sha256Hash send(Transaction transaction) {
            sent.add(transaction);
            return transaction.getTxId();
        }
    }

    @Test
    void balanceRemembersTheLastSuccessfulRefreshThroughFailureAndRetry() throws Exception {
        Wallet wallet = PwcTestWallets.software("History", ScriptType.P2WPKH);
        PwcTestWallets.fund(wallet, 0, 200_000, 900);
        var storage = new Storage(new File(dir, "history"));
        Wallet sibling = wallet.addChildWallet(StandardAccount.ACCOUNT_1);
        var host = new FxOnlyHost(List.of(new WalletForm(storage, wallet), new WalletForm(storage, sibling)));
        var backend = new PwcWalletBackend(host, PwcIds.load(new File(dir, "pwc")));
        String id = backend.getIds().accountId(wallet);
        onFx(() -> {
            host.publish();
            assertEquals(SyncState.UNKNOWN, backend.balance(id, Set.of()).sync().state());
            host.walletHistoryStatus(new WalletHistoryFinishedEvent(wallet));
            host.publish();
            var success = backend.balance(id, Set.of());
            assertEquals(SyncState.SYNCED, success.sync().state());
            assertEquals(success.updatedAt(), backend.balance(id, Set.of()).updatedAt());
            host.walletHistoryStatus(new WalletHistoryFailedEvent(wallet, new Exception()));
            host.publish();
            host.walletHistoryStatus(new WalletHistoryFinishedEvent(sibling));
            host.publish();
            var stale = backend.balance(id, Set.of());
            assertEquals(SyncState.UNKNOWN, stale.sync().state());
            assertEquals(success.updatedAt(), stale.updatedAt());
            host.walletHistoryStatus(new WalletHistoryStartedEvent(wallet, null));
            host.publish();
            assertEquals(SyncState.SYNCING, backend.balance(id, Set.of()).sync().state());
            assertEquals(success.updatedAt(), backend.balance(id, Set.of()).updatedAt());
            host.walletHistoryStatus(new WalletHistoryFinishedEvent(wallet));
            host.publish();
            assertEquals(SyncState.SYNCED, backend.balance(id, Set.of()).sync().state());
            return null;
        });
    }

    @Test
    void theBackendAnswersOffTheBlockedJavaFxThreadAndBroadcastsWhileConnected() throws Exception {
        Wallet wallet = PwcTestWallets.software("Blocked", ScriptType.P2WPKH);
        PwcTestWallets.fund(wallet, 0, 200_000, 900);
        PwcTestWallets.fund(wallet, 1, 100_000, 900);
        FxOnlyHost host = new FxOnlyHost(List.of(new WalletForm(new Storage(new File(dir, "blocked")), wallet)));
        onFx(() -> {
            host.walletHistoryStatus(new WalletHistoryFinishedEvent(wallet));
            host.publish();
            return null;
        });
        PwcWalletBackend backend = new PwcWalletBackend(host, PwcIds.load(new File(dir, "pwc")));
        String accountId = backend.getIds().accountId(wallet);
        byte[] foreign = PwcTestWallets.software("Other", ScriptType.P2WPKH, PwcTestWallets.OTHER_SEED).getFreshNode(KeyPurpose.RECEIVE).getOutputScript().getProgram();

        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch blocked = new CountDownLatch(1);
        Platform.runLater(() -> {
            blocked.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch(InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            assertTrue(blocked.await(10, TimeUnit.SECONDS));
            Future<String> answered = caller.submit(() -> {
                assertEquals(300_000, backend.balance(accountId, Set.of()).components().confirmedSats());
                assertEquals(SyncState.SYNCED, backend.balance(accountId, Set.of()).sync().state());
                assertEquals(2, backend.utxos(accountId, Set.of()).size());
                assertNotNull(backend.createAddress(accountId, "Blocked"));
                CreatedPsbt created = backend.createPsbt(accountId, new CreateRequest(List.of(new TxOut(150_000, foreign)), 2_000, null, true), Set.of());
                SignedPsbt signed = backend.signPsbt(accountId, created.psbt(), List.of(0));
                assertEquals(List.of(0), signed.signedInputs());
                PSBT psbt = new PSBT(signed.psbt());
                wallet.copy().finalise(psbt);
                return backend.broadcast("regtest", psbt.extractTransaction().bitcoinSerialize());
            });
            String txid = answered.get(2, TimeUnit.SECONDS);
            assertEquals(List.of(txid), host.sent.stream().map(t -> t.getTxId().toString()).toList(), "the broadcast reached the server");
        } finally {
            release.countDown();
            caller.shutdownNow();
        }
    }
}
