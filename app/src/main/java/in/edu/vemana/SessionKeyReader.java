package in.edu.vemana;

import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import java.security.PrivateKey;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import in.edu.vemana.crypto.SoftwareRSAHelper;

public final class SessionKeyReader {

    private static final String TAG = "SessionKeyReader";
    private static final Executor IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private SessionKeyReader() { }

    public interface Callback {
        /** Runs on the MAIN thread. `key` is null if not found or on error. */
        void onResult(byte[] key);
    }

    /**
     * Do NOT call the old synchronous method on the main thread.
     * Use this async method instead.
     */
    public static void getMySessionKeyAsync(SessionKeyDao dao,
                                            String myPhone,
                                            String peerPhone,
                                            PrivateKey privateKey,
                                            SoftwareRSAHelper rsaHelper,
                                            Callback cb) {
        IO.execute(() -> {
            byte[] result = null;
            try {
                // 1) DB on background
                SessionKeyEntity row = dao.getSessionKey(myPhone, peerPhone);
                if (row == null) {
                    Log.e(TAG, "No session key for " + myPhone + " vs " + peerPhone);
                } else {
                    // 2) Pick my blob
                    String myB64 = myPhone.equals(row.sender) ? row.senderKey : row.receiverKey;
                    if (myB64 == null) {
                        Log.e(TAG, "Key blob is null for " + myPhone + " vs " + peerPhone);
                    } else {
                        // 3) Decode + sanity
                        //byte[] ct = Base64.decode(myB64, Base64.DEFAULT);
                        byte[] ct = Base64.decode(myB64, Base64.NO_WRAP);
                        if (ct == null || ct.length == 0) {
                            Log.e(TAG, "Decoded ciphertext is empty");
                        } else if (ct.length != 256) {
                            // For a 2048-bit RSA modulus, ciphertext should be 256 bytes.
                            Log.e(TAG, "Bad RSA ciphertext length: " + ct.length);
                        } else {
                            // 4) Decrypt (still on background)
                            result = rsaHelper.decrypt(privateKey, ct);
                        }
                    }
                }
            } catch (Exception e) {
                Log.e(TAG, "getMySessionKeyAsync failed", e);
            }

            // 5) Post result back to MAIN thread
            byte[] finalResult = result;
            MAIN.post(() -> cb.onResult(finalResult));
        });
    }
    // Sync wrapper — MUST be called off the main thread
    public static byte[] getMySessionKey(SessionKeyDao dao,
                                         String myPhone,
                                         String peerPhone,
                                         PrivateKey privateKey,
                                         SoftwareRSAHelper rsaHelper) throws Exception {

        // 1) Read row from Room (not on main thread)
        SessionKeyEntity row = dao.getSessionKey(myPhone, peerPhone);
        if (row == null) {
            Log.e(TAG, "No session key for " + myPhone + " vs " + peerPhone);
            return null;
        }

        // 2) Choose my encrypted blob
        String myB64 = myPhone.equals(row.sender) ? row.senderKey : row.receiverKey;
        if (myB64 == null) {
            Log.e(TAG, "Key blob is null for " + myPhone + " vs " + peerPhone);
            return null;
        }

        // 3) Decode + sanity check (2048-bit RSA -> 256 bytes)
        //byte[] ct = Base64.decode(myB64, Base64.DEFAULT);
        byte[] ct = Base64.decode(myB64, Base64.NO_WRAP);

        if (ct == null || ct.length != 256) {
            Log.e(TAG, "Bad RSA ciphertext length: " + (ct == null ? -1 : ct.length));
            return null;
        }

        // 4) Decrypt (still off main thread)
        return rsaHelper.decrypt(privateKey, ct);
    }

}
