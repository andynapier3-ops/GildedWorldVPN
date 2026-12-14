package de.blinkt.openvpn.gilded;

import android.content.Context;
import org.json.JSONObject;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class PanelClient {
    private final String base;
    public PanelClient(String url) throws Exception { base = PanelConfig.validate(url); }
    public static final class Denied extends IOException { public Denied() { super("Access expired or denied. Sign in again."); } }
    public PanelClient(Context context) throws Exception { base = PanelConfig.load(context); }

    // Invoke on a worker thread, never the Android UI thread.
    public JSONObject request(String action, JSONObject body, String token) throws Exception {
        if (!action.matches("[a-z_]{1,40}")) throw new IllegalArgumentException("Invalid action");
        HttpsURLConnection conn = (HttpsURLConnection) new URL(base + "/api.php?action=" + action).openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setDoOutput(true);
            byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) { out.write(bytes); }
            int status = conn.getResponseCode();
            if (status == 401) throw new Denied();
            if (status == 409) throw new IOException("Device limit reached");
            if (status == 429) throw new IOException("Too many attempts. Try again later.");
            if (status < 200 || status >= 300) throw new IOException("Panel request failed: HTTP " + status);
            try (InputStream in = conn.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    if (out.size() + n > 8 * 1024 * 1024) throw new IOException("Panel response too large");
                    out.write(buffer, 0, n);
                }
                return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally { conn.disconnect(); }
    }
    public JSONObject login(String username, String password, String deviceId) throws Exception {
        return request("login", new JSONObject().put("username", username).put("password", password).put("device_id", deviceId), null);
    }
    public JSONObject heartbeat(String token) throws Exception { return request("heartbeat", new JSONObject(), token); }
    public JSONObject servers(String token) throws Exception { return request("servers", new JSONObject(), token); }
    public JSONObject profile(String token, String serverId) throws Exception {
        return request("profile", new JSONObject().put("server_id", serverId), token);
    }
    public JSONObject logout(String token) throws Exception { return request("logout", new JSONObject(), token); }
}
