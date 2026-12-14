<?php
require __DIR__.'/bootstrap.php';
$error='';
if($_SERVER['REQUEST_METHOD']==='POST'){
 csrf();
 $ip=hash('sha256','admin:'.($_SERVER['REMOTE_ADDR']??'unknown'));
 $db->exec('BEGIN IMMEDIATE');
 q('DELETE FROM attempts WHERE stamp<?',[time()-900]);
 $count=(int)q('SELECT COUNT(*) FROM attempts WHERE ip=?',[$ip])->fetchColumn();
 if($count<10) q('INSERT INTO attempts(ip,stamp) VALUES(?,?)',[$ip,time()]);
 $db->exec('COMMIT');
 $a=$count<10?q('SELECT * FROM admins WHERE username=?',[(string)($_POST['username']??'')])->fetch():false;
 if($a && password_verify((string)($_POST['password']??''),$a['password_hash'])){
 session_regenerate_id(true); $_SESSION['admin']=$a['id']; $_SESSION['version']=hash('sha256',$a['password_hash']); $_SESSION['csrf']=bin2hex(random_bytes(32)); header('Location: index.php');exit;
 }
 $error='Login unsuccessful. Try again later.';
}
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World VPN</title><link rel="stylesheet" href="style.css"></head><body class="login"><main><h1>GILDED WORLD VPN</h1><p>A WORLD OF PRIVACY</p><form method="post"><?=csrf_field()?><label>Administrator<input name="username" required autocomplete="username"></label><label>Password<input type="password" name="password" required autocomplete="current-password"></label><button>Sign in</button><p><?=h($error)?></p></form></main></body></html>
