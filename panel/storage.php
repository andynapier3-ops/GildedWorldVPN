<?php
declare(strict_types=1);

function databasePath(): string {
    // Keep installed databases working when upgrading the previous panel.
    $existing = getenv('GILDED_DB');
    if ($existing) return $existing;
    $parts = explode('/public_html/', __DIR__.'/', 2);
    $home = count($parts) === 2 ? $parts[0] : getenv('HOME');
    $root = realpath($_SERVER['DOCUMENT_ROOT'] ?? '');
    $home = $home ? realpath($home) : false;
    if (!$root || !$home || str_starts_with($home.'/', $root.'/')) {
        http_response_code(503);
        exit('Install under public_html and allow PHP access to the private account directory.');
    }
    return $home.'/.gilded-world/'.substr(hash('sha256', __DIR__),0,24).'/panel.sqlite';
}

function storageKey(string $path): string {
    $key = getenv('GILDED_KEY') ?: @file_get_contents($path.'.key');
    $decoded = base64_decode(trim((string)$key), true);
    if (!$decoded || strlen($decoded)!==SODIUM_CRYPTO_SECRETBOX_KEYBYTES)
        throw new RuntimeException('Private storage unavailable');
    return $decoded;
}
