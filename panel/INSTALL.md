# Gilded World VPN 1.0 management

1. Enable HTTPS, PHP 8.2 or later, PDO SQLite, sodium, sessions and Zip on your cPanel domain. Disable display_errors. Allow up to 16 MB uploads and a larger post_max_size. Use a dedicated PHP account.
2. Extract the panel directory under public_html. Create a private directory outside every web root with mode 0700, writable by the hosting account.
3. Configure these PHP environment variables through your host. Apache SetEnv works only on hosts that pass it through to PHP. Never store keys in a downloadable file.

   * GILDED_DB is the absolute path to a new file, e.g. /home/ACCOUNT/private/gilded.sqlite.
   * GILDED_SETUP_SECRET is a one-time value generated with `openssl rand -hex 32`.
   * GILDED_KEY is a separate secret generated with `openssl rand -base64 32`. Back it up separately. Changing it makes saved credentials and profiles unreadable.

4. Visit setup.php over HTTPS, supply the setup secret, choose an administrator username (3–64 letters, digits, dots, hyphens or underscores) and password (12–72 bytes). Remove the setup secret and setup.php after setup. Existing branch databases already containing all schema.sql tables can be backed up and reused. Reimport legacy profiles for encrypted storage.
5. Open login.php and create a provider. Saving the same provider name replaces its credentials. Only upload trusted, self-contained OpenVPN files. ZIP files may have at most 250 entries, 1 MB per profile and 16 MB total. ZIP labels use filenames. Use a country label such as International for mixed archives.
6. For testing only, use the current VPNBook credentials at https://www.vpnbook.com/freevpn/openvpn and import the separate test ZIP. Credentials rotate. Check provider terms before redistribution or commercial use.
7. Create a customer. In the Android app replace https://yourpanelhere.com with your HTTPS directory URL, e.g. https://example.org/panel. Ensure PHP receives the Authorization header (Apache CGIPassAuth On where supported). Sign in, choose a server, then accept Android VPN permission.

Sessions occupy a device slot until logout, revocation or the 24-hour session timeout. Editing a customer revokes their sessions. The service checks every minute and disconnects on rejection or three consecutive network failures. Disabling a server or provider prevents new downloads. Revoke customer sessions for active connections. Keep the panel reachable from VPN exit networks.

The API supplies the selected profile and its provider credentials to the signed-in device over HTTPS. A user controlling that device can extract them. Use separate provider accounts and server-side enforcement where required. Panel revocation cannot invalidate copied credentials on third-party infrastructure.
