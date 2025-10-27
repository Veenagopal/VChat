package in.edu.vemana;

import android.content.Intent;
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

import com.google.android.material.appbar.MaterialToolbar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.edu.vemana.crypto.SoftwareRSAHelper;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.security.PrivateKey;

public class HomeActivity extends AppCompatActivity {

    private static final boolean USE_WS_IN_HOME = true;
    private static final long KEY_EXPIRY_MS = 10 * 60 * 1000; // 10 minutes

    private final List<User> displayedUsers = new ArrayList<>();
    private final List<User> recentSenders = new ArrayList<>();

    private UserAdapter userAdapter;
    private RecyclerView recyclerView;
    private EditText searchBox;
    private Button searchButton;

    private AppDatabase db;
    private OkHttpClient client;
    private ExecutorService dbExecutor;

    private String baseUrl;
    private String currentUserPhone;

    private final Handler pingHandler = new Handler(Looper.getMainLooper());
    private final Runnable pingRunnable = new Runnable() {
        @Override
        public void run() {
            if (USE_WS_IN_HOME && WebSocketManager.getInstance().isConnected()) {
                WebSocketManager.getInstance().sendChat("{\"type\":\"ping\"}");

            }
            pingHandler.postDelayed(this, 30000);
        }
    };

    private final WebSocketManager.SocketEventListener socketListener =
            new WebSocketManager.SocketEventListener() {
                @Override
                public void onConnected() {
                    Log.d("HomeActivity", "WebSocket connected");
                }

                @Override
                public void onDisconnected(int code, String reason) {
                    Log.d("HomeActivity", "WebSocket disconnected: " + code + " / " + reason);
                }

                @Override
                public void onChatMessage(String fromPhone, String message, long timestamp) {
                    MessageEntity entity = new MessageEntity(fromPhone, currentUserPhone, message, timestamp);
                    dbExecutor.execute(() -> {
                        db.messageDao().insertMessage(entity);
                        runOnUiThread(HomeActivity.this::loadRecentPartners);
                    });
                }

                @Override
//                public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
//                    Log.d("HomeActivity","onSessionKey");
//                    dbExecutor.execute(() -> {
//                        try {
//                            Log.d("onSessionKey","Before Decryption");
//
//                            // Use CryptoHelper instead of AESGCM/KeyStore directly
//                            PrivateKey privateKey = CryptoHelper.getPrivateKey();
//                            if (privateKey == null) {
//                                Log.e("HomeActivity","Private key not found");
//                                return;
//                            }
//
//                            String encryptedKeyB64;
//                            String otherPhone;
//                            if (phone1.equals(currentUserPhone)) {
//                                encryptedKeyB64 = key1;
//                                otherPhone = phone2;
//                                Log.d("Key received",phone1+encryptedKeyB64);
//                            } else if (phone2.equals(currentUserPhone)) {
//                                encryptedKeyB64 = key2;
//                                    otherPhone = phone1;
//                                Log.d("Key received",phone2+encryptedKeyB64);
//                            } else {
//                                Log.e("HomeActivity", "Session key not intended for this user");
//                                return;
//                            }
//
//                            byte[] decryptedBytes = CryptoHelper.decryptAESKeyWithRSA(encryptedKeyB64);
//                            Log.d("Decrypted Bytes", Arrays.toString(decryptedBytes));
//                            Log.d("Decrypted Key (Base64)", Base64.encodeToString(decryptedBytes, Base64.NO_WRAP));
//                            if (decryptedBytes == null) {
//                                Log.e("HomeActivity", "Failed to decrypt session key");
//                                return;
//                            }
//                            String decryptedKey = Base64.encodeToString(decryptedBytes, Base64.NO_WRAP); // if you want to store as Base64
//                            Log.d("HomeActivity", "Decrypted session key: " + decryptedKey);
//
//
//                            // Store session key entity in DB
//                            SessionKeyEntity entity = new SessionKeyEntity(
//                                    phone1, key1,
//                                    phone2, key2,
//                                    timestamp
//                            );
//                            db.sessionKeyDao().insert(entity);
//
//                            Log.d("HomeActivity", "Decrypted session key for " + currentUserPhone + ": " + decryptedKey);
//
//                        } catch (Exception e) {
//                            Log.e("HomeActivity", "Error decrypting session key", e);
//                        }
//                    });
//                }
//                public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
//                    Log.d("HomeActivity","onSessionKey");
//
//                    dbExecutor.execute(() -> {
//                        try {
//                            Log.d("onSessionKey","Before Decryption");
//
//                            // Initialize SoftwareRSAHelper
//                            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(HomeActivity.this);
//
//                            // Load private key
//                            PrivateKey privateKey = rsaHelper.loadPrivateKey();
//                            if (privateKey == null) {
//                                Log.e("HomeActivity","Private key not found, generating new key pair");
//                                rsaHelper.generateKeyPair();
//                                privateKey = rsaHelper.loadPrivateKey();
//                                if (privateKey == null) {
//                                    Log.e("HomeActivity","Failed to generate/load private key");
//                                    return;
//                                }
//                            }
//
//                            String encryptedKeyB64;
//                            String encryptedKeyB641;
//                            String otherPhone;
//                            if (phone1.equals(currentUserPhone)) {
//                                encryptedKeyB64 = key1;
//                                encryptedKeyB641 = key2;
//                                otherPhone = phone2;
//                                Log.d("Key received", phone1 + " : " + encryptedKeyB64);
//                            } else if (phone2.equals(currentUserPhone)) {
//                                encryptedKeyB64 = key2;
//                                encryptedKeyB641 = key1;
//                                otherPhone = phone1;
//                                Log.d("Key received", phone2 + " : " + encryptedKeyB64);
//                            } else {
//                                Log.e("HomeActivity", "Session key not intended for this user");
//                                return;
//                            }
//
//                            // Decrypt using SoftwareRSAHelper
//                            byte[] encryptedBytes = Base64.decode(encryptedKeyB64, Base64.NO_WRAP);
//                            byte[] encryptedBytes1 = Base64.decode(encryptedKeyB641, Base64.NO_WRAP);
//
//                            byte[] decryptedBytes = rsaHelper.decrypt(privateKey, encryptedBytes);
//
//                            if (decryptedBytes == null) {
//                                Log.e("HomeActivity", "Failed to decrypt session key");
//                                return;
//                            }
//
//                            String decryptedKeyB64 = Base64.encodeToString(decryptedBytes, Base64.NO_WRAP);
//                            Log.d("HomeActivity", "Decrypted session key (Base64): " + decryptedKeyB64);
//
//                            // Store session key entity in DB
//                            SessionKeyEntity entity = new SessionKeyEntity(
//                                    phone1, key1,
//                                    phone2, key2,
//                                    timestamp
//                            );
//                            db.sessionKeyDao().insert(entity);
//
//                            Log.d("HomeActivity", "Decrypted session key stored for " + currentUserPhone);
//
//                        } catch (Exception e) {
//                            Log.e("HomeActivity", "Error decrypting session key", e);
//                        }
//                    });
//                }
                public void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp) {
                    Log.d("HomeActivity","onSessionKey");

                    dbExecutor.execute(() -> {
                        try {
                            // normalize incoming phones so stored rows use canonical form
                            String p1 = phone1 == null ? "" : phone1.replaceAll("\\D", "");
                            if (p1.length() == 10) p1 = "91" + p1;
                            String p2 = phone2 == null ? "" : phone2.replaceAll("\\D", "");
                            if (p2.length() == 10) p2 = "91" + p2;
                            String me = currentUserPhone == null ? "" : currentUserPhone.replaceAll("\\D", "");
                            if (me.length() == 10) me = "91" + me;

                            // (Optional) only store if this key pair involves me
                            if (!p1.equals(me) && !p2.equals(me)) {
                                Log.e("HomeActivity", "Session key not intended for this user");
                                return;
                            }

                            // 🚫 Do NOT decrypt here. Just store both ciphertexts deterministically.
                            //SessionKeyDao dao = AppDatabase.getInstance(HomeActivity.this).sessionKeyDao();
                            SessionKeyDao dao = AppDatabase.getInstance(getApplicationContext()).sessionKeyDao();
                            SessionKeyStore.upsertOrdered(
                                    dao,
                                    p1, key1,   // RSA-encrypted for phone1 (Base64)
                                    p2, key2,   // RSA-encrypted for phone2 (Base64)
                                    timestamp
                            );

                            Log.d("HomeActivity", "Session key pair stored.");

                            // (Optional) enable UI if you were waiting for keys
                            runOnUiThread(() -> {
                                // e.g., enable a button or refresh UI
                            });

                        } catch (Exception e) {
                            Log.e("HomeActivity", "Error storing session key", e);
                        }
                    });
                }

                @Override
                public void onError(Throwable t) {
                    Log.e("HomeActivity","Socket error", t);
                }
            };

    @Override
    protected void onStart() {
        super.onStart();
        if (USE_WS_IN_HOME) {
            WebSocketManager.getInstance().addListener(socketListener);
            WebSocketManager.getInstance().connect(this, currentUserPhone);
            WebSocketManager.getInstance().sendChat("{\"type\":\"ping\"}");
        }
    }


    @Override
    protected void onStop() {
        super.onStop();
        if (USE_WS_IN_HOME) {
            WebSocketManager.getInstance().removeListener(socketListener);
            pingHandler.removeCallbacks(pingRunnable); // stop ping loop
        }
    }


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        currentUserPhone = Utility.getLoggedInUserPhoneNo(this);
        if (currentUserPhone != null) {
            String tmp = currentUserPhone.replaceAll("\\D", "");
            if (tmp.length() == 10) tmp = "91" + tmp;
            currentUserPhone = tmp;
        }


        // Init ONCE at the top (use app context)
        db         = AppDatabase.getInstance(getApplicationContext());
        client     = new OkHttpClient();
        dbExecutor = Executors.newSingleThreadExecutor();
        baseUrl    = getString(R.string.base_url);

        SessionKeyDao dao = db.sessionKeyDao();

        // Maintenance on background thread
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                SessionKeyMaintenance.normalizePairOrder(dao);

                // Use app context in workers
                SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(getApplicationContext());
                PrivateKey privateKey = rsaHelper.loadPrivateKey();

                SessionKeyMaintenance.fixSwappedKeysForUser(dao, currentUserPhone, privateKey, rsaHelper);
            } catch (Exception e) {
                Log.e("HomeActivity", "Maintenance task failed", e);
            }
        });

        setContentView(R.layout.activity_home);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        if (currentUserPhone == null) {
            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        WebSocketManager wsManager = WebSocketManager.getInstance();
        wsManager.init(getApplicationContext(), currentUserPhone);

        searchBox = findViewById(R.id.search_input);
        searchButton = findViewById(R.id.search_button);
        recyclerView = findViewById(R.id.userRecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        userAdapter = new UserAdapter(displayedUsers, this, user -> {
            String otherPhone = user.getPhone();

            new Thread(() -> {
                AppDatabase db1 = AppDatabase.getInstance(getApplicationContext()); // app ctx
                SessionKeyEntity keyEntity = db1.sessionKeyDao().getSessionKey(currentUserPhone, otherPhone);
                boolean requestNewKey = (keyEntity == null);

                runOnUiThread(() -> {
                    if (requestNewKey) {
                        RequestBody formBody = new FormBody.Builder()
                                .add("sender", currentUserPhone)
                                .add("receiver", otherPhone)
                                .build();
                        String sessurl = getString(R.string.base_url) + "generate-session-keys-test";

                        Request request = new Request.Builder().url(sessurl).post(formBody).build();
                        client.newCall(request).enqueue(new Callback() {
                            @Override public void onFailure(Call call, IOException e) {
                                Log.e("HomeActivity", "Failed to trigger session key", e);
                            }
                            @Override public void onResponse(Call call, Response response) {
                                try (Response res = response) { /* safely close */ }
                            }
                        });
                    }
                    openChat(user);
                });
            }).start();
        });

        recyclerView.setAdapter(userAdapter);

        searchButton.setOnClickListener(v -> {
            String query = searchBox.getText().toString().trim();
            if (!query.isEmpty()) performSearch(query);
        });

        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                if (s.toString().trim().isEmpty()) {
                    displayedUsers.clear();
                    displayedUsers.addAll(recentSenders);
                    userAdapter.notifyDataSetChanged();
                }
            }
        });

        loadRecentPartners();
    }


    //@Override
//    protected void onCreate(Bundle savedInstanceState) {
//        super.onCreate(savedInstanceState);
//        currentUserPhone = Utility.getLoggedInUserPhoneNo(this);
//
//        db = AppDatabase.getInstance(getApplicationContext());
//        client = new OkHttpClient();
//        dbExecutor = Executors.newSingleThreadExecutor();
//        baseUrl = getString(R.string.base_url);
//
//        SessionKeyDao dao = db.sessionKeyDao();
//
//        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
//            // 1) Reorder any reversed pairs
//            SessionKeyMaintenance.normalizePairOrder(dao);
//
//            // 2) For this device/user, fix any swapped ciphertext columns
//
//
//            SoftwareRSAHelper rsaHelper = new SoftwareRSAHelper(this);
//            PrivateKey privateKey = rsaHelper.loadPrivateKey();
//
//
//            SessionKeyMaintenance.fixSwappedKeysForUser(dao, currentUserPhone, privateKey, rsaHelper);
//        });
//        setContentView(R.layout.activity_home);
//
//        MaterialToolbar toolbar = findViewById(R.id.toolbar);
//        setSupportActionBar(toolbar);
//
//        db = AppDatabase.getInstance(this);
//        client = new OkHttpClient();
//        dbExecutor = Executors.newSingleThreadExecutor();
//        baseUrl = getString(R.string.base_url);
//
//
//        if (currentUserPhone == null) {
//            Toast.makeText(this, "User not logged in", Toast.LENGTH_SHORT).show();
//            finish();
//            return;
//        }
//        WebSocketManager wsManager = WebSocketManager.getInstance();
//        wsManager.init(getApplicationContext(), currentUserPhone);
//
//        searchBox = findViewById(R.id.search_input);
//        searchButton = findViewById(R.id.search_button);
//        recyclerView = findViewById(R.id.userRecyclerView);
//        recyclerView.setLayoutManager(new LinearLayoutManager(this));
//
//        userAdapter = new UserAdapter(displayedUsers, this, user -> {
//            String otherPhone = user.getPhone();
//
//            new Thread(() -> {
//                AppDatabase db1 = AppDatabase.getInstance(HomeActivity.this);
//                SessionKeyEntity keyEntity = db1.sessionKeyDao().getSessionKey(currentUserPhone, otherPhone);
//                boolean needNewKey = true;
//
//                if (keyEntity != null) {
//                    Log.d("HomeActivity", "Valid session key exists");
//                    needNewKey = false;
//                } else {
//                    Log.d("HomeActivity", "No session key found for these users.");
//                }
//
//                final boolean requestNewKey = needNewKey;
//                runOnUiThread(() -> {
//                    if (requestNewKey) {
//                        RequestBody formBody = new FormBody.Builder()
//                                .add("sender", currentUserPhone)
//                                .add("receiver", otherPhone)
//                                .build();
//                        String sessurl = getString(R.string.base_url) + "generate-session-keys-test";
//
//                        Request request = new Request.Builder().url(sessurl).post(formBody).build();
//                        client.newCall(request).enqueue(new Callback() {
//                            @Override public void onFailure(Call call, IOException e) {
//                                Log.e("HomeActivity", "Failed to trigger session key", e);
//                            }
//                            @Override public void onResponse(Call call, Response response) {
//                                try (Response res = response) { /* safely close */ }
//                            }
//                        });
//                    }
//                    openChat(user);
//                });
//            }).start();
//        });
//
//        recyclerView.setAdapter(userAdapter);
//
//        searchButton.setOnClickListener(v -> {
//            String query = searchBox.getText().toString().trim();
//            if (!query.isEmpty()) performSearch(query);
//        });
//
//        searchBox.addTextChangedListener(new TextWatcher() {
//            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
//            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
//            @Override public void afterTextChanged(Editable s) {
//                if (s.toString().trim().isEmpty()) {
//                    displayedUsers.clear();
//                    displayedUsers.addAll(recentSenders);
//                    userAdapter.notifyDataSetChanged();
//                }
//            }
//        });
//
//        loadRecentPartners();
//    }

    @Override
    protected void onResume() {
        super.onResume();
        loadRecentPartners();
    }

    private void openChat(User user) {
        Intent intent = new Intent(HomeActivity.this, ChatActivity.class);
        intent.putExtra("receiver_name", user.getName());
        intent.putExtra("receiver_phone", user.getPhone());
        startActivity(intent);
    }

//    private void loadRecentPartners() {
//        dbExecutor.execute(() -> {
//            try {
//                MessageDao dao = db.messageDao();
//                List<String> fromSenders = dao.getDistinctSenders(currentUserPhone);
//                List<MessageEntity> myOutgoing = dao.getMessagesFromSender(currentUserPhone);
//                Set<String> partners = new LinkedHashSet<>(fromSenders);
//
//                if (myOutgoing != null) {
//                    for (MessageEntity m : myOutgoing) {
//                        if (!m.receiver.equals(currentUserPhone)) partners.add(m.receiver);
//                    }
//                }
//
//                if (partners.isEmpty()) {
//                    runOnUiThread(() -> {
//                        recentSenders.clear();
//                        displayedUsers.clear();
//                        userAdapter.notifyDataSetChanged();
//                    });
//                    return;
//                }
//
//                HttpUrl.Builder urlBuilder = HttpUrl.parse(baseUrl + "resolve-users").newBuilder();
//                for (String phone : partners) urlBuilder.addQueryParameter("phones", phone);
//
//                Request request = new Request.Builder().url(urlBuilder.build()).build();
//                client.newCall(request).enqueue(new Callback() {
//                    @Override public void onFailure(Call call, IOException e) {
//                        Log.e("HomeActivity", "Failed to resolve users", e);
//                    }
//
//                    @Override public void onResponse(Call call, Response response) throws IOException {
//                        if (!response.isSuccessful()) return;
//
//                        String json = response.body().string();
//                        try {
//                            JSONObject obj = new JSONObject(json);
//                            JSONArray usersArray = obj.getJSONArray("payload");
//
//                            recentSenders.clear();
//                            for (int i = 0; i < usersArray.length(); i++) {
//                                JSONObject userObj = usersArray.getJSONObject(i);
//                                recentSenders.add(new User(
//                                        userObj.getString("name"),
//                                        userObj.getString("phone")
//                                ));
//                            }
//
//                            runOnUiThread(() -> {
//                                displayedUsers.clear();
//                                displayedUsers.addAll(recentSenders);
//                                userAdapter.notifyDataSetChanged();
//                            });
//
//                        } catch (Exception e) {
//                            Log.e("HomeActivity", "JSON parse error", e);
//                        }
//                    }
//                });
//            } catch (Exception ex) {
//                Log.e("HomeActivity", "loadRecentPartners failed", ex);
//            }
//        });
//    }
private void loadRecentPartners() {
    dbExecutor.execute(() -> {
        try {
            //List<String> partners = db.messageDao().getDistinctChatPartners(currentUserPhone);
            AppDatabase localDb = AppDatabase.getInstance(getApplicationContext());
            List<String> partners = localDb.messageDao().getDistinctChatPartners(currentUserPhone);
            if (partners.isEmpty()) {
                runOnUiThread(() -> {
                    recentSenders.clear();
                    displayedUsers.clear();
                    userAdapter.notifyDataSetChanged();
                });
                return;
            }

            HttpUrl.Builder urlBuilder = HttpUrl.parse(baseUrl + "resolve-users").newBuilder();
            for (String phone : partners) urlBuilder.addQueryParameter("phones", phone);

            Request request = new Request.Builder().url(urlBuilder.build()).build();
            client.newCall(request).enqueue(new Callback() {
                @Override public void onFailure(Call call, IOException e) {
                    Log.e("HomeActivity", "Failed to resolve users", e);
                }

                @Override public void onResponse(Call call, Response response) throws IOException {
                    if (!response.isSuccessful()) return;

                    String json = response.body().string();
                    try {
                        JSONObject obj = new JSONObject(json);
                        JSONArray usersArray = obj.getJSONArray("payload");

                        recentSenders.clear();
                        Set<String> addedPhones = new LinkedHashSet<>();

                        for (int i = 0; i < usersArray.length(); i++) {
                            JSONObject userObj = usersArray.getJSONObject(i);
                            String phone = userObj.getString("phone");
                            if (!addedPhones.contains(phone)) {
                                recentSenders.add(new User(
                                        userObj.getString("name"),
                                        phone
                                ));
                                addedPhones.add(phone);
                            }
                        }

                        runOnUiThread(() -> {
                            displayedUsers.clear();
                            displayedUsers.addAll(recentSenders);
                            userAdapter.notifyDataSetChanged();
                        });

                    } catch (Exception e) {
                        Log.e("HomeActivity", "JSON parse error", e);
                    }
                }
            });
        } catch (Exception ex) {
            Log.e("HomeActivity", "loadRecentPartners failed", ex);
        }
    });
}

    private void performSearch(String query) {
        HttpUrl url = HttpUrl.parse(baseUrl + "search-users")
                .newBuilder()
                .addQueryParameter("query", query)
                .addQueryParameter("exclude_phone", currentUserPhone)
                .build();

        Request request = new Request.Builder().url(url).build();
        client.newCall(request).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException e) {
                Log.d("HomeActivity","Search Failed");
                Log.d("HomeActivity",e.getMessage());
                runOnUiThread(() ->
                        Toast.makeText(HomeActivity.this, "Search failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }

            @Override public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    Log.d("HomeActivity","Search unsuccessful");
                    return;
                }

                String json = response.body().string();
                try {
                    Log.d("HomeActivity","Search successful");
                    JSONObject obj = new JSONObject(json);
                    JSONArray usersArray = obj.getJSONArray("payload");

                    List<User> tempResults = new ArrayList<>();
                    for (int i = 0; i < usersArray.length(); i++) {
                        JSONObject userObj = usersArray.getJSONObject(i);
                        tempResults.add(new User(userObj.getString("name"), userObj.getString("phone")));
                    }

                    runOnUiThread(() -> {
                        displayedUsers.clear();
                        displayedUsers.addAll(tempResults);
                        userAdapter.notifyDataSetChanged();
                    });

                } catch (Exception e) {
                    runOnUiThread(() ->
                            Toast.makeText(HomeActivity.this, "Parse error: " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        });
    }


}
