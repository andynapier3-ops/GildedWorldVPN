<?php
require __DIR__.'/bootstrap.php';
require_admin();
$error='';
if($_SERVER['REQUEST_METHOD']==='POST'){
 csrf();
 try{
 $action=$_POST['action']??'';
 $id=(int)($_POST['id']??0);
 switch($action){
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
 $f=$_FILES['config']??null;
 if(!$f||$f['error']!==UPLOAD_ERR_OK||$f['size']>2000000||!is_uploaded_file($f['tmp_name']))throw new RuntimeException('Invalid upload');
 $config=file_get_contents($f['tmp_name']);
 if(!preg_match('/^\s*remote\s+\S+/m',$config))throw new RuntimeException('Missing remote directive');
 q('INSERT INTO servers(name,country,provider,config) VALUES(?,?,?,?)',[trim($_POST['name']),trim($_POST['country']),trim($_POST['provider']),$config]);break;
 default:throw new RuntimeException('Unknown action');
 }
 header('Location: index.php');exit;
 }catch(Throwable $e){$error='Request could not be completed.';}
}
$users=q('SELECT * FROM users ORDER BY username')->fetchAll();
$servers=q('SELECT id,name,country,provider,enabled FROM servers ORDER BY country,name')->fetchAll();
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World VPN Manager</title><link rel="stylesheet" href="style.css"></head><body><main><h1>GILDED WORLD VPN</h1><p>A WORLD OF PRIVACY · MANAGEMENT</p><nav><a href="#users">Customers</a><a href="#servers">Servers</a></nav><p><?=h($error)?></p><form method="post"><?=csrf_field()?><button name="action" value="logout">Sign out</button></form><h2 id="users">Customers (<?=count($users)?>)</h2><form method="post"><?=csrf_field()?><label>Username<input name="username" required></label><label>Password<input type="password" name="password" minlength="8" required></label><label>Expiry days (0 = unlimited)<input type="number" name="days" value="30" min="0"></label><label>Devices<input type="number" name="devices" value="2" min="1" max="100"></label><button name="action" value="add_user">Create customer</button></form><div class="scroll"><table><tr><th>User</th><th>Status</th><th>Devices</th><th>Actions</th></tr><?php foreach($users as $u):?><tr><td><?=h($u['username'])?></td><td><?=$u['enabled']?'Enabled':'Disabled'?></td><td><?=h($u['max_devices'])?></td><td><form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=h($u['id'])?>"><button name="action" value="toggle">Toggle</button> <button name="action" value="revoke">Revoke</button> <button name="action" value="delete">Delete</button></form></td></tr><?php endforeach;?></table></div><h2 id="servers">VPN servers (<?=count($servers)?>)</h2><form method="post" enctype="multipart/form-data"><?=csrf_field()?><label>Server name<input name="name" required></label><label>Country<input name="country" required></label><label>Provider<input name="provider" value="VPNBook" required></label><label>OpenVPN configuration<input type="file" name="config" accept=".ovpn" required></label><button name="action" value="import">Import server</button></form><div class="scroll"><table><?php foreach($servers as $s):?><tr><td><?=h($s['name'])?></td><td><?=h($s['country'])?></td><td><?=h($s['provider'])?></td><td><?=$s['enabled']?'Enabled':'Disabled'?></td><td><form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=h($s['id'])?>"><button name="action" value="server_toggle">Toggle</button> <button name="action" value="server_delete">Delete</button></form></td></tr><?php endforeach;?></table></div></main></body></html>
