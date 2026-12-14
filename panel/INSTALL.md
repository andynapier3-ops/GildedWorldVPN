# Gilded World VPN 1.0 · cPanel PHP 8.2

1. Select PHP 8.2 in cPanel. Enable PDO SQLite, Sodium, sessions and Zip. Use HTTPS and disable display_errors.
2. Create public_html/panel in File Manager. Temporarily protect it with cPanel Directory Privacy before extracting files. The first visitor who completes setup becomes administrator.
3. Extract the ZIP into public_html so the files are directly in public_html/panel. Open https://example.org/panel/ using your own domain.
4. Choose your administrator username and password and click Create administrator. Setup locks automatically. Sign in and remove Directory Privacy so the Android app can reach the API.
5. No environment variables, database creation or manual encryption keys are needed. The installer prefers private storage outside the site. On restricted cPanel accounts it automatically creates a protected gw-data folder inside the panel. This fallback requires Apache or LiteSpeed with .htaccess access rules enabled. Back up the entire storage directory including hidden files. Keep the same installation path when updating. Existing installations using custom hosting variables should retain those settings.
6. Create a provider. Saving the same name updates its credentials. Upload only trusted, self-contained OVPN files. ZIP imports support 250 entries, 1 MB per profile and 16 MB total. Set PHP upload_max_filesize and post_max_size accordingly. Use International for mixed-country archives.
7. For testing only, use the current VPNBook credentials at https://www.vpnbook.com/freevpn/openvpn and import the separate test ZIP. Credentials rotate. Check provider terms before redistribution or commercial use.
8. Create a customer. In the Android app replace https://yourpanelhere.com with your HTTPS directory URL, e.g. https://example.org/panel. Ensure PHP receives the Authorization header (Apache CGIPassAuth On where supported). Sign in, choose a server, then accept Android VPN permission.

Sessions occupy a device slot until logout, revocation or the 24-hour session timeout. Editing a customer revokes their sessions. The service checks every minute and disconnects on rejection or three consecutive network failures. Disabling a server or provider prevents new downloads. Revoke customer sessions for active connections. Keep the panel reachable from VPN exit networks.

The API supplies the selected profile and its provider credentials to the signed-in device over HTTPS. A user controlling that device can extract them. Use separate provider accounts and server-side enforcement where required. Panel revocation cannot invalidate copied credentials on third-party infrastructure.
