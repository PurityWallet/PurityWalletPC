package com.sparrowwallet.sparrow.io.satochip;

import com.sparrowwallet.drongo.Drongo;
import com.sparrowwallet.drongo.wallet.WalletModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.smartcardio.CardException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SatochipAttestationTest {
    @TempDir
    Path directory;

    @Test
    void unsupportedCertificateStopsInitializationBeforePinOrSeedCommands() {
        List<Integer> commands = new ArrayList<>();
        SatochipCommandSet.Transport transport = new SatochipCommandSet.Transport() {
            public APDUResponse send(APDUCommand cmd) {
                commands.add(cmd.getIns());
                if(cmd.getIns() == (Constants.INS_GET_STATUS & 0xff)) {
                    return new APDUResponse(new byte[0], (byte)0x9c, (byte)0x04);
                }
                return new APDUResponse(new byte[0], (byte)0x6d, (byte)0);
            }
            public void disconnect() {}
        };
        SatoCardApi card = new SatoCardApi(WalletModel.SATOCHIP, "123456", new SatochipCommandSet(transport));
        assertThrows(CardException.class, () -> card.initialize(0, new byte[64]));
        assertEquals(List.of(Constants.INS_GET_STATUS & 0xff, Constants.INS_EXPORT_PKI_CERTIFICATE & 0xff), commands);
    }

    @Test
    void onlyACertifiedDeviceCanCompleteTheApduExchange() throws Exception {
        keytool("-genkeypair", "-alias", "issuer", "-keyalg", "EC", "-dname", "CN=Test issuer", "-ext", "bc=ca:true", "-ext", "ku=keyCertSign");
        keytool("-genkeypair", "-alias", "device", "-keyalg", "EC", "-dname", "CN=Test device");
        keytool("-certreq", "-alias", "device", "-file", "device.req");
        keytool("-gencert", "-alias", "issuer", "-infile", "device.req", "-outfile", "device.der", "-ext", "bc=ca:false", "-ext", "ku=digitalSignature");
        KeyStore keys = KeyStore.getInstance(directory.resolve("test.p12").toFile(), "fixture".toCharArray());
        PrivateKey deviceKey = (PrivateKey)keys.getKey("device", "fixture".toCharArray());
        byte[] cert = Files.readAllBytes(directory.resolve("device.der"));
        List<byte[]> challenges = new ArrayList<>();
        Function<APDUCommand, APDUResponse> device = command -> {
            byte[] data;
            if(command.getIns() == (Constants.INS_EXPORT_PKI_CERTIFICATE & 0xff)) {
                if(command.getP2() == 1) {
                    data = ByteBuffer.allocate(2).putShort((short)cert.length).array();
                } else {
                    ByteBuffer range = ByteBuffer.wrap(command.getData());
                    int offset = Short.toUnsignedInt(range.getShort());
                    int length = Short.toUnsignedInt(range.getShort());
                    data = Arrays.copyOfRange(cert, offset, offset + length);
                }
            } else {
                assertEquals(Constants.INS_CHALLENGE_RESPONSE_PKI & 0xff, command.getIns());
                challenges.add(command.getData().clone());
                try {
                    Signature signer = Signature.getInstance("SHA256withECDSA");
                    signer.initSign(deviceKey);
                    signer.update("Challenge:".getBytes(StandardCharsets.US_ASCII));
                    signer.update(new byte[32]);
                    signer.update(command.getData());
                    byte[] signature = signer.sign();
                    data = ByteBuffer.allocate(34 + signature.length).put(new byte[32]).putShort((short)signature.length).put(signature).array();
                } catch(Exception e) {
                    throw new AssertionError(e);
                }
            }
            return new APDUResponse(data, (byte)0x90, (byte)0);
        };
        assertThrows(CardException.class, () -> SatochipAttestation.verify(device));
        assertTrue(challenges.isEmpty());
        X509Certificate trustedIssuer = (X509Certificate)keys.getCertificate("issuer");
        SatochipAttestation.verify(device, trustedIssuer);
        SatochipAttestation.verify(device, trustedIssuer);
        assertEquals(2, challenges.size());
        assertFalse(Arrays.equals(challenges.get(0), challenges.get(1)));
    }

    @Test
    void initializationRequiresSuccessfulWritesAndFreshSeededStatus() throws Exception {
        int setup = Constants.INS_SETUP & 0xff, verify = Constants.INS_VERIFY_PIN & 0xff;
        int seed = Constants.INS_BIP32_IMPORT_SEED & 0xff, status = Constants.INS_GET_STATUS & 0xff;
        for(int failed : List.of(setup, verify, seed, status, -1)) {
            List<Integer> commands = new ArrayList<>();
            var transport = new SatochipCommandSet.Transport() {
                public APDUResponse send(APDUCommand cmd) {
                    int ins = cmd.getIns();
                    commands.add(ins);
                    if(ins == status && !commands.contains(seed)) {
                        return new APDUResponse(new byte[0], (byte)0x9c, (byte)4);
                    }
                    if(ins == failed && ins != status) {
                        return new APDUResponse(new byte[0], (byte)0x69, (byte)0x85);
                    }
                    byte[] data = new byte[12];
                    data[9] = (byte)(failed == status ? 0 : 1);
                    data[10] = 1;
                    return new APDUResponse(data, (byte)0x90, (byte)0);
                }
                public void disconnect() {}
            };
            var protocol = new SatochipCommandSet(transport) {
                @Override
                void verifyAuthenticity() {}
            };
            var card = new SatoCardApi(WalletModel.SATOCHIP, "123456", protocol);
            if(failed == -1) {
                card.initialize(0, new byte[32]);
                assertEquals(status, commands.getLast());
                assertTrue(card.isInitialized());
            } else {
                assertThrows(CardException.class, () -> card.initialize(0, new byte[32]));
                assertEquals(failed, commands.getLast());
            }
        }
    }

    private void keytool(String... args) throws Exception {
        List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "keytool").toString()));
        command.addAll(List.of(args));
        command.addAll(List.of("-keystore", "test.p12", "-storetype", "PKCS12", "-storepass", "fixture"));
        Process process = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue());
    }

    @Test
    void proofBindsTheCertifiedKeyAndTheHostChallenge() throws Exception {
        var provider = Drongo.getProvider();
        var generator = KeyPairGenerator.getInstance("EC", provider);
        generator.initialize(new ECGenParameterSpec("secp256k1"));
        var device = generator.generateKeyPair();
        byte[] hostNonce = new byte[32];
        Arrays.fill(hostNonce, (byte)1);
        byte[] deviceNonce = new byte[32];
        var signer = Signature.getInstance("SHA256withECDSA", provider);
        signer.initSign(device.getPrivate());
        signer.update("Challenge:".getBytes(StandardCharsets.US_ASCII));
        signer.update(deviceNonce);
        signer.update(hostNonce);
        byte[] signature = signer.sign();
        byte[] response = ByteBuffer.allocate(34 + signature.length).put(deviceNonce).putShort((short)signature.length).put(signature).array();

        SatochipAttestation.verifyProof(device.getPublic(), hostNonce, response);
        assertThrows(CardException.class, () -> SatochipAttestation.verifyProof(device.getPublic(), new byte[32], response));
        assertThrows(CardException.class, () -> SatochipAttestation.verifyProof(generator.generateKeyPair().getPublic(), hostNonce, response));
        assertThrows(CardException.class, () -> SatochipAttestation.verifyProof(device.getPublic(), hostNonce, Arrays.copyOf(response, 33)));
    }
}
