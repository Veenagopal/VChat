package in.edu.vemana.crypto;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class CryptoHelper {

    private static final String TAG = "CryptoHelper";

    private static final int RSA_KEY_SIZE = 2048;
    private static final int AES_KEY_SIZE = 256; // bits
    private static final int GCM_IV_SIZE  = 12;  // bytes
    private static final int GCM_TAG_SIZE = 128; // bits

    private static KeyPair rsaKeyPair;

    // ====== RSA ======
    public static void generateRSAKeyPair() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(RSA_KEY_SIZE);
            rsaKeyPair = kpg.generateKeyPair();
            Log.d(TAG, "RSA keypair generated");
        } catch (Exception e) {
            Log.e(TAG, "RSA keypair generation failed", e);
        }
    }

    public static PublicKey getPublicKey() {
        return (rsaKeyPair != null) ? rsaKeyPair.getPublic() : null;
    }


    public static PrivateKey getPrivateKey() {
        return (rsaKeyPair != null) ? rsaKeyPair.getPrivate() : null;
    }


    // ====== AES ======
    public static byte[] generateAESKey() {
        try {
            KeyGenerator kg = KeyGenerator.getInstance("AES");
            kg.init(AES_KEY_SIZE);
            SecretKey key = kg.generateKey();
            return key.getEncoded();
        } catch (Exception e) {
            Log.e(TAG, "AES key generation failed", e);
            return null;
        }
    }

    public static class AESResult {
        public String ivB64;
        public String ctB64;
    }

    public static AESResult encryptAES(byte[] aesKey, String plaintext) {
        try {
            byte[] iv = new byte[GCM_IV_SIZE];
            new SecureRandom().nextBytes(iv);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(GCM_TAG_SIZE, iv));

            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            AESResult res = new AESResult();
            res.ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP);
            res.ctB64 = Base64.encodeToString(ct, Base64.NO_WRAP);
            return res;
        } catch (Exception e) {
            Log.e(TAG, "AES encryption failed", e);
            return null;
        }
    }

    public static String decryptAES(byte[] aesKey, String ivB64, String ctB64) {
        try {
            byte[] iv = Base64.decode(ivB64, Base64.NO_WRAP);
            byte[] ct = Base64.decode(ctB64, Base64.NO_WRAP);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"),
                    new GCMParameterSpec(GCM_TAG_SIZE, iv));

            byte[] pt = cipher.doFinal(ct);
            return new String(pt, StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.e(TAG, "AES decryption failed", e);
            return null;
        }
    }
}