package com.sparrowwallet.sparrow.net;

import com.google.common.net.HostAndPort;
import com.sparrowwallet.drongo.protocol.*;
import com.sparrowwallet.drongo.psbt.PSBT;
import com.sparrowwallet.drongo.wallet.BlockTransaction;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrowwallet.tern.http.client.HttpResponseException;
import com.sparrowwallet.drongo.Network;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static com.sparrowwallet.sparrow.net.LegacyUtxoChecker.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class LegacyUtxoCheckerTest {
    private static final String TXID = "ab".repeat(32);
    private static final LegacyUtxoChecker.Utxo COIN = new LegacyUtxoChecker.Utxo(TXID, 0, 1234, "0014abcd");
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void legacyEndpointsMatchThePurityNetworkAndExcludeOtherNetworks() {
        assertEquals("https://mempool.space/api", LegacyUtxoChecker.getApi(Network.MAINNET));
        assertEquals("https://mempool.space/signet/api", LegacyUtxoChecker.getApi(Network.SIGNET));
        for(Network network : Network.values()) {
            assertEquals(network == Network.MAINNET || network == Network.SIGNET, LegacyUtxoChecker.isSupported(network));
            if(network != Network.MAINNET && network != Network.SIGNET) {
                assertNull(LegacyUtxoChecker.getApi(network));
            }
        }
    }

    @Test
    void requiresMatchingUnspentOutputAndGroupsTransactionRequests() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        var checker = new LegacyUtxoChecker(path -> {
            calls.incrementAndGet();
            return json(path.endsWith("outspends") ? "[{\"spent\":false},{\"spent\":true}]" : transaction(TXID, 1234, "0014abcd"));
        });
        var spent = new LegacyUtxoChecker.Utxo(TXID, 1, 1234, "0014abcd");
        var result = checker.check(List.of(COIN, spent));
        assertEquals(SHARED, result.get(COIN));
        assertEquals(ABSENT, result.get(spent));
        assertEquals(2, calls.get());
    }

    @Test
    void valueScriptAndSpentDifferencesAreAbsent() throws Exception {
        for(String tx : List.of(transaction(TXID, 1235, "0014abcd"), transaction(TXID, 1234, "0014ffff"))) {
            assertEquals(ABSENT, check(tx, "[{\"spent\":false}]"));
        }
        assertEquals(ABSENT, check(transaction(TXID, 1234, "0014abcd"), "[{\"spent\":true}]"));
    }

    @Test
    void onlyTransaction404MeansAbsent() throws Exception {
        assertEquals(ABSENT, new LegacyUtxoChecker(path -> { throw new HttpResponseException("missing", 404); }).check(List.of(COIN)).get(COIN));
        assertEquals(UNKNOWN, new LegacyUtxoChecker(path -> {
            if(path.endsWith("outspends")) throw new HttpResponseException("missing", 404);
            return json(transaction(TXID, 1234, "0014abcd"));
        }).check(List.of(COIN)).get(COIN));
        for(int code : List.of(429, 500, 503)) {
            assertEquals(UNKNOWN, new LegacyUtxoChecker(path -> { throw new HttpResponseException("unavailable", code); }).check(List.of(COIN)).get(COIN));
        }
        assertEquals(UNKNOWN, new LegacyUtxoChecker(path -> { throw new java.net.SocketTimeoutException(); }).check(List.of(COIN)).get(COIN));
    }

    @Test
    void malformedOrIncompleteDataRemainsUnknown() throws Exception {
        for(String tx : List.of("{}", transaction("cd".repeat(32), 1234, "0014abcd"),
                "{\"txid\":\"" + TXID + "\",\"vout\":[{\"value\":1234.5,\"scriptpubkey\":\"0014abcd\"}]}",
                "{\"txid\":\"" + TXID + "\",\"vout\":[]}")) {
            assertEquals(UNKNOWN, check(tx, "[{\"spent\":false}]"));
        }
        for(String spent : List.of("{}", "[]", "[{}]", "[{\"spent\":\"false\"}]")) {
            assertEquals(UNKNOWN, check(transaction(TXID, 1234, "0014abcd"), spent));
        }
        var missing = new LegacyUtxoChecker.Utxo(TXID, 0, -1, null);
        assertEquals(UNKNOWN, new LegacyUtxoChecker(path -> json(path.endsWith("outspends") ? "[{\"spent\":false}]" : transaction(TXID, 1234, "0014abcd"))).check(List.of(missing)).get(missing));
    }

    @Test
    void replayWarningRequiresAllInputsAndNeverTreatsUnknownAsSafe() {
        var other = new LegacyUtxoChecker.Utxo("cd".repeat(32), 0, 1234, "0014abcd");
        assertEquals(SHARED, LegacyUtxoChecker.summarize(List.of(COIN, other), Map.of(COIN, SHARED, other, SHARED)));
        assertEquals(ABSENT, LegacyUtxoChecker.summarize(List.of(COIN, other), Map.of(COIN, SHARED, other, ABSENT)));
        assertEquals(UNKNOWN, LegacyUtxoChecker.summarize(List.of(COIN, other), Map.of(COIN, SHARED)));
        assertEquals(UNKNOWN, LegacyUtxoChecker.summarize(List.of(COIN, other), Map.of(COIN, ABSENT, other, UNKNOWN)));
        assertEquals(ABSENT, LegacyUtxoChecker.summarize(List.of(), Map.of()));
    }

    @Test
    void onlyTxidBoundOutputsProvideReplayMetadata() {
        Script script = new Script(new byte[]{0x51});
        Transaction parent = new Transaction();
        parent.addOutput(1234, script);
        Transaction spend = new Transaction();
        spend.addInput(parent.getTxId(), 0, script);
        spend.addOutput(1000, script);
        PSBT psbt = new PSBT(spend);
        var input = psbt.getPsbtInputs().getFirst();
        var unknown = new LegacyUtxoChecker.Utxo(parent.getTxId().toString(), 0, -1, null);
        var verified = new LegacyUtxoChecker.Utxo(parent.getTxId().toString(), 0, 1234, "51");
        input.setWitnessUtxo(parent.getOutputs().getFirst());
        assertEquals(unknown, LegacyUtxoChecker.inputs(spend, psbt, null, Map.of()).getFirst());
        var history = Map.of(parent.getTxId(), new BlockTransaction(parent.getTxId(), 1, null, null, parent));
        assertEquals(verified, LegacyUtxoChecker.inputs(spend, psbt, null, history).getFirst());
        input.setWitnessUtxo(new TransactionOutput(null, 1235, script));
        assertEquals(unknown, LegacyUtxoChecker.inputs(spend, psbt, null, history).getFirst());
        input.setWitnessUtxo(null);
        input.setNonWitnessUtxo(parent);
        assertEquals(verified, LegacyUtxoChecker.inputs(spend, psbt, null, Map.of()).getFirst());
        input.setNonWitnessUtxo(spend);
        assertEquals(unknown, LegacyUtxoChecker.inputs(spend, psbt, null, history).getFirst());
        var wrongHistory = Map.of(parent.getTxId(), new BlockTransaction(parent.getTxId(), 1, null, null, spend));
        assertEquals(unknown, LegacyUtxoChecker.inputs(spend, null, null, wrongHistory).getFirst());
    }

    @Test
    void proxyRequiredChecksWaitForAnAvailableRoute() throws Exception {
        var proxy = HostAndPort.fromParts("localhost", 9050);
        List<HostAndPort> routes = new ArrayList<>();
        var service = new LegacyUtxoChecker.CheckService(List.of(COIN)) {
            @Override
            Map<LegacyUtxoChecker.Utxo, LegacyUtxoChecker.Status> checkOnline(String api, HostAndPort route) {
                routes.add(route);
                return Map.of(COIN, SHARED);
            }
        };
        for(Network network : List.of(Network.MAINNET, Network.SIGNET)) {
            routes.clear();
            assertEquals(UNKNOWN, service.check(network, true, true, null).get(COIN));
            assertEquals(UNKNOWN, service.check(network, false, true, proxy).get(COIN));
            assertTrue(routes.isEmpty());
            assertEquals(SHARED, service.check(network, true, true, proxy).get(COIN));
            assertEquals(UNKNOWN, service.check(network, true, true, null).get(COIN));
            assertEquals(List.of(proxy), routes);
            assertEquals(SHARED, service.check(network, true, false, null).get(COIN));
            assertNull(routes.getLast());
        }
    }

    @org.junit.jupiter.api.Tag("checkpoint")
    @Test
    void liveLegacyApiRecognizesMissingTransaction() throws Exception {
        var client = new com.sparrowwallet.tern.http.client.HttpClientService(10_000);
        try {
            for(Network network : List.of(Network.MAINNET, Network.SIGNET)) {
                var checker = new LegacyUtxoChecker(path -> client.requestJson(LegacyUtxoChecker.getApi(network) + path, JsonNode.class, Map.of("Cache-Control", "no-cache")));
                assertEquals(ABSENT, checker.check(List.of(COIN)).get(COIN), network.getName());
            }
        } finally {
            client.stop();
        }
    }

    private LegacyUtxoChecker.Status check(String tx, String spent) throws Exception {
        return new LegacyUtxoChecker(path -> json(path.endsWith("outspends") ? spent : tx)).check(List.of(COIN)).get(COIN);
    }

    private JsonNode json(String value) throws Exception { return mapper.readTree(value); }

    private String transaction(String txid, long value, String script) {
        String output = "{\"value\":" + value + ",\"scriptpubkey\":\"" + script + "\"}";
        return "{\"txid\":\"" + txid + "\",\"vout\":[" + output + "," + output + "]}";
    }
}
