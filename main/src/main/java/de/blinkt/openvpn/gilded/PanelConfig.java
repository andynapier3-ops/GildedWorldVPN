package de.blinkt.openvpn.gilded;

import android.content.Context;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/** Reads the distributor-configured HTTPS panel endpoint. */
public final class PanelConfig {
    private PanelConfig() {}
    public static String load(Context context) throws Exception {
        try (InputStream in = context.getAssets().open("panel_config.json");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size() + n > 16384) throw new IllegalArgumentException("Panel configuration too large");
                out.write(buffer, 0, n);
            }
            String value = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)).getString("panel_url").trim();
            return validate(context.getSharedPreferences("gw",0).getString("url",value));
        }
    }
    public static String validate(String value) throws Exception {
        URI uri = new URI(value);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
            uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null)
            throw new IllegalArgumentException("A valid HTTPS panel URL is required");
        return value.replaceAll("/+$", "");
    }
}
