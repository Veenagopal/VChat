// SessionKeyMaintenance.java
package in.edu.vemana;

import android.util.Base64;
import android.util.Log;

import java.security.PrivateKey;
import java.util.List;

public final class SessionKeyMaintenance {
    private SessionKeyMaintenance(){}

    /** Reorders any (sender,receiver) to (min, max) while keeping each key with its owner. */
    public static void normalizePairOrder(SessionKeyDao dao) {
        List<SessionKeyEntity> rows = dao.getAll();
        for (SessionKeyEntity r : rows) {
            if (r.sender == null || r.receiver == null) continue;
            if (r.sender.compareTo(r.receiver) <= 0) continue; // already ordered

            // Delete reversed row and reinsert in ordered form, keeping keys with owners
            dao.delete(r.sender, r.receiver);
            SessionKeyStore.upsertOrdered(dao,
                    r.sender,   r.senderKey,    // key for sender
                    r.receiver, r.receiverKey,  // key for receiver
                    r.timestamp);
        }
    }
    /** Detects rows where my/peer blobs are swapped and fixes them (for this device only). */
    public static void fixSwappedKeysForUser(SessionKeyDao dao,
                                             String myPhone,
                                             PrivateKey myPrivateKey,
                                             in.edu.vemana.crypto.SoftwareRSAHelper rsaHelper) {
        List<SessionKeyEntity> rows = dao.getAllForUser(myPhone);
        for (SessionKeyEntity r : rows) {
            try {
                // Which blob is supposed to be mine?
                boolean iAmSender = myPhone.equals(r.sender);
                String myB64      = iAmSender ? r.senderKey   : r.receiverKey;
                String peerB64    = iAmSender ? r.receiverKey : r.senderKey;

                byte[] myCt   = Base64.decode(myB64,   Base64.DEFAULT);
                byte[] peerCt = Base64.decode(peerB64, Base64.DEFAULT);
                if (myCt.length != 256 || peerCt.length != 256) {
                    Log.w("KeyFix", "Skipping row id=" + r.id + " due to bad sizes");
                    continue;
                }

                // Try decrypting "my" blob
                boolean myOK = true;
                try {
                    rsaHelper.decrypt(myPrivateKey, myCt);
                } catch (Exception e) {
                    myOK = false;
                }
                if (myOK) continue; // good row

                // Try decrypting the peer blob with MY key (shouldn't work unless swapped)
                boolean peerDecryptsWithMe = false;
                try {
                    rsaHelper.decrypt(myPrivateKey, peerCt);
                    peerDecryptsWithMe = true;
                } catch (Exception ignore) {}

                if (peerDecryptsWithMe) {
                    // Columns are swapped: swap keys in DB
                    String newSenderKey   = iAmSender ? peerB64 : myB64;
                    String newReceiverKey = iAmSender ? myB64  : peerB64;
                    dao.updateKeys(r.id, newSenderKey, newReceiverKey);
                    Log.i("KeyFix", "Swapped ciphertexts for row id=" + r.id);
                } else {
                    Log.w("KeyFix", "Neither blob decrypts with my key for row id=" + r.id);
                }
            } catch (Exception ex) {
                Log.e("KeyFix", "Error checking row id=" + r.id, ex);
            }
        }
    }
}

