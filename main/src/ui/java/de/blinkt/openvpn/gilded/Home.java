// Gilded World VPN, GPLv2. See doc/LICENSE.txt.
package de.blinkt.openvpn.gilded;

import android.app.Activity;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;
import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.VpnService;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import de.blinkt.openvpn.R;
import de.blinkt.openvpn.VpnProfile;
import de.blinkt.openvpn.activities.DisconnectVPN;
import de.blinkt.openvpn.core.*;
import org.json.*;
import java.io.StringReader;
import java.util.*;
import java.util.concurrent.*;

public final class Home extends Activity implements VpnStatus.StateListener, VpnStatus.ByteCountListener {
    private static final int GOLD = 0xffedc577, DARK = 0xff0c0c0f;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs, sessionStore;
    private LinearLayout left, right;
    private TextView state, stats, message;
    private ScrollView screen;
    private Button disconnect, power;
    private String selectedId, selectedName;
    private TextView selectedLabel;
    private PanelClient client;
    private String token, endpoint, device;
    private VpnProfile pending;
    private JSONArray servers;
    private boolean busy;
    private boolean favouritesOnly=false;
    private String searchTerm="";
    private long connectedSince=0;
    private TextView duration;
    private final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){if(duration!=null){long t=connectedSince==0?0:(android.os.SystemClock.elapsedRealtime()-connectedSince)/1000;duration.setText(String.format(Locale.US,"%02d:%02d:%02d",t/3600,(t/60)%60,t%60));}clock.postDelayed(this,1000);}};

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        clock.post(tick);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs = getSharedPreferences("gw", MODE_PRIVATE);
        device = prefs.getString("device",UUID.randomUUID().toString());
        prefs.edit().putString("device",device).apply();
        try { endpoint = PanelConfig.load(this); }
        catch (Exception e) { endpoint = ""; }
        try {
            MasterKey key = new MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build();
            sessionStore = EncryptedSharedPreferences.create(this,"gw-session",key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
            token = sessionStore.getString("token",null);
            if (!endpoint.equals(sessionStore.getString("endpoint",null))) token = null;
        } catch (Exception unavailable) {
            // Devices without a working key store must never persist a plaintext session.
            token = null;
            sessionStore = null;
        }
        if (token == null) login();
        else {
            try {
                client = new PanelClient(endpoint);
                dashboard();
                refresh();
            } catch (Exception e) { login(); }
        }
    }

    private LinearLayout column() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(14),dp(8),dp(14),dp(8));
        return box;
    }

    private void frame() {
        ScrollView scroll = screen = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff292b30,0xff414349,0xff24262a}));
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout layout = column();
        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        left = column();
        right = column();
        for (LinearLayout box : new LinearLayout[]{left,right})
            layout.addView(box,new LinearLayout.LayoutParams(-1,-2));
        scroll.addView(layout);
        setContentView(scroll);
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.gw_globe);
        header.addView(logo,dp(34),dp(34));
        TextView title = new TextView(this);
        title.setText("GILDED WORLD VPN");
        title.setTextColor(GOLD);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        title.setPadding(dp(10),0,0,0);
        int brandId=getResources().getIdentifier("inner_logo","drawable",getPackageName());
        if(brandId!=0){header.removeAllViews();ImageView brand=new ImageView(this);brand.setImageResource(brandId);brand.setScaleType(ImageView.ScaleType.FIT_CENTER);brand.setContentDescription("Gilded World VPN");header.addView(brand,dp(160),dp(44));}else header.addView(title);
        left.addView(header,-1,dp(44));
        ImageView world = new ImageView(this);
        world.setImageResource(R.drawable.gw_globe);
        world.setAlpha(.42f);
        if(token==null)left.addView(world,dp(100),dp(100));
        else left.setBackground(new android.graphics.drawable.Drawable(){
            final android.graphics.Paint p=new android.graphics.Paint(3);
            public void draw(android.graphics.Canvas c){float w=getBounds().width(),h=getBounds().height(),x=w/2,y=h*.47f,r=Math.min(w*.22f,h*.30f);p.setShader(new android.graphics.RadialGradient(x,y,r,new int[]{0xff292b30,0xff39342c,0xff9c783c,0xff292b30},new float[]{0,.78f,.96f,1},android.graphics.Shader.TileMode.CLAMP));c.drawCircle(x,y,r,p);p.setShader(null);p.setColor(0x66d9a43b);p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.5f);for(int i=1;i<4;i++){float a=r*i/4;c.drawOval(x-a,y-r,x+a,y+r,p);c.drawOval(x-r,y-a,x+r,y+a,p);}p.setStyle(android.graphics.Paint.Style.FILL);}
            public void setAlpha(int a){} public void setColorFilter(android.graphics.ColorFilter f){} public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
        });
        state = text(left,VpnStatus.isVPNActive() ? "VPN active" : "Disconnected",18);
        duration = text(left,"00:00:00",22);
        stats = text(left,"",14);
        disconnect = button(left,"Disconnect",v -> startActivity(new Intent(this,DisconnectVPN.class)));
        disconnect.setVisibility(VpnStatus.isVPNActive()?View.VISIBLE:View.GONE);
        message = text(left,"",15);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setTextColor(0xfff8eee0);
        TextView license = text(left,"OpenVPN for Android  ·  GPLv2  ·  Licences",13);
        license.setFocusable(true);
        license.setOnFocusChangeListener((v,f) -> style(license,f));
        license.setOnClickListener(v -> {
            try (java.io.InputStream stream = getAssets().open("full_licenses.html");
                 java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(stream))) {
                StringBuilder html = new StringBuilder();
                String line;
                while ((line=reader.readLine())!=null) html.append(line).append('\n');
                new android.app.AlertDialog.Builder(this).setTitle("Open source licences")
                    .setMessage(android.text.Html.fromHtml(html.toString()))
                    .setPositiveButton("Close",null).show();
            } catch (Exception error) { message.setText("Licence file unavailable"); }
        });
    }

    private TextView text(LinearLayout box,String caption,int size) {
        TextView t = new TextView(this);
        t.setText(caption);
        t.setTextSize(size);
        t.setTextColor(GOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0,dp(5),0,dp(5));
        box.addView(t,-1,-2);
        return t;
    }

    private void style(TextView v, boolean focus) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        bg.setColors(focus ? new int[]{0xffffe6a0,0xffb88a39} : new int[]{0xff45474c,0xff222429,0xff303237});
        bg.setStroke(dp(focus?3:1),focus ? 0xfffff5dc : 0xffb18b49);
        v.setBackground(bg);
        v.setTextColor(focus ? DARK : GOLD);
        v.setHintTextColor(focus ? 0xff4a3c2c : 0xffc3b79d);
    }

    private void field(LinearLayout box, TextView v) {
        style(v,false);
        v.setOnFocusChangeListener((view,focus) -> style(v,focus));
        v.setPadding(dp(14),dp(10),dp(14),dp(10));
        v.setMinHeight(dp(50));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(dp(3),dp(5),dp(3),dp(5));
        box.addView(v,lp);
    }

    private Button button(LinearLayout box,String label,View.OnClickListener click) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(click);
        field(box,b);
        return b;
    }

    private EditText input(String hint,int variation) {
        EditText t = new EditText(this);
        t.setSingleLine();
        t.setHint(hint);
        t.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        field(right,t);
        return t;
    }

    private void login() {
        if (sessionStore!=null) sessionStore.edit().clear().apply();
        token = null;
        frame();
        duration.setVisibility(View.GONE);
        state.setVisibility(View.GONE);
        stats.setVisibility(View.GONE);
        text(right,"Welcome back",28);
        text(right,"Sign in to your private world",14);
        EditText user = input("Username",InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        EditText pass = input("Password",InputType.TYPE_TEXT_VARIATION_PASSWORD);
        button(right,"Sign in",v -> {
            String name = user.getText().toString().trim(), password = pass.getText().toString();
            String address = endpoint;
            if (name.isEmpty() || password.isEmpty()) { message.setText("Enter both credentials"); return; }
            runRequest(() -> {
                String base = PanelConfig.validate(address);
                if (new java.net.URI(base).getHost().equalsIgnoreCase("yourpanelhere.com"))
                    throw new IllegalArgumentException("Replace the placeholder panel URL");
                PanelClient api = new PanelClient(base);
                String session = api.login(name,password,device).getString("token");
                return () -> {
                    endpoint = base;
                    client = api;
                    token = session;
                    prefs.edit().putString("url",base).putString("account",name).apply();
                    if (sessionStore!=null) sessionStore.edit().putString("endpoint",base).putString("token",session).apply();
                    dashboard();
                    refresh();
                };
            });
        });
    }

    private void runRequest(Callable<Runnable> call) {
        if (busy) return;
        busy = true;
        message.setText("Contacting panel…");
        worker.execute(() -> {
            try {
                Runnable done = call.call();
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    message.setText("");
                    done.run();
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    busy = false;
                    if (error instanceof PanelClient.Denied && token != null) login();
                    message.setText(error.getMessage()==null ? "Request failed" : error.getMessage());
                });
            }
        });
    }

    private void dashboard() {
        frame();
        power = new Button(this);
        power.setAllCaps(false);
        power.setText(VpnStatus.isVPNActive()?"STOP":"CONNECT");
        power.setTextSize(13);
        power.setTextColor(GOLD);
        power.setContentDescription("Connect or disconnect VPN");
        power.setPadding(0,0,0,0);
        GradientDrawable ring = new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff51535a,0xff202226,0xff34363b});
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(4),0xffe8b94e);
        power.setBackground(ring);
        LinearLayout.LayoutParams circle = new LinearLayout.LayoutParams(dp(88),dp(88));
        circle.setMargins(0,dp(6),0,dp(6));
        left.addView(power, circle);
        power.setOnFocusChangeListener((v,f)->v.setAlpha(f?1f:.85f));
        power.setOnClickListener(v -> {
            if (VpnStatus.isVPNActive()) startActivity(new Intent(this,DisconnectVPN.class));
            else if (selectedId!=null) connect(selectedId,selectedName);
            else message.setText("Choose a VPN location first");
        });
        selectedLabel = text(left,"Choose a location",16);
        left.removeView(selectedLabel);
        left.addView(selectedLabel,left.indexOfChild(state)+1);
        left.removeView(duration);left.addView(duration,left.indexOfChild(power)+1);
        left.removeView(stats);left.addView(stats,left.indexOfChild(duration)+1);
        disconnect.setVisibility(View.GONE);
        LinearLayout nav=new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        left.addView(nav,-1,-2);
        Button locations=button(nav,"Servers",v->{favouritesOnly=false;searchTerm="";right.setVisibility(View.VISIBLE);if(servers!=null)list();});
        Button fav=button(nav,"★ Favourites",v->{favouritesOnly=true;searchTerm="";right.setVisibility(View.VISIBLE);if(servers!=null)list();});
        Button account=button(nav,"Account",v->{right.setVisibility(View.VISIBLE);right.removeAllViews();text(right,"Account",22);text(right,prefs.getString("account","Signed in"),16);button(right,"Sign out",a->signOut());});
        for(Button b:new Button[]{locations,fav,account}){b.setTextSize(12);b.setPadding(dp(4),dp(8),dp(4),dp(8));nav.updateViewLayout(b,new LinearLayout.LayoutParams(0,-2,1));}
        right.setVisibility(View.GONE);
    }

    private void signOut() {
            if (VpnStatus.isVPNActive()) { message.setText("Disconnect first"); return; }
            runRequest(() -> {
                try {
                    client.logout(token);
                    return this::login;
                } catch (Exception offline) {
                    return () -> {
                        login();
                        message.setText("Signed out locally. Your device slot may remain reserved until expiry.");
                    };
                }
            });
    }

    private void refresh() {
        runRequest(() -> {
            JSONArray results = client.servers(token).getJSONArray("servers");
            return () -> { servers = results; selectedId=null; selectedName=null; selectedLabel.setText("Choose a location"); list(); };
        });
    }

    private void list() {
        right.removeAllViews();
        text(right,favouritesOnly?"Favourite locations":"VPN locations",24);
        EditText search=input("Search country or provider",InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setText(searchTerm);
        button(right,"Search",v->{searchTerm=search.getText().toString().trim().toLowerCase(Locale.ROOT);list();});
        if(servers.length()==0)text(right,"No servers available",16);
        for (boolean favourite : new boolean[]{true,false}) {
            for (int i=0; i<servers.length(); i++) {
                JSONObject item = servers.optJSONObject(i);
                String id = item.optString("id"), name = item.optString("name");
                String key = "star:"+endpoint+"/"+id+"/"+name;
                if (prefs.getBoolean(key,false)!=favourite || (favouritesOnly && !favourite)) continue;
                if (!(item.optString("country")+" "+name+" "+item.optString("provider")).toLowerCase(Locale.ROOT).contains(searchTerm)) continue;
                LinearLayout row = new LinearLayout(this);
                right.addView(row,-1,-2);
                Button b = button(row,flag(item.optString("country"))+" "+item.optString("country")+"   ·   "+name+"\n"+item.optString("provider"),
                        v -> { selectedId=id; selectedName=name; selectedLabel.setText(item.optString("country")+" · "+name); message.setText("Location selected. Press the power button to connect."); right.setVisibility(View.GONE); screen.smoothScrollTo(0,0); power.requestFocus(); });
                b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                row.updateViewLayout(b,new LinearLayout.LayoutParams(0,-2,1));
                Button star = button(row,favourite?"★":"☆",v -> {
                    prefs.edit().putBoolean(key,!favourite).apply();
                    list();
                });
                star.setContentDescription((favourite?"Unfavourite ":"Favourite ")+name);
                row.updateViewLayout(star,new LinearLayout.LayoutParams(dp(58),-2));
                row.setPadding(0,dp(4),0,dp(4));
            }
        }
    }

    private String flag(String country) {
        String c=country.trim();
        if(c.equalsIgnoreCase("UK")||c.equalsIgnoreCase("United Kingdom"))c="GB";
        if(c.equalsIgnoreCase("USA")||c.equalsIgnoreCase("United States"))c="US";
        if(c.length()!=2)for(String iso:Locale.getISOCountries())if(new Locale("",iso).getDisplayCountry(Locale.ENGLISH).equalsIgnoreCase(c)){c=iso;break;}
        c=c.toUpperCase(Locale.ROOT);
        if(!c.matches("[A-Z]{2}"))return "🌐";
        return new String(Character.toChars(0x1f1e6+c.charAt(0)-'A'))+new String(Character.toChars(0x1f1e6+c.charAt(1)-'A'));
    }

    private void connect(String id,String name) {
        screen.smoothScrollTo(0,0);
        if (VpnStatus.isVPNActive()) { message.setText("Disconnect before switching"); return; }
        runRequest(() -> {
            JSONObject response = client.profile(token,id);
            ConfigParser parser = new ConfigParser();
            parser.parseConfig(new StringReader(response.getString("config")));
            VpnProfile profile = parser.convertProfile();
            profile.mName = name;
            profile.panelToken = token;
            profile.panelEndpoint = endpoint;
            profile.mConnectRetryMax = "-1";
            profile.mConnectRetryMaxTime = "60";
            JSONObject auth = response.optJSONObject("credentials");
            if (auth!=null && !auth.optString("username").isEmpty()) {
                profile.mUsername = auth.getString("username");
                profile.mPassword = auth.getString("password");
            }
            int result = profile.checkProfile(this);
            if (result != R.string.no_error_found) throw new IllegalArgumentException(getString(result));
            return () -> {
                pending = profile;
                Intent consent = VpnService.prepare(this);
                try {
                    if (consent==null) launch();
                    else startActivityForResult(consent,42);
                } catch (ActivityNotFoundException missing) {
                    pending=null;
                    message.setText("This device lacks a VPN permission screen");
                }
            };
        });
    }

    private void launch() {
        if (pending==null) { message.setText("Select the server again"); return; }
        prefs.edit().putString("server",pending.mName).apply();
        try {
            ProfileManager.getInstance(this);
            ProfileManager.setTemporaryProfile(this,pending);
            VPNLaunchHelper.startOpenVpn(pending,this,"Gilded World",true);
        } catch (RuntimeException error) {
            message.setText("Unable to save an encrypted profile or start the VPN service.");
        }
        pending = null;
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request==42 && result==RESULT_OK) launch();
        else { pending=null; message.setText("VPN permission required"); }
    }

    @Override public void onStart() {
        super.onStart();
        VpnStatus.addStateListener(this);
        VpnStatus.addByteCountListener(this);
    }
    @Override public void onStop() {
        VpnStatus.removeStateListener(this);
        VpnStatus.removeByteCountListener(this);
        super.onStop();
    }
    @Override public void onDestroy() { clock.removeCallbacks(tick); worker.shutdownNow(); super.onDestroy(); }
    @Override public void setConnectedVPN(String uuid) {}
    @Override public void updateState(String code,String log,int res,ConnectionStatus level,Intent intent) {
        runOnUiThread(() -> {
            String label = res>0 ? getString(res) : code;
            if (level==ConnectionStatus.LEVEL_CONNECTED) label += "  ·  "+prefs.getString("server","");
            if(level==ConnectionStatus.LEVEL_CONNECTED){if(connectedSince==0)connectedSince=android.os.SystemClock.elapsedRealtime();}else if(!VpnStatus.isVPNActive())connectedSince=0;
            state.setText(label);
            state.setTextColor(level==ConnectionStatus.LEVEL_CONNECTED ? 0xff35d07f : GOLD);
            disconnect.setVisibility(View.GONE);
            if(power!=null)power.setText(VpnStatus.isVPNActive()?"STOP":"CONNECT");
        });
    }
    @Override public void updateByteCount(long in,long out,long di,long dout) {
        runOnUiThread(() -> stats.setText(String.format(Locale.getDefault(),
                "↓ %.2f MiB     ↑ %.2f MiB",in/1048576d,out/1048576d)));
    }
}
