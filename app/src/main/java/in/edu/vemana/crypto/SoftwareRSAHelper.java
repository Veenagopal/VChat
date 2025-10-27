package in.edu.vemana.crypto;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

public class SoftwareRSAHelper {

    private static final String TAG = "SoftwareRSAHelper";
    private static final String PREFS_NAME = "software_rsa_keys";
    private static final int KEY_SIZE = 2048;

    private Context context;

    public SoftwareRSAHelper(Context context) {
        this.context = context;
    }
    // Add imports at top of file if not already present:
// import java.security.spec.MGF1ParameterSpec;
// import javax.crypto.Cipher;
// import javax.crypto.spec.OAEPParameterSpec;
// import javax.crypto.spec.PSource;

    public byte[] decryptVerbose(PrivateKey privateKey, byte[] ct) {
        final String TAG = "SoftwareRSAHelper";
        if (ct == null) {
            Log.e(TAG, "decryptVerbose: ciphertext is null");
            return null;
        }
        Log.d(TAG, "decryptVerbose: ciphertext length=" + ct.length);

        try {
            // Primary attempt: OAEP with SHA-256 (server uses this)
            try {
                Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
                OAEPParameterSpec spec = new OAEPParameterSpec(
                        "SHA-256",
                        "MGF1",
                        MGF1ParameterSpec.SHA256,
                        PSource.PSpecified.DEFAULT
                );
                cipher.init(Cipher.DECRYPT_MODE, privateKey, spec);
                byte[] plain = cipher.doFinal(ct);
                Log.d(TAG, "decryptVerbose: OAEP-SHA256 decrypt success, len=" + (plain==null?0:plain.length));
                return plain;
            } catch (javax.crypto.BadPaddingException e) {
                // Usually indicates ciphertext not intended for this key (or wrong padding)
                Log.w(TAG, "decryptVerbose: BadPaddingException (likely not my blob or wrong padding)", e);
                return null;
            } catch (Exception e) {
                // Some devices / providers might throw NoSuchAlgorithmException or other
                Log.w(TAG, "decryptVerbose: OAEP-SHA256 attempt failed, will try alternative (exception)", e);
                // fallthrough to alternative attempts
            }

            // Alternative attempt: try OAEP with default provider spec (less verbose)
            try {
                Cipher cipher2 = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
                cipher2.init(Cipher.DECRYPT_MODE, privateKey);
                byte[] plain2 = cipher2.doFinal(ct);
                Log.d(TAG, "decryptVerbose: OAEP-SHA1 decrypt success, len=" + (plain2==null?0:plain2.length));
                return plain2;
            } catch (javax.crypto.BadPaddingException e) {
                Log.w(TAG, "decryptVerbose: OAEP-SHA1 BadPaddingException", e);
                return null;
            } catch (Exception e) {
                Log.w(TAG, "decryptVerbose: OAEP-SHA1 attempt failed", e);
            }

            // Last resort: try PKCS#1 v1.5 (only for debugging; server uses OAEP - this will likely fail)
            try {
                Cipher cipher3 = Cipher.getInstance("RSA/ECB/PKCS1Padding");
                cipher3.init(Cipher.DECRYPT_MODE, privateKey);
                byte[] plain3 = cipher3.doFinal(ct);
                Log.d(TAG, "decryptVerbose: PKCS1 v1.5 decrypt success, len=" + (plain3==null?0:plain3.length));
                return plain3;
            } catch (javax.crypto.BadPaddingException e) {
                Log.w(TAG, "decryptVerbose: PKCS1 BadPaddingException", e);
                return null;
            } catch (Exception e) {
                Log.w(TAG, "decryptVerbose: PKCS1 attempt failed", e);
            }

            Log.e(TAG, "decryptVerbose: all decrypt attempts failed");
            return null;

        } catch (Throwable t) {
            Log.e(TAG, "decryptVerbose unexpected error", t);
            return null;
        }
    }

    // Generate new RSA key pair and store in SharedPreferences
    public void generateKeyPair() {
        try {
            KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
            kpg.initialize(KEY_SIZE);
            KeyPair kp = kpg.generateKeyPair();
            PublicKey publicKey = kp.getPublic();
            PrivateKey privateKey = kp.getPrivate();

            String pubB64 = Base64.encodeToString(publicKey.getEncoded(), Base64.NO_WRAP);
            String privB64 = Base64.encodeToString(privateKey.getEncoded(), Base64.NO_WRAP);

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString("public_key", pubB64)
                    .putString("private_key", privB64)
                    .apply();

            Log.d(TAG, "RSA key pair generated and stored.");
        } catch (Exception e) {
            Log.e(TAG, "Key generation failed", e);
        }
    }

    // Load the public key
    public PublicKey loadPublicKey() {
        try {
            String pubB64 = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("public_key", null);
            if (pubB64 == null) return null;

            byte[] pubBytes = Base64.decode(pubB64, Base64.NO_WRAP);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            return kf.generatePublic(new X509EncodedKeySpec(pubBytes));
        } catch (Exception e) {
            Log.e(TAG, "Load public key failed", e);
            return null;
        }
    }

    // Load the private key
    public PrivateKey loadPrivateKey() {
        try {
            String privB64 = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString("private_key", null);
            if (privB64 == null) return null;

            byte[] privBytes = Base64.decode(privB64, Base64.NO_WRAP);
            KeyFactory kf = KeyFactory.getInstance("RSA");
            return kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
        } catch (Exception e) {
            Log.e(TAG, "Load private key failed", e);
            return null;
        }
    }

    // Encrypt data using public key (OAEP SHA-256 / MGF1 SHA-256)
    public byte[] encrypt(PublicKey publicKey, byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            OAEPParameterSpec spec = new OAEPParameterSpec(
                    "SHA-256",
                    "MGF1",
                    MGF1ParameterSpec.SHA256,
                    PSource.PSpecified.DEFAULT
            );
            cipher.init(Cipher.ENCRYPT_MODE, publicKey, spec);
            return cipher.doFinal(data);
        } catch (Exception e) {
            Log.e(TAG, "RSA encryption failed", e);
            return null;
        }
    }

    // Decrypt data using private key (OAEP SHA-256 / MGF1 SHA-256)
//    public byte[] decrypt(PrivateKey privateKey, byte[] data) {
//        try {
//            Log.d(TAG, "===== RSA Decryption Started =====");
//
//            if (privateKey == null) {
//                Log.e(TAG, "PrivateKey is NULL. Cannot proceed with decryption.");
//                return null;
//            }
//
//            if (data == null || data.length == 0) {
//                Log.e(TAG, "Input encrypted data is NULL or empty.");
//                return null;
//            }
//
//            Log.d(TAG, "Encrypted data length: " + data.length);
//            Log.d(TAG, "Encrypted data (Base64): " + Base64.encodeToString(data, Base64.NO_WRAP));
//
//            // Cipher initialization
//            Cipher cipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
//            OAEPParameterSpec spec = new OAEPParameterSpec(
//                    "SHA-256",
//                    "MGF1",
//                    MGF1ParameterSpec.SHA256,
//                    PSource.PSpecified.DEFAULT
//            );
//            cipher.init(Cipher.DECRYPT_MODE, privateKey, spec);
//            Log.d(TAG, "Cipher initialized successfully for decryption.");
//            byte[] decrypted = null;
//            try {
//                // Actual decryption
//                decrypted = cipher.doFinal(data);
//            }catch (Exception e) {
//                e.printStackTrace();
//            }
//
//            Log.d(TAG, "RSA decryption successful.");
//            Log.d(TAG, "Decrypted data length: " + decrypted.length);
//            Log.d(TAG, "Decrypted data (UTF-8): " + new String(decrypted));
//            Log.d(TAG, "Decrypted data (Base64): " + Base64.encodeToString(decrypted, Base64.NO_WRAP));
//            Log.d(TAG, "===== RSA Decryption Finished =====");
//
//            return decrypted;
//
//        } catch (Exception e) {
//            Log.e(TAG, "RSA decryption failed: " + e.getClass().getName() + " - " + e.getMessage(), e);
//            return null;
//        }
//    }
    public byte[] decrypt(PrivateKey privateKey, byte[] ct) {
        if (ct == null || ct.length != 256) {
            Log.e("SoftwareRSAHelper", "Ciphertext length invalid: " + (ct == null ? -1 : ct.length));
            return null;
        }
        try {
            Cipher c = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
            OAEPParameterSpec spec = new OAEPParameterSpec(
                    "SHA-256", "MGF1",
                    MGF1ParameterSpec.SHA256,
                    PSource.PSpecified.DEFAULT);
            c.init(Cipher.DECRYPT_MODE, privateKey, spec);

            byte[] plain = c.doFinal(ct);
            if (plain == null) {
                Log.e("SoftwareRSAHelper", "RSA doFinal returned null");
                return null;
            }
            return plain;

        } catch (javax.crypto.BadPaddingException e) {
            // OAEP_DECODING_ERROR when blob isn't for this private key — not fatal.
            Log.w("SoftwareRSAHelper", "OAEP decoding failed (likely not my blob)");
            return null;
        } catch (Exception e) {
            Log.e("SoftwareRSAHelper", "RSA decryption failed", e);
            return null;
        }
    }

}
