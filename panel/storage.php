<?php
declare(strict_types=1);

function databasePath(): string {
    // Keep installed databases working when upgrading the previous panel.
    $existing = getenv('GILDED_DB');
    if ($existing) return $existing;
    $local = __DIR__.'/gw-data';
    $folders = glob($local.'/store-*', GLOB_ONLYDIR);
    if ($folders) return $folders[0].'/panel.sqlite';

    $parts = explode('/public_html/', __DIR__.'/', 2);
    $home = count($parts) === 2 ? $parts[0] : getenv('HOME');
    $root = @realpath($_SERVER['DOCUMENT_ROOT'] ?? '');
    $home = $home ? @realpath($home) : false;
    if ($root && $home && !str_starts_with($home.'/', $root.'/')) {
        $dir = $home.'/.gilded-world/'.substr(hash('sha256', __DIR__),0,24);
        if (@is_file($dir.'/panel.sqlite') || @is_writable($dir) ||
            (!@is_dir($dir) && @is_writable(dirname($dir))) ||
            (!@is_dir(dirname($dir)) && @is_writable($home))) {
            return $dir.'/panel.sqlite';
        }
    }
    // Only the installer creates storage. GET requests must work before it exists.
    return '';
}

function createLocalStorage(): string {
    $dir = __DIR__.'/gw-data';
    if (!is_dir($dir) && !@mkdir($dir,0700) && !is_dir($dir)) throw new RuntimeException();
    $lock = fopen($dir.'/.lock','c');
    if (!$lock || !flock($lock,LOCK_EX)) throw new RuntimeException();
    try {
        $rules = "Require all denied\n";
        if (file_put_contents($dir.'/.htaccess',$rules)!==strlen($rules) ||
            !file_put_contents($dir.'/index.php','<?php http_response_code(403); exit;'))
            throw new RuntimeException();
        $folders = glob($dir.'/store-*', GLOB_ONLYDIR);
        if ($folders === false) throw new RuntimeException();
        $store = $folders[0] ?? $dir.'/store-'.bin2hex(random_bytes(24));
        if (!is_dir($store) && !mkdir($store,0700)) throw new RuntimeException();
        return $store.'/panel.sqlite';
    } finally {
        fclose($lock);
    }
}

function storageKey(string $path): string {
    $key = getenv('GILDED_KEY') ?: @file_get_contents($path.'.key');
    $decoded = base64_decode(trim((string)$key), true);
    if (!$decoded || strlen($decoded)!==SODIUM_CRYPTO_SECRETBOX_KEYBYTES)
        throw new RuntimeException('Private storage unavailable');
    return $decoded;
}
