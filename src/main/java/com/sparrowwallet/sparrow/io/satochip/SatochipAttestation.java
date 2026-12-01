package com.sparrowwallet.sparrow.io.satochip;

import com.sparrowwallet.drongo.Drongo;

import javax.smartcardio.CardException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

import static com.sparrowwallet.sparrow.io.satochip.Constants.*;

final class SatochipAttestation {
    private static final Provider PROVIDER = Drongo.getProvider();
    // Production Satochip issuer from Toporin/pysatochip, revision 0b95382e, pysatochip/cert/subca-satochip.cert.
    private static final String ISSUER = "production-subca.pem";

    static void verify(Function<APDUCommand, APDUResponse> transmit) throws CardException {
        try(InputStream issuerStream = SatochipAttestation.class.getResourceAsStream(ISSUER)) {
            if(issuerStream == null) {
                throw new CardException("Missing Satochip manufacturer certificate.");
            }
            CertificateFactory factory = CertificateFactory.getInstance("X.509", PROVIDER);
            verify(transmit, (X509Certificate)factory.generateCertificate(issuerStream));
        } catch(CertificateException | IOException e) {
            throw new CardException("Could not read Satochip manufacturer certificate.", e);
        }
    }

    static void verify(Function<APDUCommand, APDUResponse> transmit, X509Certificate issuer) throws CardException {
        APDUResponse size = transmit.apply(new APDUCommand(0xB0, INS_EXPORT_PKI_CERTIFICATE, 0, 1, new byte[0]));
        if(size.getSw() != APDUResponse.SW_OK || size.getData().length != 2) {
            throw new CardException("Satochip did not provide its device certificate. Initialization stopped.");
        }
        int length = Short.toUnsignedInt(ByteBuffer.wrap(size.getData()).getShort());
        byte[] encoded = new byte[length];
        for(int offset = 0; offset < length; ) {
            int count = Math.min(128, length - offset);
            byte[] range = ByteBuffer.allocate(4).putShort((short)offset).putShort((short)count).array();
            APDUResponse part = transmit.apply(new APDUCommand(0xB0, INS_EXPORT_PKI_CERTIFICATE, 0, 2, range));
            if(part.getSw() != APDUResponse.SW_OK || part.getData().length != count) {
                throw new CardException("Incomplete Satochip device certificate.");
            }
            System.arraycopy(part.getData(), 0, encoded, offset, count);
            offset += count;
        }

        PublicKey identity;
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509", PROVIDER);
            X509Certificate device = (X509Certificate)factory.generateCertificate(new ByteArrayInputStream(encoded));
            issuer.checkValidity();
            boolean[] usage = device.getKeyUsage();
            if(device.getBasicConstraints() >= 0 || (usage != null && !usage[0])) {
                throw new CardException("Invalid Satochip device identity certificate.");
            }
            var parameters = new PKIXParameters(Set.of(new TrustAnchor(issuer, null)));
            parameters.setRevocationEnabled(false);
            CertPathValidator.getInstance("PKIX", PROVIDER).validate(factory.generateCertPath(List.of(device)), parameters);
            identity = device.getPublicKey();
        } catch(GeneralSecurityException e) {
            throw new CardException("Satochip manufacturer certificate verification failed.", e);
        }

        byte[] challenge = new byte[32];
        new SecureRandom().nextBytes(challenge);
        APDUResponse response = transmit.apply(new APDUCommand(0xB0, INS_CHALLENGE_RESPONSE_PKI, 0, 0, challenge));
        if(response.getSw() != APDUResponse.SW_OK) {
            throw new CardException("Satochip did not answer the identity challenge.");
        }
        verifyProof(identity, challenge, response.getData());
    }

    static void verifyProof(PublicKey identity, byte[] challenge, byte[] response) throws CardException {
        if(response.length <= 34 || Short.toUnsignedInt(ByteBuffer.wrap(response).getShort(32)) != response.length - 34) {
            throw new CardException("Invalid Satochip identity response.");
        }
        try {
            Signature signature = Signature.getInstance("SHA256withECDSA", PROVIDER);
            signature.initVerify(identity);
            signature.update("Challenge:".getBytes(StandardCharsets.US_ASCII));
            signature.update(response, 0, 32);
            signature.update(challenge);
            if(!signature.verify(response, 34, response.length - 34)) {
                throw new CardException("Satochip identity signature did not match.");
            }
        } catch(GeneralSecurityException e) {
            throw new CardException("Could not verify Satochip identity signature.", e);
        }
    }
}
