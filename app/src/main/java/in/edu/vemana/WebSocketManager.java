package in.edu.vemana;

import android.content.Context;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

import in.edu.vemana.crypto.CryptoHelper;
import in.edu.vemana.crypto.SoftwareRSAHelper;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class WebSocketManager {

    public interface SocketEventListener {
        void onConnected();
        void onDisconnected(int code, String reason);
        void onChatMessage(String fromPhone, String message, long timestamp);
        void onSessionKey(String phone1, String key1, String phone2, String key2, long timestamp);
        void onError(Throwable t);
    }

    private static WebSocketManager instance;
    private OkHttpClient client;
    private WebSocket webSocket;
    private Context appContext;
    private String myPhone;

    private boolean connected = false;
    private final List<SocketEventListener> listeners = Collections.synchronizedList(new ArrayList<>());

    private WebSocketManager() {
        client = new OkHttpClient.Builder()
                //.pingInterval(30, TimeUnit.SECONDS) // removed to avoid pong errors
                .build();
    }

    public static synchronized WebSocketManager getInstance() {
        if (instance == null) instance = new WebSocketManager();
        return instance;
    }
    public void init(Context context, String myPhone) {
        this.appContext = context.getApplicationContext(); // safe to store
// normalize phone: remove non-digits and convert 10-digit to 91XXXXXXXXXX
        String norm = myPhone == null ? "" : myPhone.replaceAll("\\D", "");
        if (norm.length() == 10) norm = "91" + norm;
        this.myPhone = norm;

    }

    public Context getAppContext() {
        return appContext;
    }

    public String getMyPhone() {
        return myPhone;
    }

    public boolean isConnected() {
        return connected && webSocket != null;
    }

    public void addListener(SocketEventListener listener) {
        if (!listeners.contains(listener)) listeners.add(listener);
    }

    public void removeListener(SocketEventListener listener) {
        listeners.remove(listener);
    }

    public void connect(Context context, String phone) {
        if (isConnected()) return;


        String norm = phone == null ? "" : phone.replaceAll("\\D", "");
        if (norm.length() == 10) norm = "91" + norm;
        myPhone = norm;
        String baseUrl = context.getString(R.string.chat_url);
        Request request = new Request.Builder()
                .url(baseUrl + myPhone)
                .build();


        webSocket = client.newWebSocket(request, new WebSocketListener() {
            @Override
            public void onOpen(WebSocket ws, Response response) {
                connected = true;
                Log.d("WS", "Connected as " + myPhone);
                synchronized (listeners) {
                    for (SocketEventListener l : listeners) l.onConnected();
                }
            }

            @Override
            public void onMessage(WebSocket ws, String text) {
                try {
                    JSONObject obj = new JSONObject(text);
                    Log.d("Text=====",text);
                    String type = obj.optString("type", "");
                    if ("keepalive".equals(type) || "ping".equals(type)) {
                        try { ws.send("{\"type\":\"pong\"}"); } catch (Exception ignored) {}
                        // don't treat as a real app-level message
                        return;
                    }

//                    String fromPhone = obj.optString("from", "");
//                    String toPhone = obj.optString("to", "");
//                    String message = obj.optString("message", "");
//                    String tsStr = obj.optString("timestamp", null);
                    long timestamp = 0;//parseIsoTimestamp(tsStr);tsStr

                    switch (type) {
                        case "chat_message":
                        case "pending_message": {
                            JSONObject payload = obj.optJSONObject("payload");

                            if (payload == null) break;

                            String fromPhone = "";
                            String ctB64 = payload.optString("ct", "");
                            String ivB64 = payload.optString("iv", "");
                            String tsStr = payload.optString("timestamp", null);
                            timestamp = parseIsoTimestamp(tsStr);
                            JSONObject kpack = payload.optJSONObject("kpack");

                            byte[] aesKey = null;

                            // Use new decryption method if kpack exists
                            if (kpack != null) {
                                String phone1 = kpack.optString("phone1", "");
                                String key1B64 = kpack.optString("key1", "");
                                String phone2 = kpack.optString("phone2", "");
                                String key2B64 = kpack.optString("key2", "");
                                String nPhone1 = phone1 == null ? "" : phone1.replaceAll("\\D", "");
                                if (nPhone1.length() == 10) nPhone1 = "91" + nPhone1;
                                String nPhone2 = phone2 == null ? "" : phone2.replaceAll("\\D", "");
                                if (nPhone2.length() == 10) nPhone2 = "91" + nPhone2;
                                String me = myPhone == null ? "" : myPhone.replaceAll("\\D", "");
                                if (me.length() == 10) me = "91" + me;

                                if (nPhone1.equals(me))
                                    fromPhone = nPhone2;
                                else
                                    fromPhone = nPhone1;

//                                if(phone1.equals(myPhone))
//                                    fromPhone = phone2;
//                                else
//                                    fromPhone = phone1;
                                Log.d("phone1",phone1);
                                Log.d("key1",key1B64);
                                Log.d("phone2",phone2);
                                Log.d("key2",key2B64);
                                // Call our new RSAHelper method
                                aesKey = SessionKeyManager.decryptSessionKey(
                                        appContext,
                                        me,           // normalized my phone
                                        nPhone1, key1B64,
                                        nPhone2, key2B64
                                );

                            }

                            // Decrypt ciphertext if AES key is available
                            String plaintext = ctB64;
                            if (aesKey != null) {
                                plaintext = CryptoHelper.decryptAES(aesKey, ivB64, ctB64);
                                Log.d("plaintext",plaintext);
                            }

                            // Notify listeners
                            for (SocketEventListener listener : listeners) {
                                listener.onChatMessage(fromPhone, plaintext, timestamp);
                            }

                            break;

                        }
                        case "session_key": {
                            String phone1 = obj.optString("phone1", "");
                            String key1 = obj.optString("key1", "");
                            String phone2 = obj.optString("phone2", "");
                            String key2 = obj.optString("key2", "");
                            for (SocketEventListener listener : listeners) {
                                listener.onSessionKey(phone1, key1, phone2, key2, timestamp);
                            }
                            break;
                        }
                        default:
                            Log.w("WS", "Unknown message type: " + type);
                    }


                } catch (Exception e) {
                    Log.e("WS", "Failed to parse message: " + e.getMessage(), e);
                    for (SocketEventListener l : listeners) l.onError(e);
                }
            }

            @Override
            public void onClosing(WebSocket ws, int code, String reason) {
                Log.d("WS", "Closing: " + code + " / " + reason);
                ws.close(1000, null);
                connected = false;
            }

            @Override
            public void onClosed(WebSocket ws, int code, String reason) {
                Log.d("WS", "Closed: " + code + " / " + reason);
                connected = false;
                synchronized (listeners) {
                    for (SocketEventListener l : listeners) l.onDisconnected(code, reason);
                }
            }

            @Override
            public void onFailure(WebSocket ws, Throwable t, @Nullable Response response) {
                Log.e("WS", "Failure: " + t.getMessage());
                connected = false;
                synchronized (listeners) {
                    for (SocketEventListener l : listeners) l.onError(t);
                }
            }
        });
    }

    private long parseIsoTimestamp(String isoTs) {
        if (isoTs == null) return System.currentTimeMillis();
        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS");
            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date date = sdf.parse(isoTs);
            return (date != null) ? date.getTime() : System.currentTimeMillis();
        } catch (ParseException e) {
            Log.w("WS", "Failed to parse ISO timestamp: " + isoTs);
            return System.currentTimeMillis();
        }
    }

    public void sendMessage(String json) {
        if (isConnected()) webSocket.send(json);
    }

//    public void sendChat(String toPhone, String message) {
//        if (isConnected() && webSocket != null) {
//            try {
//                JSONObject obj = new JSONObject();
//                obj.put("type", "chat_message");
//                obj.put("from", myPhone);           // sender
//                JSONObject payload = new JSONObject();
//                payload.put("to", toPhone);
//                payload.put("message", message);
//                obj.put("payload", payload);
//
//                // timestamp in ISO format
//                long ts = System.currentTimeMillis();
//                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS");
//                sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
//                String isoTs = sdf.format(ts);
//                obj.put("timestamp", isoTs);
//
//                webSocket.send(obj.toString());
//            } catch (Exception e) {
//                synchronized (listeners) {
//                    for (SocketEventListener l : listeners) l.onError(e);
//                }
//            }
//        }
//    }
public void sendChat(String rawJson) {
    if (isConnected() && webSocket != null) {
        try {
            // rawJson already includes: type, payload, to, kpack, iv, ct, ts
            webSocket.send(rawJson);
        } catch (Exception e) {
            synchronized (listeners) {
                for (SocketEventListener l : listeners) l.onError(e);
            }
        }
    }
}

    public void disconnect() {
        if (webSocket != null) webSocket.close(1000, "Manual disconnect");
        connected = false;
    }
}
