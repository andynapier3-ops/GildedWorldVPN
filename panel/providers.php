<?php
const PACKS = [
    'Surfshark'=>'Use the service username and password from Manual setup → OpenVPN.',
    'VPNBook'=>'Use vpnbook and the current rotating password from VPNBook.',
    'NordVPN'=>'Use the service credentials from Nord Account → Manual setup.',
    'Private Internet Access'=>'Enter the OpenVPN credentials supplied by PIA.'
];
const TEMPLATES = ['ExpressVPN','Proton VPN','IPVanish','CyberGhost','PureVPN','Windscribe','VyprVPN','AirVPN','TorGuard'];
function packPath(string $name): string {
    if (!isset(PACKS[$name])) throw new DomainException('Unknown provider archive.');
    return __DIR__.'/packs/'.str_replace(' ','-',$name).'.zip';
}
function existingNames(int $provider): array {
    return array_fill_keys(q('SELECT name FROM servers WHERE provider_id=?',[$provider])->fetchAll(PDO::FETCH_COLUMN),true);
}
function seedProviders(): void {
    global $db;
    $db->exec('CREATE TABLE IF NOT EXISTS panel_updates(version TEXT PRIMARY KEY)');
    if (q("SELECT 1 FROM panel_updates WHERE version='packs-1'")->fetchColumn()) return;
    $db->beginTransaction();
    try {
        if (q("INSERT OR IGNORE INTO panel_updates VALUES('packs-1')")->rowCount()) {
            foreach (array_merge(array_keys(PACKS),TEMPLATES) as $name) {
                if (q('SELECT id FROM providers WHERE name=? COLLATE NOCASE',[$name])->fetchColumn()) continue;
                q('INSERT INTO providers(name,enabled) VALUES(?,0)',[$name]);
                $id=(int)$db->lastInsertId();
                if (isset(PACKS[$name]) && class_exists('ZipArchive') && is_file(packPath($name)))
                    importArchive(packPath($name),$id,'');
            }
        }
        $db->commit();
    } catch (Throwable $e) {
        $db->rollBack();
        throw $e;
    }
}
function saveProvider(int $id): void {
    $old=$id?q('SELECT * FROM providers WHERE id=?',[$id])->fetch():null;
    $name=$old['name']??trim($_POST['name']??'');
    $account=trim($_POST['account']??'');
    $password=$_POST['secret']??'';
    if (!$name || strlen($name)>90 || preg_match('/[\r\n\x00]/',$name.$account.$password))
        throw new DomainException('Check provider name and credentials.');
    if (!$old && q('SELECT id FROM providers WHERE name=? COLLATE NOCASE',[$name])->fetchColumn())
        throw new DomainException('Provider already listed. Use its Edit credentials form.');
    if ($account!=='' && $password==='' && !empty($old['credentials_encrypted'])) {
        $saved=json_decode(unseal($old['credentials_encrypted']),true);
        if ($account===$saved['username']) $password=$saved['password'];
    }
    if (!$account || $password==='') {
        if ($account || $password!=='' || isset(PACKS[$name]) || empty($_POST['certificate']))
            throw new DomainException('Enter the provider’s OpenVPN username and password.');
    }
    $data=seal(json_encode(['username'=>$account,'password'=>$password],JSON_THROW_ON_ERROR));
    if ($old) {
        q('UPDATE providers SET credentials_encrypted=?, enabled=? WHERE id=?',
          [$data,isset($_POST['enabled'])?1:0,$id]);
    } else {
        q('INSERT INTO providers(name,credentials_encrypted,enabled) VALUES(?,?,?)',[$name,$data,isset($_POST['enabled'])?1:0]);
    }
}
function endpoint(string $config): array {
    preg_match('/^remote[ \t]+(\S+)(?:[ \t]+(\d+))?(?:[ \t]+(\S+))?/mi',$config,$remote);
    preg_match('/^proto[ \t]+(\S+)/mi',$config,$proto);
    return [$remote[1]??'', $remote[2]??'', $remote[3]??$proto[1]??''];
}
function editServer(int $id): void {
    $old=$id?q('SELECT * FROM servers WHERE id=?',[$id])->fetch():null;
    $config=trim($_POST['ovpn']??'');
    if (!$config && $old) $config=plainProfile($old['config']);
    $host=trim($_POST['host']??'');
    $port=trim($_POST['port']??'');
    $proto=$_POST['protocol']??'';
    if ($host || $port!=='' || $proto) {
        if (!preg_match('/^[a-z0-9.:-]+$/iD',$host) || !preg_match('/^[0-9]+$/D',$port) || (int)$port<1 || (int)$port>65535 ||
            !in_array($proto,['tcp','tcp-client','udp','udp4','udp6','tcp4-client','tcp6-client'],true))
            throw new DomainException('Specify a valid host, protocol and port from 1 to 65535.');
        if (!$config) {
            $ca=trim($_POST['ca']??'');
            if (!str_contains($ca,'-----BEGIN CERTIFICATE-----') || !str_contains($ca,'-----END CERTIFICATE-----'))
                throw new DomainException('Paste the provider CA certificate or the complete .ovpn configuration.');
            $config="client\ndev tun\nnobind\npersist-key\npersist-tun\nremote-cert-tls server\nauth-user-pass\n<ca>\n$ca\n</ca>\n";
        }
        $config=preg_replace('/^[ \t]*(?:remote|proto)[ \t]+.*$/mi','',$config);
        $config="proto $proto\nremote $host $port\n".$config;
    }
    storeServer((int)$_POST['provider'],trim($_POST['name']),trim($_POST['country']),$config,$id);
}
