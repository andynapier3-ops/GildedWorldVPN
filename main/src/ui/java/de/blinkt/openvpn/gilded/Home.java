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
    private int serverPage=0;
    private String countryFilter="",providerFilter="";
    private boolean recentOnly=false;
    private boolean tvLandscape(){android.app.UiModeManager m=(android.app.UiModeManager)getSystemService(Context.UI_MODE_SERVICE);return getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE && (getPackageManager().hasSystemFeature("android.software.leanback")||getPackageManager().hasSystemFeature("android.hardware.type.television")||(m!=null&&m.getCurrentModeType()==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION));}
    private int pageSize(){return tvLandscape()?7:30;}
    private long lastRefresh=0;
    private boolean startupConnect=true;
    private long connectedSince=0;
    private TextView duration, expiryLabel, ipLabel;
    private long expiry=-1, lastAccountCheck=0;
    private boolean connecting=false;
    private String lastState="Unknown";
    private final Runnable accountTick=new Runnable(){public void run(){if(token!=null&&!busy&&client!=null){String current=token;PanelClient api=client;worker.execute(()->{try{JSONObject info=api.heartbeat(current);runOnUiThread(()->{if(current.equals(token))showExpiry(info);});}catch(PanelClient.Denied denied){runOnUiThread(()->{if(current.equals(token)){login();message.setText("Account access expired or revoked");}});}catch(Exception ignored){}});}clock.postDelayed(this,60000);}};
    private final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){if(power!=null&&connecting&&token!=null)power.setAlpha((float)(0.75+0.25*Math.sin(android.os.SystemClock.elapsedRealtime()/180.0)));else if(power!=null)power.setAlpha(1f);if(duration!=null){long t=connectedSince==0?0:(android.os.SystemClock.elapsedRealtime()-connectedSince)/1000;duration.setText(String.format(Locale.US,"%02d:%02d:%02d",t/3600,(t/60)%60,t%60));}clock.postDelayed(this,1000);}};

    private boolean compactDashboard() { return token != null && getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        clock.post(tick);
        clock.postDelayed(accountTick,60000);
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
        box.setPadding(dp(compactDashboard()?10:14),dp(compactDashboard()?2:8),dp(compactDashboard()?10:14),dp(compactDashboard()?2:8));
        return box;
    }

    private void frame() {
        ScrollView scroll = screen = new ScrollView(this);
        scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff030305,0xff161109,0xff050506}));
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        LinearLayout layout = column();
        boolean wide = getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
        scroll.setClipToPadding(false);
        scroll.setSmoothScrollingEnabled(true);
        layout.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        layout.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        left = column();
        right = column();
        if(wide && token!=null){
            layout.addView(left,new LinearLayout.LayoutParams(0,-2,  3));
            ScrollView serverScroll=new ScrollView(this);serverScroll.setFillViewport(true);serverScroll.setNestedScrollingEnabled(true);
            serverScroll.addView(right,new ScrollView.LayoutParams(-1,-2));
            layout.addView(serverScroll,new LinearLayout.LayoutParams(0,dp(Math.max(120,getResources().getConfiguration().screenHeightDp-32)),  2));
        }else for (LinearLayout box : new LinearLayout[]{left,right})
            layout.addView(box,wide ? new LinearLayout.LayoutParams(0,-2,1) : new LinearLayout.LayoutParams(-1,-2));
        // Centre only TV controls vertically; keep the server pane anchored at the top.
        android.app.UiModeManager uiMode=(android.app.UiModeManager)getSystemService(Context.UI_MODE_SERVICE);
        boolean television=getPackageManager().hasSystemFeature("android.software.leanback")
                || getPackageManager().hasSystemFeature("android.hardware.type.television")
                || (uiMode!=null && uiMode.getCurrentModeType()==android.content.res.Configuration.UI_MODE_TYPE_TELEVISION);
        if(wide && television){
            LinearLayout.LayoutParams leftParams=(LinearLayout.LayoutParams)left.getLayoutParams();
            leftParams.gravity=Gravity.CENTER_VERTICAL;
            left.setLayoutParams(leftParams);
            if(token==null){
                LinearLayout.LayoutParams rightParams=(LinearLayout.LayoutParams)right.getLayoutParams();
                rightParams.gravity=Gravity.CENTER_VERTICAL;
                right.setLayoutParams(rightParams);
            }
        }
        scroll.addView(layout);
        setContentView(scroll);
        int backdrop=getResources().getIdentifier("gilded_background","drawable",getPackageName());
        if(backdrop!=0){
            FrameLayout root=new FrameLayout(this);
            ImageView bg=new ImageView(this);
            bg.setImageResource(backdrop);bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bg.setAlpha(.40f);
            root.setBackgroundColor(0xff030305);
            root.addView(bg,new FrameLayout.LayoutParams(-1,-1));
            scroll.setBackgroundColor(0x44000000);
            setContentView(root);root.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
        }
        if(token==null){
            ImageView brand=new ImageView(this);
            brand.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
            brand.setScaleType(ImageView.ScaleType.FIT_CENTER);
            left.addView(brand,dp(wide?100:112),dp(wide?100:112));
        }
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xb8221d16,0xc408080a});
        glass.setCornerRadius(dp(18));glass.setStroke(dp(1),0xff806032);
        right.setBackground(glass);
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
        t.setPadding(0,dp(compactDashboard()?1:5),0,dp(compactDashboard()?1:5));
        box.addView(t,-1,-2);
        return t;
    }

    private void style(TextView v, boolean focus) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        bg.setColors(focus ? new int[]{0xffffe9ac,0xffb37a29,0xffe8bd69} : new int[]{0xff3b3020,0xff0c0b0a,0xff21190e});
        bg.setStroke(dp(focus?3:1),focus ? 0xfffff5dc : 0xffb18b49);
        v.setBackground(bg);
        v.setTextColor(focus ? DARK : GOLD);
        v.setHintTextColor(focus ? 0xff4a3c2c : 0xffc3b79d);
    }

    private void field(LinearLayout box, TextView v) {
        style(v,false);
        v.setOnFocusChangeListener((view,focus) -> style(v,focus));
        boolean compact=compactDashboard();
        v.setPadding(dp(compact?8:14),dp(compact?5:10),dp(compact?8:14),dp(compact?5:10));
        if(compact){v.setTextSize(12);v.setMinimumHeight(dp(32));}
        v.setMinHeight(dp(getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE?(compact?32:40):48));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(dp(3),dp(compact?2:5),dp(3),dp(compact?2:5));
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
        disconnect.setVisibility(View.GONE);
        text(right,"Welcome back",22);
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
        boolean compact=compactDashboard();
        if(tvLandscape()){GradientDrawable panel=new GradientDrawable();panel.setColor(0xa008080a);panel.setCornerRadius(dp(18));panel.setStroke(dp(1),0xff806032);left.setBackground(panel);left.setPadding(dp(12),dp(14),dp(12),dp(14));}
        power = new Button(this);
        power.setAllCaps(false);
        power.setText(VpnStatus.isVPNActive()?"STOP":"CONNECT");
        power.setTextSize(13);
        power.setTextColor(GOLD);
        power.setContentDescription("Connect or disconnect VPN");
        power.setPadding(0,0,0,0);
        GradientDrawable ring = new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff392b17,0xff080809,0xff20170c});
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(4),0xffe8b94e);
        power.setBackground(ring);
        LinearLayout.LayoutParams circle = new LinearLayout.LayoutParams(dp(compact?72:88),dp(compact?72:88));
        circle.setMargins(0,dp(compact?2:6),0,dp(compact?2:6));
        left.addView(power, circle);
        power.setFocusable(true);
        power.setOnFocusChangeListener((v,f)->{if(tvLandscape()){GradientDrawable focusRing=new GradientDrawable(GradientDrawable.Orientation.TL_BR,f?new int[]{0xffffe9ac,0xffb37a29,0xffe8bd69}:new int[]{0xff392b17,0xff080809,0xff20170c});focusRing.setShape(GradientDrawable.OVAL);focusRing.setStroke(dp(f?5:4),f?0xffffffff:0xffe8b94e);power.setBackground(focusRing);power.setTextColor(f?DARK:GOLD);power.setScaleX(f?1.08f:1f);power.setScaleY(f?1.08f:1f);}else v.setAlpha(f?1f:.85f);});
        power.setOnClickListener(v -> {
            if (VpnStatus.isVPNActive()) startActivity(new Intent(this,DisconnectVPN.class));
            else if (selectedId!=null) connect(selectedId,selectedName);
            else if(servers!=null && selectLast())connect(selectedId,selectedName);
            else message.setText("Choose a VPN location first");
        });
        expiryLabel=text(left,"Checking subscription…",12);
        ipLabel=text(left,"Public IP: check in Settings",12);
        selectedLabel = text(left,"Choose a location",16);
        left.removeView(selectedLabel);
        left.addView(selectedLabel,left.indexOfChild(state)+1);
        left.removeView(duration);left.addView(duration,left.indexOfChild(power)+1);
        left.removeView(stats);left.addView(stats,left.indexOfChild(duration)+1);
        disconnect.setVisibility(View.GONE);
        LinearLayout nav=new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        left.addView(nav,-1,-2);
        if(compact){
            state.setTextSize(16); duration.setTextSize(18); stats.setTextSize(12); selectedLabel.setTextSize(14); message.setTextSize(12);
            LinearLayout summary=new LinearLayout(this);summary.setGravity(Gravity.CENTER_VERTICAL);summary.setOrientation(LinearLayout.HORIZONTAL);
            left.removeView(duration);left.removeView(stats);
            summary.addView(duration,new LinearLayout.LayoutParams(0,-2,1));summary.addView(stats,new LinearLayout.LayoutParams(0,-2,2));
            left.addView(summary,left.indexOfChild(power)+1,new LinearLayout.LayoutParams(-1,-2));
        }
        Button locations=button(nav,"Servers",v->{favouritesOnly=false;recentOnly=false;countryFilter="";providerFilter="";searchTerm="";serverPage=0;right.setVisibility(View.VISIBLE);if(servers!=null)list();});
        Button fav=button(nav,"★ Favourites",v->{favouritesOnly=true;searchTerm="";serverPage=0;right.setVisibility(View.VISIBLE);if(servers!=null)list();});
        Button account=button(nav,"Settings",v->settings());
        for(Button b:new Button[]{locations,fav,account}){b.setTextSize(12);b.setPadding(dp(4),dp(compact?3:8),dp(4),dp(compact?3:8));if(compact){b.setMinHeight(dp(36));b.setMinimumHeight(dp(36));}nav.updateViewLayout(b,new LinearLayout.LayoutParams(0,-2,1));}
        right.setVisibility(compact?View.VISIBLE:View.GONE);
        if(compact)text(right,"Loading VPN locations…",16);
    }

    private boolean selectLast(){String last=prefs.getString("lastServerId","");if(servers!=null)for(int i=0;i<servers.length();i++){JSONObject item=servers.optJSONObject(i);if(item!=null&&last.equals(item.optString("id"))){selectedId=last;selectedName=item.optString("name");selectedLabel.setText(flag(item.optString("country"))+" "+selectedName);return true;}}return false;}
    private void chooseFilter(boolean country){TreeSet<String> values=new TreeSet<>();if(servers!=null)for(int i=0;i<servers.length();i++){JSONObject item=servers.optJSONObject(i);if(item!=null&&!item.optString(country?"country":"provider").isEmpty())values.add(item.optString(country?"country":"provider"));}ArrayList<String> options=new ArrayList<>();options.add("All");options.addAll(values);new android.app.AlertDialog.Builder(this).setTitle(country?"Country":"Provider").setItems(options.toArray(new String[0]),(d,i)->{if(country)countryFilter=i==0?"":options.get(i);else providerFilter=i==0?"":options.get(i);serverPage=0;list();}).show();}
    private void showExpiry(JSONObject info){expiry=info.isNull("expires_at")?0:info.optLong("expires_at",-1);lastAccountCheck=System.currentTimeMillis();if(expiryLabel!=null){long days=Math.max(0,(expiry-System.currentTimeMillis()/1000+86399)/86400);expiryLabel.setText(expiry<0?"Subscription unknown":expiry==0?"Subscription: no expiry":"Expires "+android.text.format.DateFormat.getDateFormat(this).format(new java.util.Date(expiry*1000))+" · "+days+" days left");expiryLabel.setTextColor(expiry>0&&days<=7?0xffffb34d:GOLD);if(expiry>0&&days<=7){String key="expiryWarning:"+prefs.getString("account","")+":"+expiry+":"+(days<=1?"urgent":"week");if(!prefs.getBoolean(key,false)){prefs.edit().putBoolean(key,true).apply();new android.app.AlertDialog.Builder(this).setTitle("Subscription expiry").setMessage("Your VPN subscription expires in "+days+" day(s). Contact your provider to renew.").setPositiveButton("OK",null).show();}}}}
    private void checkPublicIp(){new android.app.AlertDialog.Builder(this).setTitle("Check public IP").setMessage("This sends a request to api.ipify.org, which will see your current public IP.").setNegativeButton("Cancel",null).setPositiveButton("Check",(d,i)->runRequest(()->{javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)new java.net.URL("https://api.ipify.org?format=json").openConnection();c.setConnectTimeout(5000);c.setReadTimeout(5000);c.setInstanceFollowRedirects(false);try(java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream()))){String ip=new JSONObject(reader.readLine()).getString("ip");return ()->{ipLabel.setText("Public IP: "+ip);new android.app.AlertDialog.Builder(this).setTitle("Public IP").setMessage(ip).setPositiveButton("OK",null).show();};}finally{c.disconnect();}})).show();}
    private void settings(){
        right.setVisibility(View.VISIBLE);right.removeAllViews();text(right,"Settings",22);
        text(right,"Account: "+prefs.getString("account","Signed in"),14);
        if(expiryLabel!=null)text(right,expiryLabel.getText().toString(),14);
        button(right,"Check public IP",v->checkPublicIp());
        button(right,"Refresh VPN servers",v->refresh());
        button(right,"Android VPN settings",v->{try{startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));}catch(Exception e){message.setText("VPN settings unavailable on this device");}});
        CheckBox auto=new CheckBox(this);auto.setText("Auto-connect last server on launch");auto.setTextColor(GOLD);auto.setChecked(prefs.getBoolean("autoConnect",false));right.addView(auto);auto.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("autoConnect",c).apply());
        CheckBox retry=new CheckBox(this);retry.setText("Unlimited connection retries");retry.setTextColor(GOLD);retry.setChecked(prefs.getBoolean("retry",true));right.addView(retry);retry.setOnCheckedChangeListener((v,c)->prefs.edit().putBoolean("retry",c).apply());
        button(right,"Preferred protocol: "+prefs.getString("protocol","All"),v->new android.app.AlertDialog.Builder(this).setTitle("Preferred protocol").setItems(new String[]{"All","TCP","UDP"},(d,i)->{prefs.edit().putString("protocol",new String[]{"All","TCP","UDP"}[i]).apply();serverPage=0;settings();}).show());
        button(right,"Kill switch / Always-on VPN",v->{new android.app.AlertDialog.Builder(this).setTitle("Android VPN protection").setMessage("Where supported, select this VPN in Android settings, enable Always-on VPN and Block connections without VPN. Availability depends on your device.").setPositiveButton("Open settings",(d,i)->{try{startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));}catch(Exception e){message.setText("VPN settings unavailable");}}).setNegativeButton("Cancel",null).show();});
        button(right,"Split tunnelling",v->splitApps());
        button(right,"Connection diagnostics",v->new android.app.AlertDialog.Builder(this).setTitle("Connection diagnostics").setMessage(state.getText()+"\n"+stats.getText()+"\nLast state: "+lastState+"\nAccount checked: "+(lastAccountCheck==0?"Never":new java.util.Date(lastAccountCheck).toString())+"\nServers loaded: "+(servers==null?0:servers.length())+"\nLast refresh: "+(lastRefresh==0?"Never":new java.util.Date(lastRefresh).toString())).setPositiveButton("Close",null).show());
        button(right,"App information",v->{String version="Unknown";try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}new android.app.AlertDialog.Builder(this).setTitle("Gilded World VPN").setMessage("Version "+version+"\nOpenVPN for Android · GPLv2").setPositiveButton("Close",null).show();});
        button(right,"Back to servers",v->{if(servers==null)refresh();else list();});
        button(right,"Sign out",v->signOut());
        if(!compactDashboard())screen.post(()->screen.smoothScrollTo(0,right.getTop()));
    }

    private void splitApps(){
        Intent launcher=new Intent(Intent.ACTION_MAIN);launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        java.util.List<android.content.pm.ResolveInfo> apps=getPackageManager().queryIntentActivities(launcher,0);
        java.util.LinkedHashMap<String,String> choices=new java.util.LinkedHashMap<>();
        for(android.content.pm.ResolveInfo app:apps){String pkg=app.activityInfo.packageName;if(!pkg.equals(getPackageName()))choices.put(pkg,app.loadLabel(getPackageManager()).toString());}
        String[] packages=choices.keySet().toArray(new String[0]);String[] labels=choices.values().toArray(new String[0]);
        Set<String> excluded=new HashSet<>(prefs.getStringSet("excludedApps",Collections.emptySet()));boolean[] checked=new boolean[packages.length];
        for(int i=0;i<packages.length;i++)checked[i]=excluded.contains(packages[i]);
        new android.app.AlertDialog.Builder(this).setTitle("Exclude apps from VPN (next connection)").setMultiChoiceItems(labels,checked,(d,i,c)->{if(c)excluded.add(packages[i]);else excluded.remove(packages[i]);}).setPositiveButton("Save",(d,i)->prefs.edit().putStringSet("excludedApps",excluded).apply()).setNegativeButton("Cancel",null).show();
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
            JSONObject account=client.heartbeat(token);
            JSONArray results = client.servers(token).getJSONArray("servers");
            return () -> { showExpiry(account); servers = results; lastRefresh=System.currentTimeMillis(); serverPage=0; boolean found=false; for(int i=0;i<servers.length();i++){JSONObject item=servers.optJSONObject(i);if(item!=null && item.optString("id").equals(selectedId)){found=true;selectedName=item.optString("name");selectedLabel.setText(flag(item.optString("country"))+"  "+item.optString("country")+" · "+selectedName);break;}} if(!found && !VpnStatus.isVPNActive()){selectedId=null;selectedName=null;selectedLabel.setText("Choose a location");} right.setVisibility(View.VISIBLE);list();message.setText("Server list refreshed"); if(startupConnect){startupConnect=false;if(prefs.getBoolean("autoConnect",false)&&!VpnStatus.isVPNActive()){String last=prefs.getString("lastServerId","");for(int i=0;i<servers.length();i++){JSONObject item=servers.optJSONObject(i);if(item!=null&&last.equals(item.optString("id"))){selectedId=last;selectedName=item.optString("name");selectedLabel.setText(flag(item.optString("country"))+" "+selectedName);connect(selectedId,selectedName);break;}}}} };
        });
    }

    private void list() {
        right.removeAllViews();
        text(right,favouritesOnly?"Favourite locations":"VPN locations",compactDashboard()?15:24);
        button(right,"↻ Refresh servers",v->refresh());
        if(lastRefresh>0)text(right,"Updated "+android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(lastRefresh)),12);
        EditText search=input("Search country or provider",InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setText(searchTerm);
        button(right,"Search",v->{searchTerm=search.getText().toString().trim().toLowerCase(Locale.ROOT);serverPage=0;list();});
        LinearLayout filters=new LinearLayout(this);right.addView(filters,-1,-2);Button countries=button(filters,countryFilter.isEmpty()?"Country":countryFilter,v->chooseFilter(true));Button providers=button(filters,providerFilter.isEmpty()?"Provider":providerFilter,v->chooseFilter(false));for(Button b:new Button[]{countries,providers})filters.updateViewLayout(b,new LinearLayout.LayoutParams(0,-2,1));
        button(right,recentOnly?"Show all servers":"Recent connections",v->{recentOnly=!recentOnly;serverPage=0;list();});
        if(servers.length()==0)text(right,"No servers available",16);
        LinearLayout entries=right;
        if(tvLandscape()){ScrollView inner=new ScrollView(this);inner.setFillViewport(false);inner.setNestedScrollingEnabled(true);GradientDrawable border=new GradientDrawable();border.setColor(0xb008080a);border.setCornerRadius(dp(12));border.setStroke(dp(1),0xffb18b49);inner.setBackground(border);entries=new LinearLayout(this);entries.setOrientation(LinearLayout.VERTICAL);entries.setPadding(dp(3),dp(3),dp(3),dp(3));inner.addView(entries,new ScrollView.LayoutParams(-1,-2));right.addView(inner,new LinearLayout.LayoutParams(-1,dp(Math.max(100,Math.min(290,getResources().getConfiguration().screenHeightDp-200)))));}
        int matched=0;
        for (boolean favourite : new boolean[]{true,false}) {
            for (int i=0; i<servers.length(); i++) {
                JSONObject item = servers.optJSONObject(i);
                String id = item.optString("id"), name = item.optString("name");
                if(!countryFilter.isEmpty()&&!countryFilter.equals(item.optString("country")))continue;
                if(!providerFilter.isEmpty()&&!providerFilter.equals(item.optString("provider")))continue;
                if(recentOnly&&!prefs.getStringSet("recentServers",Collections.emptySet()).contains(id))continue;
                String key = "star:"+endpoint+"/"+id+"/"+name;
                if (prefs.getBoolean(key,false)!=favourite || (favouritesOnly && !favourite)) continue;
                if (!(item.optString("country")+" "+name+" "+item.optString("provider")).toLowerCase(Locale.ROOT).contains(searchTerm)) continue;
                String protocol=prefs.getString("protocol","All");String descriptor=(item.optString("protocol")+" "+name).toLowerCase(Locale.ROOT);if(!protocol.equals("All")&&!descriptor.contains(protocol.toLowerCase(Locale.ROOT)))continue;
                int position=matched++; if(position<serverPage*pageSize() || position>=(serverPage+1)*pageSize())continue;
                LinearLayout row = new LinearLayout(this);
                entries.addView(row,-1,-2);
                Button b = button(row,flag(item.optString("country"))+" "+item.optString("country")+"   ·   "+name+"\n"+item.optString("provider"),
                        v -> { selectedId=id; selectedName=name; selectedLabel.setText(flag(item.optString("country"))+"  "+item.optString("country")+" · "+name); message.setText("Location selected. Press the power button to connect."); if(!compactDashboard()){right.setVisibility(View.GONE); screen.smoothScrollTo(0,0);} power.requestFocus(); });
                b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                if(compactDashboard()){b.setTextSize(12);b.setMaxLines(3);b.setEllipsize(android.text.TextUtils.TruncateAt.END);}
                row.updateViewLayout(b,new LinearLayout.LayoutParams(0,-2,1));
                Button star = button(row,favourite?"★":"☆",v -> {
                    prefs.edit().putBoolean(key,!favourite).apply();
                    list();
                });
                star.setContentDescription((favourite?"Unfavourite ":"Favourite ")+name);
                row.updateViewLayout(star,new LinearLayout.LayoutParams(dp(compactDashboard()?40:58),-2));
                row.setPadding(0,dp(compactDashboard()?1:4),0,dp(compactDashboard()?1:4));
            }
        }
        if(matched==0)text(right,"No matching locations",14);
        LinearLayout paging=right;
        if(tvLandscape()){paging=new LinearLayout(this);paging.setOrientation(LinearLayout.HORIZONTAL);right.addView(paging,-1,-2);}
        if(serverPage>0){Button prev=button(paging,"Previous page",v->{serverPage--;list();});if(tvLandscape())paging.updateViewLayout(prev,new LinearLayout.LayoutParams(0,-2,1));}
        if(matched>(serverPage+1)*pageSize()){Button next=button(paging,"Next page",v->{serverPage++;list();});if(tvLandscape())paging.updateViewLayout(next,new LinearLayout.LayoutParams(0,-2,1));}
        if(matched>0)text(right,"Page "+(serverPage+1)+" of "+((matched+pageSize()-1)/pageSize()),12);
    }

    private String flag(String country) {
        String c=country.trim();
        if(c.equalsIgnoreCase("UK")||c.equalsIgnoreCase("United Kingdom"))c="GB";
        if(c.equalsIgnoreCase("USA")||c.equalsIgnoreCase("United States"))c="US";
        if(c.length()!=2)for(String iso:Locale.getISOCountries())if(new Locale("",iso).getDisplayCountry(Locale.ENGLISH).equalsIgnoreCase(c)){c=iso;break;}
        c=c.toUpperCase(Locale.ROOT);
        if(!Arrays.asList(Locale.getISOCountries()).contains(c))return "🏳";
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
            profile.mConnectRetryMax = prefs.getBoolean("retry",true)?"-1":"3";
            profile.mAllowedAppsVpnAreDisallowed=true;
            profile.mAllowedAppsVpn=new HashSet<>(prefs.getStringSet("excludedApps",Collections.emptySet()));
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
        prefs.edit().putString("server",pending.mName).putString("lastServerId",selectedId).apply();
        try {
            ProfileManager.getInstance(this);
            ProfileManager.setTemporaryProfile(this,pending);
            VPNLaunchHelper.startOpenVpn(pending,this,"Gilded World",true);
        } catch (RuntimeException error) {
            message.setText("Unable to save an encrypted profile or start the VPN service.");
        }
        pending = null;
    }

    @Override public void onBackPressed(){if(token!=null&&VpnStatus.isVPNActive()){new android.app.AlertDialog.Builder(this).setTitle("VPN is active").setMessage("Leave the app with VPN running?").setPositiveButton("Leave",(d,i)->finish()).setNegativeButton("Stay",null).show();}else super.onBackPressed();}
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request==42 && result==RESULT_OK) launch();
        else if(request==42) { pending=null; message.setText("VPN permission required"); }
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
    @Override public void onDestroy() { clock.removeCallbacks(tick); clock.removeCallbacks(accountTick); worker.shutdownNow(); super.onDestroy(); }
    @Override public void setConnectedVPN(String uuid) {}
    @Override public void updateState(String code,String log,int res,ConnectionStatus level,Intent intent) {
        runOnUiThread(() -> {
            lastState=code; connecting=level==ConnectionStatus.LEVEL_START||level==ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED||level==ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET;
            if(ipLabel!=null && level!=ConnectionStatus.LEVEL_CONNECTED)ipLabel.setText("Public IP: check in Settings");
            String label = res>0 ? getString(res) : code;
            if (level==ConnectionStatus.LEVEL_CONNECTED) label += "  ·  "+prefs.getString("server","");
            if(level==ConnectionStatus.LEVEL_CONNECTED){if(connectedSince==0){connectedSince=android.os.SystemClock.elapsedRealtime();String last=prefs.getString("lastServerId","");if(!last.isEmpty()){Set<String> recent=new HashSet<>(prefs.getStringSet("recentServers",Collections.emptySet()));recent.add(last);prefs.edit().putStringSet("recentServers",recent).apply();}}}else if(!VpnStatus.isVPNActive())connectedSince=0;
            state.setText(label);
            state.setTextColor(level==ConnectionStatus.LEVEL_CONNECTED ? 0xff35d07f : (VpnStatus.isVPNActive()?GOLD:0xffff7777));
            disconnect.setVisibility(View.GONE);
            if(power!=null)power.setText(VpnStatus.isVPNActive()?"STOP":"CONNECT");
        });
    }
    @Override public void updateByteCount(long in,long out,long di,long dout) {
        runOnUiThread(() -> stats.setText(String.format(Locale.getDefault(),
                "↓ %.2f MiB  ↑ %.2f MiB\n↓ %.1f KiB/s  ↑ %.1f KiB/s",in/1048576d,out/1048576d,di/2048d,dout/2048d)));
    }
}
