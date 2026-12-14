# Gilded World VPN 1.0 · cPanel PHP 8.2

## Updating an existing panel

Back up the existing directory and SQLite storage. Extract the contents of the update ZIP directly inside your existing panel directory, replacing matching files. Keep gw-data and any external database and key intact. Do not run setup again. Sign in at login.php. The first administrator dashboard load adds missing providers. Existing providers keep their credentials, state and profiles. Use Restore missing profiles to load any missing entries for an existing provider.

## New installation

1. Select PHP 8.2 in cPanel. Enable PDO SQLite, Sodium, sessions and Zip. Use HTTPS and disable display_errors.
2. Create public_html/panel in File Manager. Temporarily protect it with cPanel Directory Privacy before extracting files. The first visitor who completes setup becomes administrator.
3. Extract the ZIP into public_html so the files are directly in public_html/panel. Open https://example.org/panel/ using your own domain.
4. Choose your administrator username and password and click Create administrator. Setup locks automatically. Sign in and remove Directory Privacy so the Android app can reach the API.
5. No environment variables, database creation or manual encryption keys are needed. The installer prefers private storage outside the site. On restricted cPanel accounts it automatically creates a protected gw-data folder inside the panel. This fallback requires Apache or LiteSpeed with .htaccess access rules enabled. Back up the entire storage directory including hidden files. Keep the same installation path when updating. Existing installations using custom hosting variables should retain those settings.
6. Under VPN providers, open Edit credentials on the appropriate card. Save the provider's manual OpenVPN username and password and select Enable for customers. These credentials can differ from the website login. Blank passwords keep the previous password for the same username. Use an additional custom provider name for a second account.
7. Each bundled provider has its own ZIP download and restore button. Upload other trusted OVPN files or ZIPs on the relevant provider card. Files can be up to 16 MB subject to hosting limits. ZIP limits are 2,000 entries, 1 MB per profile and 24 MB unpacked. ZIP imports skip existing server names within that provider. The country defaults to the folder label. For one profile, set a country or use International. Edit a listed server to replace its configuration. Only override endpoints when compatible with the provider's certificates.
8. Create a customer. In the Android app replace https://yourpanelhere.com with your HTTPS directory URL, e.g. https://example.org/panel. Ensure PHP receives the Authorization header (Apache CGIPassAuth On where supported). Sign in, choose a server, then accept Android VPN permission.

Sessions occupy a device slot until logout, revocation or the 24-hour session timeout. Editing a customer revokes their sessions. The service checks every minute and disconnects on rejection or three consecutive network failures. Disabling a server or provider prevents new downloads. Revoke customer sessions for active connections. Keep the panel reachable from VPN exit networks.

The API supplies the selected profile and its provider credentials to the signed-in device over HTTPS. A user controlling that device can extract them. Use separate provider accounts and server-side enforcement where required. Panel revocation cannot invalidate copied credentials on third-party infrastructure.

## Included archives

- Surfshark has 284 profiles from https://my.surfshark.com/vpn/api/v1/server/configurations
- VPNBook has 40 test profiles from https://www.vpnbook.com/freevpn/openvpn including their shared test keys. Use the current rotating credentials.
- NordVPN has 312 selected profiles from https://downloads.nordcdn.com/configs/archives/servers/ovpn.zip covering one OpenVPN 2.6 configuration per country prefix and transport.
- Private Internet Access has 166 profiles from https://www.privateinternetaccess.com/openvpn/openvpn.zip

Other provider cards are templates. Add your own permitted provider files and service credentials. A profile is not a subscription. Confirm provider permissions before commercial use. Keep the packs directory and .htaccess file together. The authenticated download button serves each archive. PHP Zip is required for preloading and restoration.
