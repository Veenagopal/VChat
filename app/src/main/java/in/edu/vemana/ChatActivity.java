package in.edu.vemana;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.StrictMode;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;


//import com.google.firebase.BuildConfig;
//import in.edu.vemana.BuildConfig;

import org.json.JSONObject;

import java.security.PrivateKey;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


import in.edu.vemana.crypto.CryptoHelper;
import in.edu.vemana.crypto.SoftwareRSAHelper;


public class ChatActivity extends AppCompatActivity {
    private String userPhone;   // chat partner (receiver)
    private String userName;
    private ChatAdapter chatAdapter;
    private List<Message> messageList;
    private String senderPhone; // me
    // ---- Add these ----
    private final ExecutorService io = Executors.newFixedThreadPool(2);      // DB, disk, OkHttp work
    private final ExecutorService cryptoExec = Executors.newSingleThreadExecutor(); // RSA/AES
    private Handler main;  // main thread handler
    private AppDatabase appDb; // cache DB once
    private Button buttonSend;
    // ... existing fields ...
    private static String normalizePhone(String raw) {
        if (raw == null) return "";
        // remove all non-digit characters (spaces, +, -, etc.)
        String digits = raw.replaceAll("\\D", "");
        // ensure we keep leading '91' if it exists, otherwise add it for 10-digit numbers
        if (digits.startsWith("91") && digits.length() == 12) {
            return digits;
        }
        if (digits.length() == 10) {
            return "91" + digits;
        }
        // fallback: return as-is
        return digits;
    }
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);

        // Cache once
        appDb = AppDatabase.getInstance(getApplicationContext());

        main = new Handler(Looper.getMainLooper());

        buttonSend = findViewById(R.id.buttonSend);
        senderPhone = Utility.getLoggedInUserPhoneNo(this);
        userPhone   = getIntent().getStringExtra("receiver_phone");
        userName    = getIntent().getStringExtra("receiver_name");
        senderPhone = senderPhone == null ? "" : senderPhone.replaceAll("\\D", "");
        if (senderPhone.length() == 10) senderPhone = "91" + senderPhone;
        userPhone = userPhone == null ? "" : userPhone.replaceAll("\\D", "");
        if (userPhone.length() == 10) userPhone = "91" + userPhone;

        WebSocketManager wsManager = WebSocketManager.getInstance();
        wsManager.init(getApplicationContext(), senderPhone);

        // Check decryptable key at launch (background)
        io.execute(() -> {
            byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
            boolean ok = (k != null && k.length == 32);
            showSendButton(ok, ok);
        });

        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList, senderPhone);

        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setAdapter(chatAdapter);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        loadChatHistory(); // call only once here; DON'T also call it in onStart

        EditText editTextMessage = findViewById(R.id.editTextMessage);
        buttonSend.setOnClickListener(v -> {
            String message = editTextMessage.getText().toString().trim();
            if (message.isEmpty()) return;

            buttonSend.setEnabled(false);

            io.execute(() -> {
                try {
                    SessionKeyDao dao = appDb.sessionKeyDao();

                    // 1) Load the key row (either order)
                    SessionKeyEntity sk = dao.getSessionKey(senderPhone, userPhone);
                    if (sk == null) {
                        main.post(() -> {
                            Toast.makeText(ChatActivity.this, "No session keys", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 2) Decrypt my AES session key (crypto on dedicated executor to avoid CPU spikes)
                    byte[] aesKeyBytes = getMySessionKeyOrNull(senderPhone, userPhone);
                    if (aesKeyBytes == null || aesKeyBytes.length != 32) {
                        main.post(() -> {
                            Toast.makeText(ChatActivity.this, "Session key decrypt failed", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 3) Encrypt
                    CryptoHelper.AESResult enc = CryptoHelper.encryptAES(aesKeyBytes, message);
                    if (enc == null) {
                        main.post(() -> {
                            Toast.makeText(ChatActivity.this, "Encryption failed", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 4) Build kpack
                    JSONObject kpack = new JSONObject();
                    kpack.put("phone1", sk.sender);
                    kpack.put("key1",   sk.senderKey);
                    kpack.put("phone2", sk.receiver);
                    kpack.put("key2",   sk.receiverKey);

                    // 5) Build payload and send
                    long ts = System.currentTimeMillis();
                    JSONObject payload = new JSONObject();
                    payload.put("to", userPhone);
                    payload.put("alg", "AES-GCM");
                    payload.put("iv", enc.ivB64);
                    payload.put("ct", enc.ctB64);
                    payload.put("kpack", kpack);
                    payload.put("timestamp", ts);

                    JSONObject outer = new JSONObject();
                    outer.put("type", "chat_message");
                    outer.put("payload", payload);

                    WebSocketManager mgr = WebSocketManager.getInstance();
                    if (mgr.isConnected()) {
                        mgr.sendChat(outer.toString());
                    } else {
                        main.post(() ->
                                Toast.makeText(ChatActivity.this, "Not connected", Toast.LENGTH_SHORT).show()
                        );
                    }

                    // 6) UI + DB persist (DB off main; UI on main)
                    main.post(() -> {
                        chatAdapter.addMessage(new Message(senderPhone, message, ts));
                        scrollToBottom();
                        editTextMessage.setText("");
                        buttonSend.setEnabled(true);
                    });
                    // DB insert in background
                    appDb.messageDao().insertMessage(new MessageEntity(senderPhone, userPhone, message, ts));

                } catch (Exception e) {
                    Log.e("ChatActivity", "send error", e);
                    main.post(() -> {
                        Toast.makeText(ChatActivity.this, "Send failed", Toast.LENGTH_SHORT).show();
                        buttonSend.setEnabled(true);
                    });
                }
            });
        });

        // (Optional) StrictMode in debug to catch accidental main-thread IO
        if (android.os.Debug.isDebuggerConnected()) {
            StrictMode.setThreadPolicy(
                    new StrictMode.ThreadPolicy.Builder()
                            .detectAll()
                            .penaltyLog()
                            .build()
            );
        }
    }

    // Keep RSA+Room strictly off main; uses cached DB
    private byte[] getMySessionKeyOrNull(String myPhone, String peerPhone) {
        try {
            SessionKeyDao dao = appDb.sessionKeyDao();
            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(this);
            PrivateKey priv = rsaHelper.loadPrivateKey();
            if (priv == null) return null;

            return SessionKeyReader.getMySessionKey(
                    dao, myPhone, peerPhone, priv, rsaHelper
            );
        } catch (Exception e) {
            Log.e("ChatActivity", "getMySessionKeyOrNull failed", e);
            return null;
        }
    }
    private void showSendButton(boolean visible, boolean enabled) {
        main.post(() -> {
            try {
                if (buttonSend == null) {
                    Log.e("SessionDebugUI", "showSendButton: buttonSend == null");
                    return;
                }

                // Force visible vs gone, enable, and bring to front
                buttonSend.setVisibility(visible ? View.VISIBLE : View.GONE);
                buttonSend.setEnabled(enabled);

                // Visual hardening — make sure it is on top, sized and obvious
                buttonSend.setAlpha(1.0f);
                buttonSend.setTranslationZ(100f); // bring above other views (API 21+)
                buttonSend.bringToFront();
                buttonSend.requestLayout();
                buttonSend.invalidate();

                // Make the button obviously visible for debugging (remove later)
                buttonSend.setBackgroundColor(0xFFFF00FF); // bright magenta - DEBUG ONLY

                // Post a small delayed log after layout to confirm state
                buttonSend.postDelayed(() -> {
                    android.graphics.Rect r = new android.graphics.Rect();
                    boolean globalVisible = buttonSend.getGlobalVisibleRect(r);
                    Log.d("SessionDebugUI", String.format(
                            "showSendButton after: vis=%d isShown=%b w=%d h=%d globalVisible=%b rect=%s",
                            buttonSend.getVisibility(), buttonSend.isShown(),
                            buttonSend.getWidth(), buttonSend.getHeight(), globalVisible, r.toShortString()
                    ));
                }, 120);
            } catch (Exception e) {
                Log.e("SessionDebugUI", "showSendButton exception", e);
            }
        });
    }

    // WebSocket listener: do work off main, UI with handler
    private final WebSocketManager.SocketEventListener socketListener = new WebSocketManager.SocketEventListener() {
        @Override public void onConnected() {
            main.post(() -> Toast.makeText(ChatActivity.this, "Connected", Toast.LENGTH_SHORT).show());
        }

        @Override public void onDisconnected(int code, String reason) { /* no-op */ }

        @Override public void onChatMessage(String fromPhone, String message, long timestamp) {
            // Minimal UI on main
            main.post(() -> {
                chatAdapter.addMessage(new Message(fromPhone, message, timestamp));
                scrollToBottom();
            });
            // Persist off main (reused executor)
            io.execute(() -> {
                boolean exists = appDb.messageDao().existsMessage(fromPhone, senderPhone, timestamp, message);
                if (!exists) {
                    appDb.messageDao().insertMessage(new MessageEntity(fromPhone, senderPhone, message, timestamp));
                }
            });
        }

   //     @Override
//        public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
//            Log.d("ChatActivity", "onSessionKey: phone1=" + phone1 + " phone2=" + phone2 +
//                    " key1_len=" + (key1==null?0:key1.length()) + " key2_len=" + (key2==null?0:key2.length()));
//
//            if ((phone1.equals(senderPhone) && phone2.equals(userPhone)) ||
//                    (phone2.equals(senderPhone) && phone1.equals(userPhone))) {
//                io.execute(() -> {
//                    SessionKeyDao dao = appDb.sessionKeyDao();
//                    boolean ok = SessionKeyStore.upsertOrdered(dao, phone1, key1, phone2, key2, timestamp);
//                    Log.d("SessionDebug", "upsertOrdered returned=" + ok);
//
//                    byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
//                    main.post(() -> buttonSend.setEnabled(k != null && k.length == 32));
//                });
//            }
//        }


        @Override
        public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
            Log.d("ChatActivity", "onSessionKey: phone1=" + phone1 + " phone2=" + phone2 +
                    " key1_len=" + (key1==null?0:key1.length()) + " key2_len=" + (key2==null?0:key2.length()));

            // Only handle keys that belong to this chat
            if (!((phone1.equals(senderPhone) && phone2.equals(userPhone)) ||
                    (phone2.equals(senderPhone) && phone1.equals(userPhone)))) {
                Log.d("SessionDebug", "session_key not for this chat; ignoring");
                return;
            }

            io.execute(() -> {
                try {
                    // 1) Normalize phones to canonical form (must match DB normalization)
                    String p1 = normalizePhone(phone1);
                    String p2 = normalizePhone(phone2);
                    Log.d("SessionDebug", "normalized phones: p1=" + p1 + " p2=" + p2);

                    // 2) Upsert canonical ordered row (this returns boolean in your store)
                    SessionKeyDao dao = appDb.sessionKeyDao();
                    boolean stored = SessionKeyStore.upsertOrdered(dao, p1, key1, p2, key2, timestamp);
                    Log.d("SessionDebug", "upsertOrdered returned=" + stored);

                    // 3) Read back the canonical row exactly how DAO will see it
                    String phoneA = p1.compareTo(p2) <= 0 ? p1 : p2;
                    String phoneB = p1.compareTo(p2) <= 0 ? p2 : p1;
                    SessionKeyEntity row = dao.getSessionKey(phoneA, phoneB);
                    if (row == null) {
                        Log.e("SessionDebug", "DB readback NULL for canonical pair: " + phoneA + " / " + phoneB);
                    } else {
                        Log.d("SessionDebug", "DB row after upsert: sender=" + row.sender + " receiver=" + row.receiver
                                + " sender_key_len=" + (row.senderKey==null?0:row.senderKey.length())
                                + " receiver_key_len=" + (row.receiverKey==null?0:row.receiverKey.length()));
                    }

                    // 4) Try the normal path: ask existing helper to decrypt (this reuses your code path)
                    byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
                    Log.d("SessionDebug", "getMySessionKeyOrNull returned len=" + (k==null?0:k.length));

                    // 5) If that failed, try an immediate direct decrypt attempt from the stored row (verbose)
                    if (k == null && row != null) {
                        // Determine which encrypted blob is for this device
                        String encB64ForMe = senderPhone.equals(row.sender) ? row.senderKey : row.receiverKey;
                        Log.d("SessionDebug", "encB64ForMe length=" + (encB64ForMe==null?0:encB64ForMe.length()));
                        if (encB64ForMe != null) {
                            try {
                                byte[] encBytes = android.util.Base64.decode(encB64ForMe, android.util.Base64.DEFAULT);
                                Log.d("SessionDebug", "encBytes length=" + encBytes.length);

                                SoftwareRSAHelper rsa = new SoftwareRSAHelper(getApplicationContext());
                                java.security.PrivateKey priv = rsa.loadPrivateKey();
                                if (priv == null) {
                                    Log.e("SessionDebug", "Private key missing on device");
                                } else {


                                    // Use verbose decrypt (try helper then fallback to Cipher) and log result
                                    byte[] plain = rsa.decryptVerbose(priv,encBytes); // add decryptVerbose to SoftwareRSAHelper (see note)
                                    if (plain == null) {
                                        // fallback: try decrypt with explicit Cipher call here (if decryptVerbose not available)
                                        try {
                                            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
                                            c.init(javax.crypto.Cipher.DECRYPT_MODE, priv);
                                            plain = c.doFinal(encBytes);
                                            Log.d("SessionDebug", "fallback Cipher decrypt result len=" + (plain==null?0:plain.length));
                                        } catch (Exception e) {
                                            Log.e("SessionDebug", "fallback Cipher decrypt failed", e);
                                        }
                                    } else {
                                        Log.d("SessionDebug", "rsa.decryptVerbose returned len=" + plain.length);
                                    }

                                    if (plain != null && plain.length == 32) {
                                        k = plain; // success
                                        Log.d("SessionDebug", "Direct decrypt succeeded (32 bytes)");
                                    } else {
                                        Log.e("SessionDebug", "Direct decrypt failed or wrong length: " + (plain==null?0:plain.length));
                                    }
                                }
                            } catch (IllegalArgumentException ex) {
                                Log.e("SessionDebug", "Base64 decode failed", ex);
                            }
                        } else {
                            Log.e("SessionDebug", "No encrypted blob available for this device in DB row");
                        }
                    }

                    // 6) Update UI on main thread: show + enable send button only if we have a valid 32-byte AES key
                    final byte[] finalK = k;
                    main.post(() -> {
                        if (finalK != null && finalK.length == 32) {
                            Log.d("SessionDebug", "Send button ready - calling showSendButton(true,true)");
                            showSendButton(true, true);
                        } else {
                            Log.d("SessionDebug", "No usable AES key - calling showSendButton(false,false)");
                            showSendButton(false, false);
                        }
                    });


                } catch (Exception ex) {
                    Log.e("SessionDebug", "onSessionKey handler error", ex);
                    main.post(() -> {
                        buttonSend.setEnabled(false);
                        buttonSend.setVisibility(View.GONE);
                    });
                }
            });
        }


        @Override public void onError(Throwable t) {
            main.post(() -> Toast.makeText(ChatActivity.this, "Socket error: " + t.getMessage(), Toast.LENGTH_SHORT).show());
        }
    };

    private void loadChatHistory() {
        io.execute(() -> {
            List<MessageEntity> messages = appDb.messageDao().getMessagesBetween(senderPhone, userPhone);
            List<Message> chatHistory = new ArrayList<>(messages.size());
            for (MessageEntity me : messages) {
                chatHistory.add(new Message(me.sender, me.message, me.timestamp));
            }
            main.post(() -> {
                messageList.clear();
                messageList.addAll(chatHistory);
                chatAdapter.notifyDataSetChanged();
                scrollToBottom();
            });
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        WebSocketManager mgr = WebSocketManager.getInstance();
        mgr.addListener(socketListener);
        if (!mgr.isConnected()) {
            mgr.connect(this, senderPhone);
        }
        // NOTE: removed extra loadChatHistory() here to avoid duplicate heavy work on resume
    }

    // Make scrolling safe and non-blocking
    private void scrollToBottom() {
        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        int count = chatAdapter.getItemCount();
        if (count <= 0) return;
        recyclerView.post(() -> recyclerView.scrollToPosition(count - 1)); // post to wait for layout pass
    }

    @Override
    protected void onStop() {
        super.onStop();
        WebSocketManager.getInstance().removeListener(socketListener);
    }
}
