package in.edu.vemana;

import android.app.ProgressDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Base64;
import android.util.Log;
import android.widget.*;
import android.content.Intent;
import com.google.android.material.appbar.MaterialToolbar;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;
import com.google.firebase.FirebaseException;
import com.google.firebase.auth.*;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;
import java.security.KeyStore;
import java.security.PublicKey;

import in.edu.vemana.crypto.CryptoHelper;
import in.edu.vemana.crypto.SoftwareRSAHelper;

public class PhoneAuthActivity extends AppCompatActivity {

    EditText phoneInput, otpInput, editTextName;
    Button sendOtpBtn, verifyOtpBtn;
    String verificationId;
    ProgressDialog dialog;

    private static final boolean SKIP_OTP = true; // true for development, false for production

    FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_phone_auth);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        String pno = Utility.getLoggedInUserPhoneNo(this);
        if(pno !=null ) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
        }

        editTextName = findViewById(R.id.editTextName);
        phoneInput = findViewById(R.id.phone_input);
        otpInput = findViewById(R.id.otp_input);
        sendOtpBtn = findViewById(R.id.send_otp_btn);
        verifyOtpBtn = findViewById(R.id.verify_otp_btn);
        dialog = new ProgressDialog(this);
        dialog.setCancelable(false);

        sendOtpBtn.setOnClickListener(v -> {
            String phone = phoneInput.getText().toString().trim();
            if (phone.length() != 10) {
                Toast.makeText(this, "Enter valid 10-digit number", Toast.LENGTH_SHORT).show();
                return;
            }
            String fullPhone = "+91" + phone;
            String phoneWithoutPlus = "91" + phone;
            if (SKIP_OTP) {
                registerToBackend(phoneWithoutPlus);
            } else {
                phoneInput.setEnabled(false);
                sendOtp(fullPhone);
            }
        });

        verifyOtpBtn.setOnClickListener(v -> {
            if (SKIP_OTP) {
                Toast.makeText(this, "OTP skipped in dev mode", Toast.LENGTH_SHORT).show();
            } else {
                String otp = otpInput.getText().toString().trim();
                if (otp.length() != 6) {
                    Toast.makeText(this, "Enter 6-digit OTP", Toast.LENGTH_SHORT).show();
                    return;
                }
                verifyOtp(otp);
            }
        });
    }

    private void sendOtp(String phone) {
        dialog.setMessage("Sending OTP...");
        dialog.show();

        PhoneAuthOptions options = PhoneAuthOptions.newBuilder(mAuth)
                .setPhoneNumber(phone)
                .setTimeout(60L, TimeUnit.SECONDS)
                .setActivity(this)
                .setCallbacks(callbacks)
                .build();

        PhoneAuthProvider.verifyPhoneNumber(options);
    }

    private final PhoneAuthProvider.OnVerificationStateChangedCallbacks callbacks =
            new PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
                @Override
                public void onVerificationCompleted(@NonNull PhoneAuthCredential credential) {
                    String code = credential.getSmsCode();
                    if (code != null) {
                        otpInput.setText(code);
                        verifyOtp(code);
                    }
                }

                @Override
                public void onVerificationFailed(@NonNull FirebaseException e) {
                    dialog.dismiss();
                    Toast.makeText(PhoneAuthActivity.this, "Verification failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }

                @Override
                public void onCodeSent(@NonNull String verificationId_, @NonNull PhoneAuthProvider.ForceResendingToken token) {
                    dialog.dismiss();
                    verificationId = verificationId_;
                    Toast.makeText(PhoneAuthActivity.this, "OTP sent", Toast.LENGTH_SHORT).show();
                }
            };

    private void verifyOtp(String otp) {
        if (verificationId == null) return;

        dialog.setMessage("Verifying...");
        dialog.show();
        Log.d("LoggedInPhone", "Before Verification");

        PhoneAuthCredential credential = PhoneAuthProvider.getCredential(verificationId, otp);

        mAuth.signInWithCredential(credential)
                .addOnCompleteListener(task -> {
                    dialog.dismiss();
                    if (task.isSuccessful()) {
                        String phone = mAuth.getCurrentUser().getPhoneNumber();

                        Toast.makeText(this, "Verified: " + phone, Toast.LENGTH_SHORT).show();
                        if(phone.startsWith("+")) {
                            phone = phone.substring(1);
                        }
                        registerToBackend(phone);
                    } else {
                        Toast.makeText(this, "Invalid OTP", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void registerToBackend(String phone) {
        RequestQueue queue = Volley.newRequestQueue(this);
        String url = getString(R.string.base_url)+"register-user";

        JSONObject data = new JSONObject();
        try {
            data.put("phone", phone);
            data.put("name", editTextName.getText().toString().trim());

//            // ✅ Use CryptoHelper instead of AESGCM
//            CryptoHelper.generateRSAKeyPair(); // generate if not exists
//            PublicKey pubKey = CryptoHelper.getPublicKey();
//            if(pubKey != null) {
//                String base64PublicKey = Base64.encodeToString(pubKey.getEncoded(), Base64.NO_WRAP);
//                data.put("publickey", base64PublicKey);
//            }

            // Initialize SoftwareRSAHelper
            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(PhoneAuthActivity.this);

// Generate key pair if not exists
            if (rsaHelper.loadPrivateKey() == null || rsaHelper.loadPublicKey() == null) {
                rsaHelper.generateKeyPair();
            }

// Load public key
            PublicKey pubKey = rsaHelper.loadPublicKey();
            if (pubKey != null) {
                String base64PublicKey = Base64.encodeToString(pubKey.getEncoded(), Base64.NO_WRAP);
                data.put("publickey", base64PublicKey); // send to server
            }

        } catch (Exception e) {
            e.printStackTrace();
        }

        JsonObjectRequest request = new JsonObjectRequest(Request.Method.POST, url, data,
                response -> {
                    try {
                        String status = response.getString("type");
                        if (status.equals("registered") || status.equals("exists")) {
                            SharedPreferences prefs = getSharedPreferences("USER", MODE_PRIVATE);


                            prefs.edit().putString("phone", phone).apply();
                            startActivity(new Intent(this, HomeActivity.class));
                            finish();
                        } else {
                            Toast.makeText(this, "Server error", Toast.LENGTH_SHORT).show();
                        }
                    } catch (Exception e) {
                        Toast.makeText(this, "Parse error", Toast.LENGTH_SHORT).show();
                    }
                },
                error -> Toast.makeText(this, "Request error: " + error.getMessage(), Toast.LENGTH_SHORT).show()
        );

        queue.add(request);
    }
}
