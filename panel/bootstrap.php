<?php
declare(strict_types=1);
if (empty($_SERVER['HTTPS']) || $_SERVER['HTTPS']==='off') { http_response_code(403); exit('HTTPS required'); }
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
header('X-Frame-Options: DENY');
header("Content-Security-Policy: default-src 'self'; style-src 'self'; form-action 'self'; frame-ancestors 'none'; base-uri 'none'");
ini_set('session.use_strict_mode','1');
session_name('gilded_admin');
session_set_cookie_params(['secure'=>true,'httponly'=>true,'samesite'=>'Strict']);
session_start();
if (isset($_SESSION['admin']) && time()-($_SESSION['activity']??0)>1800) { $_SESSION=[]; session_regenerate_id(true); }
$_SESSION['activity']=time();
$_SESSION['csrf']??=bin2hex(random_bytes(32));
require_once __DIR__.'/storage.php';
$path=databasePath();
if (!$path || !is_file($path)) { header('Location: setup.php'); exit; }
$db=new PDO('sqlite:'.$path,null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION,PDO::ATTR_DEFAULT_FETCH_MODE=>PDO::FETCH_ASSOC]);
$db->exec('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000');
function q(string $sql,array $args=[]): PDOStatement { global $db; $s=$db->prepare($sql); $s->execute($args); return $s; }
function h(mixed $value): string { return htmlspecialchars((string)$value,ENT_QUOTES|ENT_SUBSTITUTE,'UTF-8'); }
function csrf(): void { if (!hash_equals($_SESSION['csrf'],(string)($_POST['csrf']??''))) { http_response_code(403); exit('Invalid request'); } }
function require_admin(): void { if (empty($_SESSION['admin']) || !hash_equals($_SESSION['version']??'',hash('sha256',(string)q('SELECT password_hash FROM admins WHERE id=?',[$_SESSION['admin']])->fetchColumn()))) { header('Location: login.php'); exit; } }
function csrf_field(): string { return '<input type="hidden" name="csrf" value="'.h($_SESSION['csrf']).'">'; }
