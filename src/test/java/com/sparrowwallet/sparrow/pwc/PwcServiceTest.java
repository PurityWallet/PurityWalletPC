package com.sparrowwallet.sparrow.pwc;

import com.sparrowwallet.sparrow.io.OwnerOnlyFiles;
import com.sparrowwallet.drongo.Network;
import org.bitcoinpurity.pwc.provider.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class PwcServiceTest {
    @TempDir
    File dir;

    private final List<PwcService> services = new ArrayList<>();
    private String providerId;

    @BeforeEach
    void setUp() {
        Network.set(Network.REGTEST);
        providerId = "pwc-test-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @AfterEach
    void stopAll() {
        services.forEach(PwcService::stop);
    }

    private PwcService service() {
        return service(Prompt::reject);
    }

    private PwcService service(PromptHandler prompts) {
        Path endpoints = PwcPlatform.isWindows() ? null : dir.toPath().resolve("run");
        PwcService service = new PwcService(new FakeHost(), new File(dir, "pwc"), endpoints, providerId, (s, backend) -> prompts);
        services.add(service);
        return service;
    }

    private static int freePort() throws IOException {
        try(ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            return socket.getLocalPort();
        }
    }

    /** Any failure to connect counts as not accepting: a host may refuse, drop (time out) or not route the attempt. */
    private static boolean accepts(InetAddress address, int port) {
        try(Socket socket = new Socket(Proxy.NO_PROXY)) {
            socket.connect(new InetSocketAddress(address, port), 2000);
            return true;
        } catch(IOException e) {
            return false;
        }
    }

    /**
     * The local addresses of this process's listening TCP sockets as {@code /proc/net/tcp} writes them (127.0.0.1:27180 is
     * {@code 0100007F:69EC}). Linux only: elsewhere it is empty, and the tests rely on their port checks.
     */
    private static Set<String> tcpListeners() throws IOException {
        Path fds = Path.of("/proc/self/fd");
        if(!Files.isDirectory(fds)) {
            return Set.of();
        }
        Set<String> sockets = new HashSet<>();
        try(var links = Files.list(fds)) {
            for(Path fd : links.toList()) {
                try {
                    String target = Files.readSymbolicLink(fd).toString();
                    if(target.startsWith("socket:[")) {
                        sockets.add(target.substring(8, target.length() - 1));
                    }
                } catch(IOException e) {
                    // Closed since it was listed.
                }
            }
        }
        Set<String> listeners = new HashSet<>();
        // Without IPv6 there is no tcp6 table.
        for(Path table : List.of(Path.of("/proc/self/net/tcp"), Path.of("/proc/self/net/tcp6")).stream().filter(Files::exists).toList()) {
            for(String line : Files.readAllLines(table).stream().skip(1).toList()) {
                String[] fields = line.strip().split("\\s+");
                if(fields[3].equals("0A") && sockets.contains(fields[9])) {
                    listeners.add(fields[1]);
                }
            }
        }
        return listeners;
    }

    private Path snapshot() {
        return dir.toPath().resolve("pwc").resolve(PwcState.SNAPSHOT);
    }

    /** Waits up to five seconds for the snapshot file to differ from {@code previous}, which may be null. */
    private byte[] awaitSnapshotOtherThan(byte[] previous) throws Exception {
        for(int i = 0; i < 50; i++) {
            if(Files.exists(snapshot())) {
                byte[] current = Files.readAllBytes(snapshot());
                if(!Arrays.equals(current, previous)) {
                    return current;
                }
            }
            Thread.sleep(100);
        }
        return fail("The snapshot was not saved");
    }

    /** A pairing URI whose Client listens on {@code wss://relay.example}; {@code n} makes its secret unique. */
    private static String pairingUri(int n, boolean delegator) {
        return "pwc-remote://79be667ef9dcbbac55a06295ce870b07029bfcdb2dce28d959f2815b16f81798?v=1&secret=000102030405060708090a0b0c0d0e"
                + String.format("%02x", n) + "&relay=wss%3A%2F%2Frelay.example&name=Shop%20Helper" + (delegator ? "&delegator=1" : "");
    }

    @Test
    void providerIdsSeparateTheNetworks() {
        assertEquals("puritywallet", PwcService.providerId(Network.MAINNET));
        assertEquals("puritywallet-signet", PwcService.providerId(Network.SIGNET));
        assertEquals("puritywallet-regtest", PwcService.providerId(Network.REGTEST));
    }

    @Test
    void endpointProblemsAreDescribedForTheUser() {
        Path path = Path.of("/run/user/1000/pwc/puritywallet.sock");
        assertTrue(PwcService.describe(EndpointException.Kind.ALREADY_RUNNING, path, "").contains("Another PurityWallet instance"));
        assertTrue(PwcService.describe(EndpointException.Kind.NAME_TAKEN, path, "").contains("Another program"));
        assertTrue(PwcService.describe(EndpointException.Kind.UNSAFE_DIRECTORY, path, "").contains("closed to other users"));
        assertTrue(PwcService.describe(EndpointException.Kind.PATH_TOO_LONG, path, "").contains("too long"));
        assertTrue(PwcService.describe(EndpointException.Kind.IO, path, "Permission denied").endsWith("Permission denied"));
        for(EndpointException.Kind kind : EndpointException.Kind.values()) {
            assertTrue(PwcService.describe(kind, path, "").contains(path.toString()), kind.name());
        }
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void startsAndStopsAndKeepsOnlyTheSaltAndTheSnapshot() throws Exception {
        PwcService service = service();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertNull(service.getMessage());
        assertTrue(service.getEndpoint().toString().endsWith(providerId + (PwcPlatform.isWindows() ? "" : ".sock")), service.getEndpoint().toString());
        assertEquals(List.of(), service.pairedClients());

        service.stop();
        assertEquals(PwcService.Status.STOPPED, service.getStatus());
        assertNull(service.getEndpoint());
        String[] files = new File(dir, "pwc").list();
        Arrays.sort(files);
        assertArrayEquals(new String[] {PwcIds.SALT_FILE, PwcState.SNAPSHOT}, files);
        if(!PwcPlatform.isWindows()) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(snapshot())));
        }

        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertNull(service.getMessage());
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void clientChangesAreSavedWithinASecondAndLocalPairingsEndWithPwc() throws Exception {
        PwcService service = service(prompt -> {
            if(prompt instanceof PairingPrompt pairing) {
                pairing.approve();
            } else {
                prompt.reject();
            }
        });
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        byte[] empty = awaitSnapshotOtherThan(null);
        try(LocalTestClient client = LocalTestClient.connect(service.getEndpoint())) {
            client.hello();
            client.pair("Saved Test", "112233");
        }
        assertEquals(1, service.pairedClients().size());
        awaitSnapshotOtherThan(empty);

        service.stop();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertEquals(List.of(), service.pairedClients(), "only browser extension pairings outlast PWC");
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void anUnreadableSnapshotIsSetAsideAndPwcStartsWithoutPairings() throws Exception {
        File pwcDir = new File(dir, "pwc");
        OwnerOnlyFiles.createDirectory(pwcDir.toPath());
        OwnerOnlyFiles.createFile(snapshot());
        Files.writeString(snapshot(), "not a snapshot");
        PwcService service = service();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertTrue(service.getMessage().contains("pair again"), service.getMessage());
        assertTrue(service.pairedClients().isEmpty());
        File[] kept = pwcDir.listFiles((d, name) -> name.startsWith(PwcState.SNAPSHOT + ".unreadable-"));
        assertEquals(1, kept.length);
        assertEquals("not a snapshot", Files.readString(kept[0].toPath()));
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void browserExtensionsAreOffByDefaultAndNoPortIsOpened() throws Exception {
        int port = freePort();
        PwcService service = service();
        service.setBrowserExtensions(false, port);
        Set<String> before = tcpListeners();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertEquals(before, tcpListeners(), "PWC opens no TCP listener");
        assertNull(service.getRelayUrl());
        assertNull(service.getBrowserMessage());
        assertEquals(List.of(), service.getRemoteRelays());
        assertFalse(accepts(InetAddress.getLoopbackAddress(), port));
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void browserExtensionsGetARelayOnTheLoopbackAddressOnly() throws Exception {
        int port = freePort();
        PwcService service = service();
        service.setBrowserExtensions(true, port);
        Set<String> before = tcpListeners();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertEquals("ws://127.0.0.1:" + port, service.getRelayUrl());
        if(Files.isDirectory(Path.of("/proc/self/fd"))) {
            Set<String> added = new HashSet<>(tcpListeners());
            added.removeAll(before);
            assertEquals(Set.of(String.format("0100007F:%04X", port)), added, "the relay on 127.0.0.1 is the only TCP listener");
        }
        assertNull(service.getBrowserMessage());
        assertEquals(List.of("ws://127.0.0.1:" + port), service.getRemoteRelays());
        assertTrue(accepts(InetAddress.getByName("127.0.0.1"), port));
        for(InetAddress address : NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses).toList()) {
            if(!address.isLoopbackAddress() && !address.isLinkLocalAddress()) {
                assertFalse(accepts(address, port), address.toString());
            }
        }

        service.stop();
        assertNull(service.getRelayUrl());
        assertEquals(List.of(), service.getRemoteRelays());
        assertFalse(accepts(InetAddress.getLoopbackAddress(), port));
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void aTakenPortIsReportedAndLocalApplicationsStillConnect() throws Exception {
        try(ServerSocket other = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            PwcService service = service();
            service.setBrowserExtensions(true, other.getLocalPort());
            service.start();
            assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
            assertNotNull(service.getEndpoint());
            assertNull(service.getRelayUrl());
            assertEquals(List.of(), service.getRemoteRelays());
            String message = service.getBrowserMessage();
            assertNotNull(message);
            assertTrue(message.contains(String.valueOf(other.getLocalPort())) && message.contains("another program") && message.contains("port"), message);
        }
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void aBrowserExtensionIsRefusedWithoutAPromptWhileBrowserExtensionsAreOff() throws Exception {
        List<Prompt> prompts = new CopyOnWriteArrayList<>();
        PwcService service = service(prompt -> {
            prompts.add(prompt);
            prompt.reject();
        });
        service.start();
        RemoteException e = assertThrows(RemoteException.class, () -> service.pairRemote(List.of("wss://relay.example"), pairingUri(1, true),
                code -> fail("no code is shown for a refused pairing")));
        assertEquals(RemoteException.Kind.DELEGATION_DISABLED, e.kind());
        assertEquals(List.of(), prompts);
        assertEquals(List.of(), service.pairedClients());
        assertEquals(List.of(), service.getRemoteRelays());
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void pairingAddsRelaysToTheLoopbackRelayAndKeepsIt() throws Exception {
        int port = freePort();
        PwcService service = service();
        service.setBrowserExtensions(true, port);
        service.start();
        String loopback = "ws://127.0.0.1:" + port;
        assertEquals(RemoteException.Kind.REFUSED, assertThrows(RemoteException.class,
                () -> service.pairRemote(List.of("wss://relay.example"), pairingUri(2, false), code -> {})).kind());
        assertEquals(List.of(loopback, "wss://relay.example"), service.getRemoteRelays());
        assertEquals(RemoteException.Kind.INVALID_RELAY, assertThrows(RemoteException.class,
                () -> service.pairRemote(List.of("http://relay.example"), pairingUri(3, false), code -> {})).kind());
        assertEquals(List.of(loopback, "wss://relay.example"), service.getRemoteRelays());
        assertEquals(RemoteException.Kind.REFUSED, assertThrows(RemoteException.class,
                () -> service.pairRemote(List.of(), pairingUri(4, false), code -> {})).kind());
        assertEquals(List.of(loopback), service.getRemoteRelays());
        assertTrue(accepts(InetAddress.getLoopbackAddress(), port));
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void pairRemoteAppOffersTheDefaultRelayUntilOtherRelaysAreInUse() throws Exception {
        PwcService service = service();
        service.start();
        assertEquals(List.of("wss://relay.bitcoinpurity.org"), service.getPairingRelays());
        assertEquals(List.of(), service.getRemoteRelays(), "the default relay is not used before a pairing");
        service.stop();

        int port = freePort();
        service.setBrowserExtensions(true, port);
        service.start();
        String loopback = "ws://127.0.0.1:" + port;
        assertEquals(List.of(loopback, "wss://relay.bitcoinpurity.org"), service.getPairingRelays());
        assertEquals(List.of(loopback), service.getRemoteRelays(), "the default relay is not used before a pairing");
        assertEquals(RemoteException.Kind.REFUSED, assertThrows(RemoteException.class,
                () -> service.pairRemote(List.of("wss://relay.example"), pairingUri(5, false), code -> {})).kind());
        assertEquals(List.of(loopback, "wss://relay.example"), service.getPairingRelays());
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void aSecondInstanceReportsTheRunningOne() {
        service().start();
        PwcService second = service();
        second.start();
        assertEquals(PwcService.Status.FAILED, second.getStatus());
        assertTrue(second.getMessage().contains("already serves PWC") || second.getMessage().contains("Another program"), second.getMessage());
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#hasNativeLibrary")
    void aLegacySnapshotIsRetiredAndPwcStartsFresh() throws Exception {
        File pwcDir = new File(dir, "pwc");
        OwnerOnlyFiles.createDirectory(pwcDir.toPath());
        Path legacy = pwcDir.toPath().resolve(PwcState.LEGACY_SNAPSHOT);
        OwnerOnlyFiles.createFile(legacy);
        Files.writeString(legacy, "legacy test snapshot");
        PwcService service = service();
        service.start();
        assertEquals(PwcService.Status.RUNNING, service.getStatus(), service.getMessage());
        assertTrue(service.pairedClients().isEmpty());
        assertTrue(service.grants().isEmpty());
        assertFalse(Files.exists(legacy));
        File[] kept = pwcDir.listFiles((d, name) -> name.startsWith(PwcState.LEGACY_SNAPSHOT + ".retired-"));
        assertEquals(1, kept.length);
        assertEquals("legacy test snapshot", Files.readString(kept[0].toPath()));
        service.stop();
        assertFalse(Files.exists(legacy));
    }

    @Test
    @EnabledIf("com.sparrowwallet.sparrow.pwc.PwcPlatform#lacksNativeLibrary")
    void platformsWithoutTheNativeLibraryReportPwcAsUnavailable() {
        PwcService service = service();
        service.start();
        assertEquals(PwcService.Status.UNAVAILABLE, service.getStatus());
        assertTrue(service.getMessage().contains("not available on this platform"), service.getMessage());
        service.start();
        assertEquals(PwcService.Status.UNAVAILABLE, service.getStatus());
        service.stop();
    }
}
