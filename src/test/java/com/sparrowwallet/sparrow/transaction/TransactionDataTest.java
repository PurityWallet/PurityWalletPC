package com.sparrowwallet.sparrow.transaction;

import com.sparrowwallet.drongo.protocol.Script;
import com.sparrowwallet.drongo.protocol.Sha256Hash;
import com.sparrowwallet.drongo.protocol.Transaction;
import com.sparrowwallet.drongo.wallet.BlockTransaction;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class TransactionDataTest {
    private static final Sha256Hash TXID = Sha256Hash.wrap("1111111111111111111111111111111111111111111111111111111111111111");
    private static final Sha256Hash BLOCK_HASH = Sha256Hash.wrap("2222222222222222222222222222222222222222222222222222222222222222");

    private static Transaction getTransaction() {
        Transaction transaction = new Transaction();
        transaction.addInput(BLOCK_HASH, 0, new Script(new byte[0]));
        transaction.addOutput(1000, new Script(new byte[] {0x51}));
        return transaction;
    }

    @Test
    public void viewedTransactionIsNotTheWalletCopy() {
        BlockTransaction blockTransaction = new BlockTransaction(TXID, 100, null, null, getTransaction());
        TransactionData txdata = new TransactionData("tx", blockTransaction);
        Assertions.assertNotSame(blockTransaction.getTransaction(), txdata.getTransaction());
        Assertions.assertEquals(blockTransaction.getTransaction().getTxId(), txdata.getTransaction().getTxId());

        txdata.getTransaction().setLocktime(500);
        Assertions.assertEquals(0, blockTransaction.getTransaction().getLocktime());
    }
}
