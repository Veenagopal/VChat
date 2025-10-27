package in.edu.vemana;

import android.util.Log;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

public class AppWebSocketListener extends WebSocketListener {

    @Override
    public void onOpen(WebSocket webSocket, Response response) {
        Log.d("WebSocket", "Connected to server");
    }

    @Override
    public void onMessage(WebSocket webSocket, String text) {
        Log.d("WebSocket", "Received: " + text);

        // Example: handle session key or chat message
        if (text.startsWith("SESSION_KEY:")) {
            String encryptedKey = text.replace("SESSION_KEY:", "");
            // TODO: Decrypt using private key
        } else {
            // Normal chat message
        }
    }

    @Override
    public void onClosed(WebSocket webSocket, int code, String reason) {
        Log.d("WebSocket", "Closed: " + reason);
    }

    @Override
    public void onFailure(WebSocket webSocket, Throwable t, Response response) {
        Log.e("WebSocket", "Error: " + t.getMessage());
    }
}
