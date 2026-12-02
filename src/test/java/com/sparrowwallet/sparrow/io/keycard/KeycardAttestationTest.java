package com.sparrowwallet.sparrow.io.keycard;

import com.sparrowwallet.drongo.Utils;
import com.sparrowwallet.drongo.crypto.ECKey;
import com.sparrowwallet.drongo.protocol.Sha256Hash;
import com.sparrowwallet.drongo.wallet.WalletModel;
import org.junit.jupiter.api.Test;

import javax.smartcardio.CardException;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KeycardAttestationTest {
    @Test
    void unsupportedIdentityStopsInitializationBeforePinOrSeedCommands() throws Exception {
        List<Integer> commands = new ArrayList<>();
        List<byte[]> challenges = new ArrayList<>();
        CardChannel channel = new CardChannel() {
            public APDUResponse send(APDUCommand cmd) {
                commands.add(cmd.getIns());
                if(cmd.getIns() == 0xa4) return new APDUResponse(new byte[]{(byte)0x80, 0, (byte)0x90, 0});
                if(cmd.getIns() == 0x14) challenges.add(cmd.getData().clone());
                return new APDUResponse(new byte[]{0x6d, 0});
            }
            public boolean isConnected() { return true; }
            public void disconnect() {}
        };
        KeycardApi card = new KeycardApi(WalletModel.KEYCARD, "123456", channel);
        assertThrows(CardException.class, () -> card.initialize(0, new byte[64]));
        assertThrows(CardException.class, () -> card.initialize(0, new byte[64]));
        assertEquals(List.of(0xa4, 0x14, 0x14), commands);
        assertEquals(32, challenges.getFirst().length);
        assertFalse(Arrays.equals(challenges.getFirst(), challenges.getLast()));
    }

    @Test
    void identityRequiresBothTheTrustedIssuerAndTheFreshChallenge() throws Exception {
        ECKey issuer = new ECKey();
        ECKey card = new ECKey();
        byte[] challenge = Sha256Hash.hash(new byte[]{1});
        byte[] publicKey = card.getPubKey();
        var hash = Sha256Hash.of(publicKey);
        var certificateSignature = issuer.signEcdsa(hash);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(0x8a);
        body.write(98);
        body.write(publicKey);
        body.write(Utils.bigIntegerToBytes(certificateSignature.r, 32));
        body.write(Utils.bigIntegerToBytes(certificateSignature.s, 32));
        body.write(issuer.findRecoveryId(hash, certificateSignature));
        body.write(card.signEcdsa(Sha256Hash.wrap(challenge)).encodeToDER());
        ByteArrayOutputStream response = new ByteArrayOutputStream();
        response.write(0xa0);
        TinyBERTLV.writeNum(response, body.size());
        body.writeTo(response);
        byte[] proof = response.toByteArray();

        KeycardCommandSet.verifyIdentity(challenge, proof, issuer.getPubKey());
        assertThrows(CardException.class, () -> KeycardCommandSet.verifyIdentity(new byte[32], proof, issuer.getPubKey()));
        assertThrows(CardException.class, () -> KeycardCommandSet.verifyIdentity(challenge, proof, card.getPubKey()));
        assertThrows(CardException.class, () -> KeycardCommandSet.verifyIdentity(challenge, Arrays.copyOf(proof, proof.length - 1), issuer.getPubKey()));
    }
}
