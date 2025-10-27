package in.edu.vemana;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.security.PrivateKey;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


import in.edu.vemana.crypto.CryptoHelper;
import in.edu.vemana.crypto.SoftwareRSAHelper;

public class ChatActivity1 extends AppCompatActivity {
    private final ExecutorService io = Executors.newFixedThreadPool(2);      // DB, disk, OkHttp work
    private final ExecutorService cryptoExec = Executors.newSingleThreadExecutor(); // RSA/AES
    private Handler main;  // main thread handler
    private AppDatabase appDb; // cache DB once

    private EditText editTextMessage;
    private Button buttonSend;

    private String userPhone;   // chat partner (receiver)
    private String userName;
    private ChatAdapter chatAdapter;
    private List<Message> messageList;
    private String senderPhone; // me
    private byte[] getMySessionKeyOrNull(String myPhone, String peerPhone) {
        try {
            AppDatabase db = AppDatabase.getInstance(this);
            SessionKeyDao dao = db.sessionKeyDao();

            // RSA helper + private key
            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(this);
            PrivateKey priv = rsaHelper.loadPrivateKey();
            if (priv == null) return null;

            // Decrypt ONLY my blob from Room (no fallback)
            return SessionKeyReader.getMySessionKey(
                    dao,
                    myPhone,   // me
                    peerPhone, // peer
                    priv,
                    rsaHelper
            );
        } catch (Exception e) {
            android.util.Log.e("ChatActivity", "getMySessionKeyOrNull failed", e);
            return null;
        }
    }

    private final WebSocketManager.SocketEventListener socketListener = new WebSocketManager.SocketEventListener() {
        @Override
        public void onConnected() {
            runOnUiThread(() -> Toast.makeText(ChatActivity1.this, "Connected", Toast.LENGTH_SHORT).show());
        }

        @Override
        public void onDisconnected(int code, String reason) { /* no-op */ }

        @Override
        public void onChatMessage(String fromPhone, String message, long timestamp) {
            runOnUiThread(() -> {
                chatAdapter.addMessage(new Message(fromPhone, message, timestamp));
                scrollToBottom();
            });

            // Save locally
            new Thread(() -> {
                AppDatabase db = AppDatabase.getInstance(ChatActivity1.this);
                Log.d("DB insertion",message);
                Log.d("fromPhone",fromPhone);
                Log.d("senderPhone",senderPhone);

                boolean exists = db.messageDao().existsMessage(fromPhone, senderPhone, timestamp, message);
                if (!exists) {
                    db.messageDao().insertMessage(new MessageEntity(fromPhone, senderPhone, message, timestamp));
                }
            }).start();

        }

        @Override
//        public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
//            // Only if this key is for my current chat thread
//            if ((phone1.equals(senderPhone) && phone2.equals(userPhone)) ||
//                    (phone2.equals(senderPhone) && phone1.equals(userPhone))) {
//
//                new Thread(() -> {
//                    AppDatabase db = AppDatabase.getInstance(ChatActivity.this);
//                    SessionKeyDao dao = db.sessionKeyDao();
//
//                    // Store deterministically: (minPhone, maxPhone) with the right blob on each side
//                    SessionKeyStore.upsertOrdered(
//                            dao,
//                            phone1, key1,   // encrypted for phone1 (Base64)
//                            phone2, key2,   // encrypted for phone2 (Base64)
//                            timestamp
//                    );
//
//                    runOnUiThread(() -> buttonSend.setEnabled(true));
//                }).start();
//            }
//        }
        public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
            // Only if this key is for my current chat thread
            if ((phone1.equals(senderPhone) && phone2.equals(userPhone)) ||
                    (phone2.equals(senderPhone) && phone1.equals(userPhone))) {

                new Thread(() -> {
                    AppDatabase db = AppDatabase.getInstance(ChatActivity1.this);
                    SessionKeyDao dao = db.sessionKeyDao();

                    // Store deterministically: (minPhone, maxPhone) with the right blob on each side
                    SessionKeyStore.upsertOrdered(
                            dao,
                            phone1, key1,   // encrypted for phone1 (Base64)
                            phone2, key2,   // encrypted for phone2 (Base64)
                            timestamp
                    );


                    byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
                    runOnUiThread(() -> buttonSend.setEnabled(k != null && k.length == 32));
                }).start();

            }
        }


        @Override
        public void onError(Throwable t) {
            runOnUiThread(() -> Toast.makeText(ChatActivity1.this, "Socket error: " + t.getMessage(), Toast.LENGTH_SHORT).show());
        }

        // New unified JSON handler
        private void onMessage(JSONObject json) {
//            try {
//                String type = json.optString("type", "");
//                String from = json.optString("from", "");
//                String to = json.optString("to", "");
//                long ts = json.optLong("timestamp", System.currentTimeMillis());
//
//                if (type.equals("chat") && from.equals(userPhone)) {
//                    String msg = json.optString("message", "");
//                    runOnUiThread(() -> chatAdapter.addMessage(new Message(from, msg, ts)));
//
//                    // Save locally
//                    new Thread(() -> {
//                        AppDatabase db = AppDatabase.getInstance(ChatActivity.this);
//                        db.messageDao().insertMessage(new MessageEntity(from, senderPhone, msg, ts));
//                    }).start();
//
//                } else if (type.equals("session_key") && from.equals(userPhone)) {
//                    JSONArray keysArray = json.optJSONArray("keys");
//                    if (keysArray != null && keysArray.length() == 2) {
//                        String myKeyB64 = keysArray.optString(0);
//                        String otherKeyB64 = keysArray.optString(1);
//
//                        // Save to Room
//                        new Thread(() -> {
//                            AppDatabase db = AppDatabase.getInstance(ChatActivity.this);
//                            SessionKeyEntity entity = new SessionKeyEntity(
//                                    senderPhone,
//                                    myKeyB64,
//                                    userPhone,
//                                    otherKeyB64,
//                                    ts
//                            );
//                            db.sessionKeyDao().insert(entity);
//                            Log.d("ChatActivity", "Saved session key for: " + userPhone);
//
//                            // Optional: decrypt now for debug
//                            try {
//                                PrivateKey priv = AESGCM.getPrivateKey();
//                                if (priv != null) {
//                                    byte[] plain = rsaOaepSha256DecryptFromB64(myKeyB64, priv);
//                                    Log.d("ChatActivity", "Decrypted session key len=" + (plain != null ? plain.length : -1)
//                                            + " hex=" + (plain != null ? toHex(plain) : "null"));
//                                }
//                            } catch (Exception e) {
//                                Log.e("ChatActivity", "Decrypt test failed", e);
//                            }
//
//                            runOnUiThread(() -> buttonSend.setEnabled(true));
//                        }).start();
//                    }
//                }
//
//            } catch (Exception e) {
//                Log.e("ChatActivity", "JSON message parse error", e);
//            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        final Context context = this;
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chat);
        buttonSend = findViewById(R.id.buttonSend);
        appDb = AppDatabase.getInstance(this);
        main = new Handler(Looper.getMainLooper());



        senderPhone = Utility.getLoggedInUserPhoneNo(this);
        userPhone = getIntent().getStringExtra("receiver_phone");
        userName = getIntent().getStringExtra("receiver_name");
        WebSocketManager wsManager = WebSocketManager.getInstance();
        wsManager.init(getApplicationContext(), senderPhone );
        // Check DB at launch
//        new Thread(() -> {
//            AppDatabase db = AppDatabase.getInstance(ChatActivity.this);
//            SessionKeyEntity sk = db.sessionKeyDao().getSessionKey(senderPhone, userPhone);
//            runOnUiThread(() -> buttonSend.setEnabled(sk != null));
//        }).start();
        // Check decryptable key at launch
//        new Thread(() -> {
//            byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
//            runOnUiThread(() -> buttonSend.setEnabled(k != null && k.length == 32));
//        }).start();
        io.execute(() -> {
            byte[] k = getMySessionKeyOrNull(senderPhone, userPhone);
            main.post(() -> buttonSend.setEnabled(k != null && k.length == 32));
        });

        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList, senderPhone);

        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setAdapter(chatAdapter);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        loadChatHistory();
        editTextMessage = findViewById(R.id.editTextMessage);
        buttonSend.setOnClickListener(v -> {
            String message = editTextMessage.getText().toString().trim();
            if (message.isEmpty()) return;

            buttonSend.setEnabled(false);

// Run in background
            new Thread(() -> {
                try {
                    AppDatabase db = AppDatabase.getInstance(ChatActivity1.this);
                    SessionKeyDao dao = db.sessionKeyDao();

                    // 1) Load the key row (either order)
                    SessionKeyEntity sk = dao.getSessionKey(senderPhone, userPhone);
                    if (sk == null) {
                        runOnUiThread(() -> {
                            Toast.makeText(ChatActivity1.this, "No session keys", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 2) Decrypt *my* AES session key (no fallback to peer's blob)
                    byte[] aesKeyBytes = getMySessionKeyOrNull(senderPhone, userPhone);
                    if (aesKeyBytes == null || aesKeyBytes.length != 32) {
                        runOnUiThread(() -> {
                            Toast.makeText(ChatActivity1.this, "Session key decrypt failed", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 3) Encrypt the message
                    CryptoHelper.AESResult enc = CryptoHelper.encryptAES(aesKeyBytes, message);
                    if (enc == null) {
                        runOnUiThread(() -> {
                            Toast.makeText(ChatActivity1.this, "Encryption failed", Toast.LENGTH_SHORT).show();
                            buttonSend.setEnabled(true);
                        });
                        return;
                    }

                    // 4) Build kpack exactly as stored (do not mutate order here)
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
                        runOnUiThread(() ->
                                Toast.makeText(ChatActivity1.this, "Not connected", Toast.LENGTH_SHORT).show()
                        );
                    }

                    // 6) Update UI + store locally
                    runOnUiThread(() -> {
                        chatAdapter.addMessage(new Message(senderPhone, message, ts));
                        scrollToBottom();
                        editTextMessage.setText("");
                        buttonSend.setEnabled(true);
                    });
                    db.messageDao().insertMessage(new MessageEntity(senderPhone, userPhone, message, ts));

                } catch (Exception e) {
                    Log.e("ChatActivity", "send error", e);
                    runOnUiThread(() -> {
                        Toast.makeText(ChatActivity1.this, "Send failed", Toast.LENGTH_SHORT).show();
                        buttonSend.setEnabled(true);
                    });
                }
            }).start();
        });



    }

    private void loadChatHistory() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getInstance(ChatActivity1.this);
            // Load messages where (from=me AND to=partner) OR (from=partner AND to=me)
            List<MessageEntity> messages = db.messageDao().getMessagesBetween(senderPhone, userPhone);

            // Convert to UI Message objects
            List<Message> chatHistory = new ArrayList<>();
            for (MessageEntity me : messages) {
                String from = me.sender;
                String msg = me.message;
                long ts = me.timestamp;
                chatHistory.add(new Message(from, msg, ts));
            }

            runOnUiThread(() -> {
                messageList.clear();
                messageList.addAll(chatHistory);
                chatAdapter.notifyDataSetChanged();
                scrollToBottom(); //
            });
        }).start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        WebSocketManager mgr = WebSocketManager.getInstance();
        mgr.addListener(socketListener);
        if (!mgr.isConnected()) {
            mgr.connect(this, senderPhone);
        }
        loadChatHistory();
    }
    private void scrollToBottom() {
        RecyclerView recyclerView = findViewById(R.id.recyclerView);
        recyclerView.scrollToPosition(chatAdapter.getItemCount() - 1);
    }

    @Override
    protected void onStop() {
        super.onStop();
        WebSocketManager.getInstance().removeListener(socketListener);
    }

}
