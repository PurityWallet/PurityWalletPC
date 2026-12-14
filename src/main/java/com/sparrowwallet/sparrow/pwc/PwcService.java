package com.sparrowwallet.sparrow.pwc;

import com.sparrowwallet.drongo.Network;
import com.sparrowwallet.sparrow.EventManager;
import com.sparrowwallet.sparrow.SparrowWallet;
import org.bitcoinpurity.pwc.provider.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Serves the wallets open in this application over PWC LOCAL and REMOTE. With browser extensions allowed, a loopback
 * relay and REMOTE run with LOCAL, and Clients may pair as delegators that act for websites (REMOTE §4.6, §5.7).
 * Delegator pairings and their websites are saved and outlast PWC; every other pairing ends when PWC stops.
 */
public class PwcService {
    private static final Logger log = LoggerFactory.getLogger(PwcService.class);

    /** The default loopback relay port (PWC-REGISTRY-001). */
    public static final int LOOPBACK_PORT = 27180;

    /** The public relay Pair Remote App offers by default (REQ-024). */
    public static final String DEFAULT_RELAY = "wss://relay.bitcoinpurity.org";

    public enum Status { STOPPED, RUNNING, FAILED, UNAVAILABLE }

    private final PwcHost host;
    private final File dir;
    private final Path endpointDirectory;
    private final String providerId;
    private final BiFunction<PwcService, PwcWalletBackend, PromptHandler> prompts;

    private PwcWalletBackend backend;
    private Provider provider;
    private LocalServer server;
    private LoopbackRelay loopback;
    private RemoteServer remoteServer;
    private List<String> remoteRelays = List.of();
    private Consumer<String> remotePairingCode;
    private PwcEventForwarder forwarder;
    private ScheduledExecutorService executor;
    private Status status = Status.STOPPED;
    private volatile boolean running;
    private String message;
    private boolean browserExtensions;
    private int loopbackPort = LOOPBACK_PORT;
    private String browserMessage;
    private byte[] savedSnapshot;

    /** {@code endpointDirectory} null uses the platform's default endpoint. */
    public PwcService(PwcHost host, File dir, Path endpointDirectory, String providerId, BiFunction<PwcService, PwcWalletBackend, PromptHandler> prompts) {
        this.host = host;
        this.dir = dir;
        this.endpointDirectory = endpointDirectory;
        this.providerId = providerId;
        this.prompts = prompts;
    }

    public static String providerId(Network network) {
        return network == Network.MAINNET ? "puritywallet" : "puritywallet-" + network.getName();
    }

    static String platform() {
        String os = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch");
        return (os.startsWith("mac") ? "macos" : os.startsWith("windows") ? "windows" : os) + "-" + ("amd64".equals(arch) ? "x86_64" : "arm64".equals(arch) ? "aarch64" : arch);
    }

    static String describe(EndpointException.Kind kind, Path path, String detail) {
        return switch(kind) {
            case ALREADY_RUNNING -> "Another PurityWallet instance already serves PWC at " + path + ".";
            case NAME_TAKEN -> "Another program uses the PWC pipe name " + path + ", so PWC stays off.";
            case UNSAFE_DIRECTORY -> "The PWC endpoint directory " + path + " must belong to you and be closed to other users.";
            case PATH_TOO_LONG -> "The PWC socket path " + path + " is too long for this system.";
            case IO -> "PWC could not open its endpoint at " + path + ": " + detail;
        };
    }

    public synchronized void start() {
        if(status == Status.RUNNING || status == Status.UNAVAILABLE) {
            return;
        }
        if("macos-x86_64".equals(platform())) {
            status = Status.UNAVAILABLE;
            message = "PWC is not available on this platform (Intel Mac).";
            return;
        }
        message = null;
        browserMessage = null;
        savedSnapshot = null;
        try {
            backend = new PwcWalletBackend(host, PwcIds.load(dir));
            Config config = Config.defaults().toBuilder().providerName(SparrowWallet.APP_NAME).providerVersion(SparrowWallet.APP_VERSION)
                    .delegation(browserExtensions).build();
            provider = restore(config, prompts.apply(this, backend));
            server = endpointDirectory == null ? LocalServer.start(provider, providerId) : LocalServer.start(provider, endpointDirectory, providerId);
            PwcState.retireLegacySnapshot(dir);
            if(browserExtensions) {
                startLoopback();
            }
            executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "pwc-events");
                thread.setDaemon(true);
                return thread;
            });
            executor.scheduleWithFixedDelay(backend::expireApprovals, 1, 1, TimeUnit.SECONDS);
            // The SDK reports no change made by a Client (an unpairing, a revocation, a new website), so the snapshot is compared every second.
            executor.scheduleWithFixedDelay(this::save, 1, 1, TimeUnit.SECONDS);
            Provider notified = provider;
            ScheduledExecutorService events = executor;
            forwarder = new PwcEventForwarder(backend.getIds(), host::openWalletForms, event -> {
                try {
                    events.execute(() -> notifyIfRunning(notified, event));
                } catch(RejectedExecutionException e) {
                    // The service is stopping.
                }
            });
            EventManager.get().register(forwarder);
            status = Status.RUNNING;
            running = true;
            log.info("PWC provider listening on " + server.path());
        } catch(LinkageError e) {
            status = Status.UNAVAILABLE;
            message = "PWC is not available on this platform: the PWC SDK has no native library for " + platform() + ".";
            log.info(message, e);
            closeResources();
        } catch(EndpointException e) {
            status = Status.FAILED;
            message = describe(e.kind(), e.path(), e.getMessage());
            log.warn(message);
            closeResources();
        } catch(IOException | RemoteException | RuntimeException e) {
            status = Status.FAILED;
            message = "PWC could not start: " + e.getMessage();
            log.error(message, e);
            closeResources();
        }
    }

    /** The Provider of the saved snapshot, without the pairings that end with PWC. */
    private Provider restore(Config config, PromptHandler handler) throws IOException {
        byte[] snapshot = PwcState.loadSnapshot(dir);
        Provider restored = null;
        if(snapshot != null) {
            try {
                restored = Provider.withState(backend, config, handler, snapshot);
            } catch(StateException e) {
                PwcState.setAsideSnapshot(dir);
                message = "The saved PWC pairings could not be read, so browser extensions must pair again.";
                log.warn(message, e);
            }
        }
        if(restored == null) {
            restored = Provider.create(backend, config, handler);
        }
        endPairingsThatDoNotOutlastPwc(restored);
        return restored;
    }

    /** LOCAL and ordinary REMOTE pairings last one run of PWC (REQ-014); delegators keep their websites and grants. */
    private static void endPairingsThatDoNotOutlastPwc(Provider provider) {
        for(PairedClient client : provider.pairedClients()) {
            if(!client.isDelegator()) {
                provider.unpairClient(client.clientId());
            }
        }
    }

    /** A port the relay cannot take leaves LOCAL running and is reported on its own. */
    private void startLoopback() throws RemoteException {
        try {
            loopback = LoopbackRelay.start(loopbackPort);
        } catch(EndpointException e) {
            browserMessage = "Browser extensions cannot connect: PurityWallet could not listen on 127.0.0.1 port " + loopbackPort
                    + ", which another program may be using. Choose another port. (" + e.getMessage() + ")";
            log.warn(browserMessage);
            return;
        }
        remoteRelays = List.of(loopback.url());
        remoteServer = RemoteServer.start(provider, providerId, remoteRelays);
        log.info("PWC loopback relay listening at " + loopback.url());
    }

    /** Takes effect at the next {@link #start()}. */
    public synchronized void setBrowserExtensions(boolean enabled, int port) {
        browserExtensions = enabled;
        loopbackPort = port;
    }

    public synchronized void stop() {
        if(status != Status.RUNNING) {
            return;
        }
        running = false;
        EventManager.get().unregister(forwarder);
        backend.close();
        server.close();
        server = null;
        closeRemote();
        closeLoopback();

        // Closing the listeners leaves the pairings in the Provider's state, and LOCAL connections open.
        endPairingsThatDoNotOutlastPwc(provider);
        save();
        closeResources();
        status = Status.STOPPED;
    }

    /** Writes the snapshot if it changed since it was last written. */
    synchronized void save() {
        if(provider == null) {
            return;
        }
        byte[] snapshot = provider.saveState();
        if(Arrays.equals(snapshot, savedSnapshot)) {
            return;
        }
        try {
            PwcState.saveSnapshot(dir, snapshot);
            savedSnapshot = snapshot;
        } catch(IOException e) {
            log.error("Could not save the PWC pairings", e);
        }
    }

    private synchronized void notifyIfRunning(Provider notified, BackendEvent event) {
        if(running && provider == notified) {
            notified.notify(event);
        }
    }

    private void closeResources() {
        if(executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        if(server != null) {
            server.close();
            server = null;
        }
        closeRemote();
        closeLoopback();
        if(backend != null) {
            backend.close();
            backend = null;
        }
        if(provider != null) {
            provider.close();
            provider = null;
        }
    }

    /** Blocks while the user approves and the SDK delivers the pairing. Call off the JavaFX thread. */
    public void pairRemote(List<String> relays, String uri, Consumer<String> onCode) throws RemoteException {
        List<String> requestedRelays = List.copyOf(relays);
        Objects.requireNonNull(onCode);
        RemoteServer remote;
        boolean newServer;
        synchronized(this) {
            if(!running || remotePairingCode != null) {
                throw new IllegalStateException("PWC is stopped or a remote pairing is already in progress.");
            }
            if(loopback != null) {
                newServer = false;
                List<String> withLoopback = Stream.concat(Stream.of(loopback.url()), requestedRelays.stream()).distinct().toList();
                if(!remoteRelays.equals(withLoopback)) {
                    restartRemote(withLoopback);
                }
            } else {
                newServer = remoteServer == null;
                if(newServer) {
                    remoteServer = RemoteServer.start(provider, providerId, requestedRelays);
                    remoteRelays = requestedRelays;
                } else if(!remoteRelays.equals(requestedRelays)) {
                    throw new IllegalStateException("Restart PWC to change the relay list.");
                }
            }
            remote = remoteServer;
            remotePairingCode = onCode;
        }

        boolean paired = false;
        try {
            remote.pair(uri);
            paired = true;
            save();
        } finally {
            synchronized(this) {
                if(remoteServer == remote) {
                    remotePairingCode = null;
                    if(newServer && !paired) {
                        closeRemote();
                    }
                } else {
                    remote.close();
                }
            }
        }
    }

    /** One REMOTE server per Provider: the old one closes first, and comes back if the new relay list is refused. */
    private void restartRemote(List<String> relays) throws RemoteException {
        remoteServer.close();
        remoteServer = null;
        try {
            remoteServer = RemoteServer.start(provider, providerId, relays);
            remoteRelays = relays;
        } finally {
            if(remoteServer == null) {
                remoteServer = RemoteServer.start(provider, providerId, remoteRelays);
            }
        }
    }

    synchronized void showRemotePairingCode(String code) {
        if(remotePairingCode != null) {
            remotePairingCode.accept(code);
        }
    }

    public synchronized List<String> getRemoteRelays() {
        return remoteRelays;
    }

    /** The relays Pair Remote App starts with: those in use, and the default relay while none but the loopback relay is in use (REQ-024). */
    public synchronized List<String> getPairingRelays() {
        if(remoteRelays.size() > (loopback == null ? 0 : 1)) {
            return remoteRelays;
        }
        return Stream.concat(remoteRelays.stream(), Stream.of(DEFAULT_RELAY)).toList();
    }

    private void closeRemote() {
        // If pair() is entering JNI, its worker closes the detached server after the call returns.
        if(remoteServer != null && remotePairingCode == null) {
            remoteServer.close();
        }
        remoteServer = null;
        remoteRelays = List.of();
        remotePairingCode = null;
    }

    private void closeLoopback() {
        if(loopback != null) {
            loopback.close();
            loopback = null;
        }
    }

    public synchronized List<PairedClient> pairedClients() {
        return provider == null ? List.of() : provider.pairedClients();
    }

    public synchronized List<Grant> grants() {
        return provider == null ? List.of() : provider.grants();
    }

    public synchronized void revokeGrant(String grantId) {
        if(provider != null) {
            provider.revokeGrant(grantId);
            save();
        }
    }

    /** Unpairing a delegator also removes every website it acted for. */
    public synchronized void unpairClient(String clientId) {
        if(provider != null) {
            provider.unpairClient(clientId);
            save();
        }
    }

    /** The websites a delegator acts for. */
    public synchronized List<DelegatedPrincipal> delegatedPrincipals(String clientId) {
        return provider == null ? List.of() : provider.delegatedPrincipals(clientId);
    }

    /** Removes one website with its grants; its delegator stays paired. */
    public synchronized void revokeDelegated(String clientId) {
        if(provider != null) {
            provider.revokeDelegated(clientId);
            save();
        }
    }

    /** Read without the service lock, by threads that wait on the user. */
    boolean isRunning() {
        return running;
    }

    public synchronized Status getStatus() {
        return status;
    }

    public synchronized String getMessage() {
        return message;
    }

    public synchronized Path getEndpoint() {
        return server == null ? null : server.path();
    }

    /** The loopback relay's {@code ws:} URL while browser extensions can connect; otherwise null. */
    public synchronized String getRelayUrl() {
        return loopback == null ? null : loopback.url();
    }

    /** Why browser extensions cannot connect although they are allowed; otherwise null. */
    public synchronized String getBrowserMessage() {
        return browserMessage;
    }

    public PwcWalletBackend getBackend() {
        return backend;
    }
}
