#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
unset GILDED_DB GILDED_KEY GILDED_SETUP_SECRET
mkdir "$tmp/public_html"
cp -r panel "$tmp/public_html/panel"
mkdir "$tmp/sessions"
echo '<?php $_SERVER["HTTPS"]="on";' >"$tmp/sessions/local.php"
options=()
if [[ ${RESTRICTED:-0} == 1 ]]; then
    options=(-d "open_basedir=$tmp/public_html/panel:$tmp/sessions" -d "upload_tmp_dir=$tmp/sessions")
fi
php "${options[@]}" -d session.save_path="$tmp/sessions" -d auto_prepend_file="$tmp/sessions/local.php" -S 127.0.0.1:18765 -t "$tmp/public_html/panel" >"$tmp/log" 2>&1 &
pid=$!
trap 'kill "$pid" || true' EXIT
sleep 1
base=http://localhost:18765
request() {
    code=$(curl -sS -b "$tmp/c" -c "$tmp/c" -o "$tmp/out" -w '%{http_code}' "$base/$1" "${@:3}")
    if [ "$code" != "$2" ]; then echo "$1 expected $2 got $code"; tail "$tmp/log"; exit 1; fi
}
csrf() { grep -o 'name="csrf" value="[^"]*' "$tmp/out" |head -1|cut -d'"' -f4; }
request index.php 302
request setup.php 403 -d username=admin
request setup.php 200
! grep -q 'name="secret"' "$tmp/out"
request setup.php 302 -d "username=admin&password=testPassword12&csrf=$(csrf)"
GILDED_DB=$(find "$tmp" -name panel.sqlite)
if [[ ${RESTRICTED:-0} == 1 ]]; then
    grep -q 'Require all denied' "$tmp/public_html/panel/gw-data/.htaccess"
    request gw-data/ 403
else
    test -d "$tmp/.gilded-world"
fi
test -s "$GILDED_DB.key"
request setup.php 404
request login.php 200
request login.php 302 -d "csrf=$(csrf)&username=admin&password=testPassword12"
request index.php 200
key=$(csrf)
grep -q '284 profiles' "$tmp/out"
request index.php 403 -d action=logout
admin() { request index.php 302 -d "csrf=$key&action=$1"; }
admin 'add_user&username=alice&password=customer1&devices=1'
admin 'provider&name=Book&account=sample&secret=secret123&enabled=1'
dbvalue() { php -r 'echo (new PDO("sqlite:".$argv[1]))->query($argv[2])->fetchColumn();' "$GILDED_DB" "$1"; }
book=$(dbvalue "SELECT id FROM providers WHERE name='Book'")
test "$(dbvalue 'SELECT COUNT(*) FROM servers')" = 802
printf 'client\nremote test.invalid 443\nauth-user-pass\n' >"$tmp/test.ovpn"
(cd "$tmp"; zip -q test.zip test.ovpn)
for ext in ovpn zip;do
request index.php 302 -F csrf="$key" -F action=import -F name=London -F country=UK -F provider="$book" -F config=@"$tmp/test.$ext"
done
if grep -aqE 'secret123|test.invalid' "$GILDED_DB"; then exit 1; fi
login() { request api.php?action=login "$1" -d "{\"username\":\"alice\",\"password\":\"customer1\",\"device_id\":\"0123456789abcdef$2\"}"; }
login 200 a
token=$(cut -d'"' -f4 "$tmp/out")
login 409 b
server=$(dbvalue "SELECT id FROM servers WHERE name='London'")
api() { request "api.php?action=$1" "$2" -H "Authorization: Bearer $token" -d "{\"server_id\":$server}"; }
api servers 200
grep -q 'London.*test' "$tmp/out"
api profile 200
grep -q secret123 "$tmp/out"
if [ -n "${VPNBOOK_ZIP:-}" ]; then
    request index.php 302 -F csrf="$key" -F action=import -F name= -F country=International -F provider="$book" -F config=@"$VPNBOOK_ZIP"
    api servers 200
    [ "$(grep -o 'International' "$tmp/out" |wc -l)" -eq 40 ]
fi
admin "provider_toggle&id=$book"
api profile 404
api heartbeat 200
admin 'revoke&id=1'
api heartbeat 401
admin 'toggle&id=1'
login 401 a
admin 'toggle&id=1'
admin 'edit&id=1&username=alice&expiry=2020-02-01&devices=3'
login 401 a
admin 'admin&current=testPassword12&username=newadmin&password=changedPassword12'
request index.php 302
request login.php 200
request login.php 302 -d "csrf=$(csrf)&username=newadmin&password=changedPassword12"
echo 'Panel smoke tests passed'
