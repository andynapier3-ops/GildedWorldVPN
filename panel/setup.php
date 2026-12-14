<?php
declare(strict_types=1);
if(empty($_SERVER['HTTPS'])||$_SERVER['HTTPS']==='off'){http_response_code(403);exit('HTTPS required');}
header('Cache-Control: no-store');
header('X-Frame-Options: DENY');
require_once __DIR__.'/storage.php';
$path=databasePath();
if ($path && file_exists($path)) { http_response_code(404); exit('Already installed'); }
session_start(['cookie_secure'=>true,'cookie_httponly'=>true,'cookie_samesite'=>'Strict','use_strict_mode'=>true]);
$_SESSION['setup_csrf'] ??= bin2hex(random_bytes(32));
$error='';
if ($_SERVER['REQUEST_METHOD']==='POST') {
    if (!hash_equals($_SESSION['setup_csrf'], (string)($_POST['csrf']??''))) {
        http_response_code(403);
        exit('Reload the setup page.');
    }
    $name=trim($_POST['username']??'');
    $pass=$_POST['password']??'';
    if (!preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$name) || strlen($pass)<12 || strlen($pass)>72) {
        $error='Use 3–64 letters, digits, dots, hyphens or underscores for the username and 12–72 bytes for the password.';
    } else {
        umask(0077);
        try {
            if (!$path) $path=createLocalStorage();
            $dir=dirname($path);
            if (!is_dir($dir) && !@mkdir($dir,0700,true) && !is_dir($dir) && !getenv("GILDED_DB"))
                $path=createLocalStorage();
            $lock=fopen($path.'.lock','c');
            if (!$lock || !flock($lock,LOCK_EX)) throw new RuntimeException();
            clearstatcache();
            if ($path && file_exists($path)) { http_response_code(404); exit('Already installed'); }
            if (!getenv('GILDED_KEY') && !file_exists($path.'.key')) {
                $encoded=base64_encode(sodium_crypto_secretbox_keygen());
                if (file_put_contents($path.'.key',$encoded)!==strlen($encoded)) throw new RuntimeException();
            }
            storageKey($path);
            $tmp=$path.'.install-'.bin2hex(random_bytes(8));
            $db=new PDO('sqlite:'.$tmp,null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
            $db->exec(file_get_contents(__DIR__.'/schema.sql'));
            $db->prepare('INSERT INTO admins(username,password_hash) VALUES(?,?)')
               ->execute([$name,password_hash($pass,PASSWORD_DEFAULT)]);
            $db=null;
            if (!rename($tmp,$path)) throw new RuntimeException();
            session_destroy();
            header('Location: login.php');
        } catch (Throwable $e) {
            $error='Check that PHP 8.2 has PDO SQLite, Sodium and write access to the panel folder.';
        } finally {
            if (isset($tmp) && is_file($tmp)) unlink($tmp);
            if (!empty($lock)) fclose($lock);
        }
        if (!$error) exit;
    }
}
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World Setup</title><link rel="stylesheet" href="style.css"></head><body class="login"><main><h1>GILDED WORLD VPN</h1><h2>Administrator setup</h2><form method="post"><input type="hidden" name="csrf" value="<?=htmlspecialchars($_SESSION['setup_csrf'])?>"><label>Administrator username<input name="username" required></label><label>Administrator password (12–72 bytes)<input type="password" name="password" minlength="12" maxlength="72" required></label><button>Create administrator</button><p><?=htmlspecialchars($error,ENT_QUOTES,'UTF-8')?></p></form></main></body></html>
