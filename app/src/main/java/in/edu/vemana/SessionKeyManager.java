package in.edu.vemana;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import java.security.PrivateKey;


import in.edu.vemana.crypto.SoftwareRSAHelper;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

public class SessionKeyManager {





public static SecretKey getSessionKeyFromDb(Context context, String myPhone, String otherPhone) {
        AppDatabase db = AppDatabase.getInstance(context);
        SessionKeyEntity entity = db.sessionKeyDao().getSessionKey(myPhone, otherPhone);

        if (entity == null) return null;

        try {
            // pick the encrypted key for this user
            String myKeyEncB64;
            String myKeyEncB641;
            if (myPhone.equals(entity.sender)) {
                myKeyEncB64 = entity.senderKey;
                myKeyEncB641 = entity.receiverKey;
            } else if (myPhone.equals(entity.receiver)) {
                myKeyEncB64 = entity.receiverKey;
                myKeyEncB641 = entity.senderKey;
            } else {
                return null; // not part of this session
            }

            // decode base64
            byte[] encryptedKey = Base64.decode(myKeyEncB64, Base64.NO_WRAP);
            byte[] encryptedKey1 = Base64.decode(myKeyEncB641, Base64.NO_WRAP);


            // load RSA private key
            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(context);
            PrivateKey privateKey = rsaHelper.loadPrivateKey();
            if (privateKey == null) {
                Log.e("SessionKey", "Private key not found");
                return null;
            }

            // decrypt AES key
            byte[] decryptedKey = rsaHelper.decrypt(privateKey, encryptedKey);
            if (decryptedKey == null) {
                Log.e("SessionKey", "RSA decryption failed");
                return null;
            }

            // return SecretKey for AES
            return new SecretKeySpec(decryptedKey, "AES");

        } catch (Exception e) {
            //e.printStackTrace();
            Log.d("Error",e.toString());
            return null;
        }
    }
    public static byte[] decryptSessionKey(
            Context context,
            String currentUserPhone,
            String phone1,
            String key1,
            String phone2,
            String key2) {

        try {
            // Initialize helper
            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(context);
            Log.d("currentUserPhone",currentUserPhone);
            Log.d("phone1",phone1);
            Log.d("key1",key1);
            Log.d("phone2",phone2);
            Log.d("key2",key2);

            // Load or generate private key
            PrivateKey privateKey = rsaHelper.loadPrivateKey();
            if (privateKey == null) {
                Log.e("SessionKeyUtils", "Private key not found, generating new key pair");
                rsaHelper.generateKeyPair();
                privateKey = rsaHelper.loadPrivateKey();
                if (privateKey == null) {
                    Log.e("SessionKeyUtils", "Failed to generate/load private key");
                    return null;
                }
            }

            // Decide which key belongs to current user
            String encryptedKeyB64;
            String encryptedKeyB641;

            if (phone1.equals(currentUserPhone)) {
                encryptedKeyB64 = key1;
                encryptedKeyB641 = key2;
                Log.d("SessionKeyUtils", "Decrypting key for user: " + phone1);
            } else if (phone2.equals(currentUserPhone)) {
                encryptedKeyB64 = key2;
                encryptedKeyB641 = key1;
                Log.d("SessionKeyUtils", "Decrypting key for user: " + phone2);
            } else {
                Log.e("SessionKeyUtils", "Session key not intended for this user");
                return null;
            }

            // Decode + decrypt
            byte[] encryptedBytes = Base64.decode(encryptedKeyB64, Base64.NO_WRAP);
            byte[] encryptedBytes1 = Base64.decode(encryptedKeyB641, Base64.NO_WRAP);

            byte[] decryptedBytes = rsaHelper.decrypt(privateKey, encryptedBytes);

            if (decryptedBytes == null) {
                Log.e("SessionKeyUtils", "Failed to decrypt session key");
                return null;
            }

            Log.d("SessionKeyUtils", "Decrypted session key length: " + decryptedBytes.length);

            // ✅ Return raw byte array (not Base64 string)
            return decryptedBytes;

        } catch (Exception e) {
            Log.e("SessionKeyUtils", "Exception during decryption", e);
            return null;
        }
    }
}

