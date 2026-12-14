<?php
require __DIR__.'/bootstrap.php';
require_admin();
require __DIR__.'/vault.php';
date_default_timezone_set('UTC');
$error='';
if($_SERVER['REQUEST_METHOD']==='POST'){
 csrf();
 try{
 $action=$_POST['action']??'';
 $id=(int)($_POST['id']??0);
 if ($action!=='logout') $db->beginTransaction();
 switch($action){
 case 'admin':
    $admin=q('SELECT * FROM admins WHERE id=?',[$_SESSION['admin']])->fetch();
    $name=trim($_POST['username']);
    $pass=$_POST['password']??'';
    if (!password_verify($_POST['current'],$admin['password_hash']) ||
        !preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$name) || strlen($pass)<12 || strlen($pass)>72)
        throw new DomainException('Check your current password and new credentials.');
    q('UPDATE admins SET username=?,password_hash=? WHERE id=?',[$name,password_hash($pass,PASSWORD_DEFAULT),$admin['id']]);
    $db->commit();
    $_SESSION=[];
    session_destroy();
    header('Location: login.php');exit;
 case 'provider':
    $name=trim($_POST['name']);
    $account=trim($_POST['account']);
    $password=$_POST['secret'];
    if (!$name || ($account==='')!==($password==='') || preg_match('/[\r\n\x00]/',$account.$password))
        throw new DomainException('Enter both provider credentials or leave both blank.');
    $data=seal(json_encode(['username'=>$account,'password'=>$password],JSON_THROW_ON_ERROR));
    q('INSERT INTO providers(name,credentials_encrypted) VALUES(?,?) ON CONFLICT(name) DO UPDATE SET credentials_encrypted=excluded.credentials_encrypted',[$name,$data]);
    break;
 case 'provider_toggle':
    q('UPDATE providers SET enabled=1-enabled WHERE id=?',[$id]);break;
 case 'edit':
    $user=trim($_POST['username']);
    $pass=$_POST['password']??'';
    $expiry=$_POST['expiry']===''?null:strtotime($_POST['expiry'].' UTC');
    if (!preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$user) || ($pass!=='' && (strlen($pass)<8 || strlen($pass)>72)) || $expiry===false)
        throw new DomainException('Check username, expiry and password length.');
    q('UPDATE users SET username=?,expires_at=?,max_devices=?,password_hash=coalesce(?,password_hash) WHERE id=?',
      [$user,$expiry,(int)$_POST['devices'],$pass===''?null:password_hash($pass,PASSWORD_DEFAULT),$id]);
    q('DELETE FROM sessions WHERE user_id=?',[$id]);break;
 case 'logout': $_SESSION=[];session_destroy();header('Location: login.php');exit;
 case 'add_user':
 $name=trim($_POST['username']??'');$pass=$_POST['password']??'';
 if(!preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$name)||strlen($pass)<8||strlen($pass)>72) throw new RuntimeException('Invalid username or password');
 $days=max(0,min(3650,(int)($_POST['days']??30)));
 q('INSERT INTO users(username,password_hash,expires_at,max_devices) VALUES(?,?,?,?)',[$name,password_hash($pass,PASSWORD_DEFAULT),$days?time()+86400*$days:null,max(1,min(100,(int)($_POST['devices']??2)))]);
 break;
 case 'toggle':q('UPDATE users SET enabled=1-enabled WHERE id=?',[$id]);q('DELETE FROM sessions WHERE user_id=?',[$id]);break;
 case 'revoke':q('DELETE FROM sessions WHERE user_id=?',[$id]);break;
 case 'delete':q('DELETE FROM users WHERE id=?',[$id]);break;
 case 'server_delete':q('DELETE FROM servers WHERE id=?',[$id]);break;
 case 'server_toggle':q('UPDATE servers SET enabled=1-enabled WHERE id=?',[$id]);break;
 case 'import':
 importProfiles($_FILES['config'],(int)$_POST['provider'],trim($_POST['country']),trim($_POST['name']));break;
 default:throw new RuntimeException('Unknown action');
 }
 $db->commit(); header('Location: index.php');exit;
 }catch(Throwable $e){
    if ($db->inTransaction()) $db->rollBack();
    $error=$e instanceof DomainException?$e->getMessage():'Save failed. Check for duplicate names or invalid fields.';
 }
}
$users=q('SELECT users.*,(SELECT count(*) FROM sessions WHERE user_id=users.id AND expires_at>CAST(strftime("%s","now") AS INTEGER)) AS devices FROM users ORDER BY username')->fetchAll();
$providers=q('SELECT id,name,enabled FROM providers ORDER BY name')->fetchAll();
$servers=q('SELECT id,name,country,provider,enabled FROM servers ORDER BY country,name')->fetchAll();
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World VPN Manager</title><link rel="stylesheet" href="style.css"></head><body>
<main><h1>GILDED WORLD VPN</h1><p>ADMINISTRATION  /  OVERVIEW</p>
<nav><a href="#users">Customers</a><a href="#providers">Providers</a><a href="#servers">Servers</a><a href="#admin">Administrator</a><form method="post"><?=csrf_field()?>
<button name="action" value="logout">Sign out</button>
</form></nav>
<?php if ($error):?><p role="alert"><?=h($error)?></p><?php endif;?>
<div class="metrics">
<section>Customers<strong><?=count($users)?></strong></section>
<section>Device sessions<strong><?=array_sum(array_column($users,'devices'))?></strong></section>
<section>Enabled providers<strong><?=array_sum(array_column($providers,'enabled'))?></strong></section>
<section>Enabled servers<strong><?=array_sum(array_column($servers,'enabled'))?></strong></section>
</div>
<h2 id="users">Customers (<?=count($users)?>)</h2>
<form method="post"><?=csrf_field()?>
<label>Username<input name="username" required></label>
<label>Password<input type="password" name="password" minlength="8" required></label>
<label>Expiry days (0 = unlimited)<input type="number" name="days" value="30" min="0"></label>
<label>Devices<input type="number" name="devices" value="2" min="1" max="100"></label>
<button name="action" value="add_user">Create customer</button>
</form>
<div class="scroll">
<table>
<tr><th>User</th><th>Status</th><th>Devices</th><th>Actions</th></tr><?php foreach($users as $u):?>
<tr><td><?=h($u['username'])?></td><td><?=!$u['enabled']?'Disabled':($u['expires_at']!==null && $u['expires_at']<=time()?'Expired':'Enabled')?> · <?=$u['expires_at']===null?'Unlimited':gmdate('Y-m-d H:i',$u['expires_at']).' UTC'?></td><td><?=$u['devices']?> / <?=$u['max_devices']?></td><td>
<form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=h($u['id'])?>">
<button name="action" value="toggle"><?=$u["enabled"]?"Disable":"Enable"?></button> <button name="action" value="revoke">Revoke sessions</button> <button name="action" value="delete">Delete</button>
</form>
<details><summary>Edit customer</summary>
<form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=$u['id']?>">
<label>Username<input required name="username" value="<?=h($u['username'])?>"></label>
<label>New password (optional)<input type="password" name="password" minlength="8" maxlength="72"></label>
<label>Expiry UTC (blank for unlimited)<input type="datetime-local" name="expiry" step="1" value="<?=$u['expires_at']===null?'':gmdate('Y-m-d\TH:i:s',$u['expires_at'])?>"></label>
<label>Devices<input type="number" name="devices" min="1" max="100" required value="<?=$u['max_devices']?>"></label>
<button name="action" value="edit">Save and revoke sessions</button>
</form></details>
</td></tr><?php endforeach;?></table></div>
<h2 id="providers">Providers</h2>
<p>Use an existing name to replace credentials. Leave both fields blank for certificate-only profiles.</p>
<form method="post"><?=csrf_field()?>
<label>Provider name<input name="name" required placeholder="VPNBook"></label>
<label>Account<input name="account"></label>
<label>Password<input type="password" name="secret" autocomplete="new-password"></label>
<button name="action" value="provider">Save provider</button>
</form>
<?php foreach($providers as $p):?>
<form method="post"><?=csrf_field()?><?=h($p['name'])?><input type="hidden" name="id" value="<?=$p['id']?>">
<button name="action" value="provider_toggle"><?=$p['enabled']?'Disable':'Enable'?></button>
</form>
<?php endforeach;?>
<h2 id="servers">VPN servers (<?=count($servers)?>)</h2>
<form method="post" enctype="multipart/form-data"><?=csrf_field()?>
<label>Server name (defaults to filename)<input name="name"></label>
<label>Country<input name="country" required></label>
<label>Provider<select name="provider" required><?php foreach($providers as $p):?><option value="<?=$p['id']?>"><?=h($p['name'])?></option><?php endforeach;?></select></label>
<label>OpenVPN configuration<input type="file" name="config" accept=".ovpn,.zip" required></label>
<button name="action" value="import">Import OVPN or ZIP</button>
</form>
<div class="scroll">
<table><tr><th>Server</th><th>Country</th><th>Provider</th><th>Status</th><th>Actions</th></tr><?php foreach($servers as $s):?>
<tr><td><?=h($s['name'])?></td><td><?=h($s['country'])?></td><td><?=h($s['provider'])?></td><td><?=$s['enabled']?'Enabled':'Disabled'?></td><td>
<form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=h($s['id'])?>">
<button name="action" value="server_toggle"><?=$s["enabled"]?"Disable":"Enable"?></button> <button name="action" value="server_delete">Delete</button>
</form></td></tr><?php endforeach;?></table></div>
<h2 id="admin">Administrator</h2>
<form method="post"><?=csrf_field()?>
<label>Username<input name="username" required value="<?=h(q('SELECT username FROM admins WHERE id=?',[$_SESSION['admin']])->fetchColumn())?>"></label>
<label>Current password<input type="password" name="current" required></label>
<label>New password<input type="password" name="password" required minlength="12" maxlength="72"></label>
<button name="action" value="admin">Update and sign out</button>
</form></main></body></html>
