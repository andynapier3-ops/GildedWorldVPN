<?php
function vaultKey(): string {
    return storageKey(databasePath());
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
function plainProfile(string $value): string {
    return str_starts_with($value,'sealed:') ? unseal(substr($value,7)) : $value;
}
function storeServer(int $providerId,string $name,string $country,string $config,int $id=0): void {
    $provider=q('SELECT name FROM providers WHERE id=?',[$providerId])->fetchColumn();
    if (!$provider || !$country || !$name) throw new DomainException('Choose a provider and enter a name and country.');
    if (!$config || strlen($config)>1000000 || !preg_match('//u',$config.$name.$country) || str_contains($config,"\0")
        || !preg_match('/^\s*remote\s+\S+/mi',$config)
        || preg_match('/^\s*(?:--)?(?:up|down|plugin|script-security|management|route-up|ipchange|config)\b/mi',$config))
        throw new DomainException("Invalid or unsupported profile $name. No changes saved.");
    $values=[$name,$country,$provider,$providerId,'sealed:'.seal($config)];
    if ($id) q('UPDATE servers SET name=?,country=?,provider=?,provider_id=?,config=? WHERE id=?',[...$values,$id]);
    else q('INSERT INTO servers(name,country,provider,provider_id,config) VALUES(?,?,?,?,?)',$values);
}
function importArchive(string $path,int $providerId,string $country): int {
    if (!class_exists('ZipArchive')) throw new DomainException('Enable the PHP Zip extension in cPanel to import archives.');
    $zip=new ZipArchive();
    if ($zip->open($path)!==true || $zip->numFiles>2000)
        throw new DomainException('Invalid archive or more than 2,000 entries. Use a smaller provider ZIP.');
    $names=existingNames($providerId);
    $total=$added=$found=0;
    try {
        for ($i=0;$i<$zip->numFiles;$i++) {
            $entry=$zip->statIndex($i);
            if (!preg_match('/\.ovpn$/iD',$entry['name'])) continue;
            $found++;
            if ($entry['size']>1000000 || ($total+=$entry['size'])>24000000)
                throw new DomainException('Use a smaller ZIP. Unpacked limit is 24 MB and 1 MB per profile.');
            $name=pathinfo($entry['name'],PATHINFO_FILENAME);
            if (isset($names[$name])) continue;
            $folder=basename(dirname($entry['name']));
            $location=$country ?: (in_array($folder,['.','..',''])?'International':$folder);
            storeServer($providerId,$name,$location,(string)$zip->getFromIndex($i,1000001));
            $names[$name]=true;
            $added++;
        }
    } finally { $zip->close(); }
    if (!$found) throw new DomainException('No OVPN files found.');
    return $added;
}
function importProfiles(array $file,int $providerId,string $country,string $label): int {
    if (!$file || $file['error'] || !is_uploaded_file($file['tmp_name']) || $file['size']>16000000)
        throw new DomainException('Choose an OVPN or ZIP within your hosting upload limit (maximum 16 MB).');
    $ext=strtolower(pathinfo($file['name'], PATHINFO_EXTENSION));
    if ($ext==='zip') return importArchive($file['tmp_name'],$providerId,$country);
    if ($ext!=='ovpn') throw new DomainException('Choose a .zip or .ovpn file.');
    storeServer($providerId,$label ?: pathinfo($file['name'],PATHINFO_FILENAME),$country ?: 'International',file_get_contents($file['tmp_name']));
    return 1;
}
