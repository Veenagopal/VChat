package in.edu.vemana;

import android.util.Base64;
import android.util.Log;

public final class SessionKeyStore {

    private SessionKeyStore() {}

    public static boolean upsertOrdered(SessionKeyDao dao,
                                        String phone1Raw, String keyForPhone1B64,
                                        String phone2Raw, String keyForPhone2B64,
                                        long timestamp) {
        final String TAG = "SessionKeyStore";

        try {
            // 0) Normalize phone inputs (digits-only; add 91 for 10-digit numbers)
            String p1 = normalizePhone(phone1Raw);
            String p2 = normalizePhone(phone2Raw);
            if (p1.isEmpty() || p2.isEmpty()) {
                Log.e(TAG, "upsertOrdered: invalid phone normalization p1=" + phone1Raw + " p2=" + phone2Raw);
                return false;
            }

            // 1) sort deterministically
            boolean aFirst = p1.compareTo(p2) <= 0;
            String sender = aFirst ? p1 : p2;
            String senderKeyB64 = aFirst ? keyForPhone1B64 : keyForPhone2B64;
            String receiver = aFirst ? p2 : p1;
            String receiverKeyB64 = aFirst ? keyForPhone2B64 : keyForPhone1B64;

            // 2) sanity-check base64 and lengths (tolerant: require >= expectedMinBytes)
            byte[] sBytes;
            byte[] rBytes;
            try {
                sBytes = android.util.Base64.decode(senderKeyB64, android.util.Base64.DEFAULT);
                rBytes = android.util.Base64.decode(receiverKeyB64, android.util.Base64.DEFAULT);
            } catch (IllegalArgumentException ex) {
                Log.e(TAG, "Reject insert: invalid Base64", ex);
                return false;
            }
            // expected RSA-2048 ciphertext length = 256 bytes; allow >= 128 to be tolerant
            final int EXPECTED_RSA_2048 = 256;
            if (sBytes.length < 128 || rBytes.length < 128) {
                Log.e(TAG, "Reject insert: RSA ciphertext too small s=" + sBytes.length + " r=" + rBytes.length);
                return false;
            }
            // optional stricter check if you know server uses 2048-bit:
            if (sBytes.length != EXPECTED_RSA_2048 || rBytes.length != EXPECTED_RSA_2048) {
                Log.w(TAG, "RSA ciphertext length not 256. s=" + sBytes.length + " r=" + rBytes.length + " (ok if you use non-2048 keys)");
                // continue, but warn

            }

            // 3) perform delete+insert in a transaction (DAO should mark this @Transaction)
            try {
                // Prefer an upsert or REPLACE if your DAO supports it. Fallback to delete+insert:
                dao.deletePairSymmetric(sender, receiver); // ensure this method exists and normalizes inside if needed
                SessionKeyEntity e = new SessionKeyEntity(sender, senderKeyB64, receiver, receiverKeyB64, timestamp);
                dao.insert(e);
            } catch (Exception dbEx) {
                Log.e(TAG, "DB error during upsertOrdered", dbEx);
                return false;
            }

            Log.d(TAG, "upsertOrdered: stored session for " + sender + " <-> " + receiver);
            return true;

        } catch (Exception e) {
            Log.e("SessionKeyStore", "upsertOrdered unexpected error", e);
            return false;
        }
    }

    // Helper normalization (same rules as server)
    private static String normalizePhone(String phoneRaw) {
        if (phoneRaw == null) return "";
        String digits = phoneRaw.replaceAll("\\D+", "");
        if (digits.length() == 11 && digits.startsWith("0")) {
            digits = digits.substring(1);
        }
        if (digits.length() == 10) {
            digits = "91" + digits;
        }
        return digits;
    }

}
