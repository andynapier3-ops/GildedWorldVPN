<?php
function vaultKey(): string {
    $key = base64_decode(getenv('GILDED_KEY') ?: '', true);
    if (strlen($key) !== SODIUM_CRYPTO_SECRETBOX_KEYBYTES) throw new DomainException('Configure GILDED_KEY first.');
    return $key;
}
function seal(string $value): string {
    $nonce = random_bytes(SODIUM_CRYPTO_SECRETBOX_NONCEBYTES);
    return base64_encode($nonce.sodium_crypto_secretbox($value, $nonce, vaultKey()));
}
function unseal(string $value): string {
    $data = base64_decode($value, true);
    $plain = sodium_crypto_secretbox_open(substr($data,24), substr($data,0,24), vaultKey());
    if ($plain === false) throw new RuntimeException('Invalid key or damaged record');
    return $plain;
}
function importProfiles(array $file, int $providerId, string $country, string $label): void {
    $provider = q('SELECT name FROM providers WHERE id=?',[$providerId])->fetchColumn();
    if (!$provider || !$country || $file['error'] || !is_uploaded_file($file['tmp_name']) || $file['size']>16000000)
        throw new DomainException('Choose a provider, country and file up to 16 MB.');
    $profiles = [];
    $ext = strtolower(pathinfo($file['name'], PATHINFO_EXTENSION));
    if ($ext === 'zip') {
        $zip = new ZipArchive();
        if ($zip->open($file['tmp_name']) !== true || $zip->numFiles>250)
            throw new DomainException('Invalid archive or more than 250 entries.');
        $total = 0;
        for ($i=0; $i<$zip->numFiles; $i++) {
            $entry = $zip->statIndex($i);
            if (!preg_match('/\.ovpn$/iD',$entry['name'])) continue;
            if ($entry['size']>1000000 || ($total+=$entry['size'])>16000000)
                throw new DomainException('Unpacked files exceed limits.');
            $profiles[] = [pathinfo($entry['name'],PATHINFO_FILENAME),$zip->getFromIndex($i,1000001)];
        }
        $zip->close();
    } elseif ($ext==='ovpn') {
        $profiles[] = [$label ?: pathinfo($file['name'],PATHINFO_FILENAME),file_get_contents($file['tmp_name'])];
    }
    if (!$profiles) throw new DomainException('No OVPN files found.');
    foreach ($profiles as [$name,$config]) {
        if (!$config || strlen($config)>1000000 || !preg_match('//u',$config.$name) || str_contains($config,"\0")
            || !preg_match('/^\s*remote\s+\S+/mi',$config)
            || preg_match('/^\s*(?:--)?(?:up|down|plugin|script-security|management|route-up|ipchange|config)\b/mi',$config))
            throw new DomainException('Invalid or unsupported OVPN file. Import cancelled.');
        q('INSERT INTO servers(name,country,provider,provider_id,config) VALUES(?,?,?,?,?)',
          [$name,$country,$provider,$providerId,'sealed:'.seal($config)]);
    }
}
