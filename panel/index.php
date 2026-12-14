<?php
require __DIR__.'/bootstrap.php';
require_admin();
require __DIR__.'/vault.php';
require __DIR__.'/providers.php';
date_default_timezone_set('UTC');
$error='';
$notice=$_SESSION['notice']??'';
unset($_SESSION['notice']);
try { seedProviders(); }
catch(Throwable $e) { $error='Could not preload servers. Check PHP Sodium, Zip and database access.'; }
if (isset($_GET['download'])) {
    $provider=q('SELECT name FROM providers WHERE id=?',[(int)$_GET['download']])->fetchColumn();
    if (!isset(PACKS[$provider]) || !is_file($file=packPath($provider))) {http_response_code(404);exit;}
    header('Content-Type: application/zip');
    header('Content-Disposition: attachment; filename="'.basename($file).'"');
    readfile($file);
    exit;
}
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
 case 'provider': saveProvider($id); break;
 case 'restore':
    $provider=q('SELECT name FROM providers WHERE id=?',[$id])->fetchColumn();
    $added=importArchive(packPath($provider),$id,'');
    break;
 case 'server_save': editServer($id); break;
 case 'provider_toggle':
    if (!q('SELECT credentials_encrypted FROM providers WHERE id=?',[$id])->fetchColumn())
        throw new DomainException('Save the provider credentials before enabling it.');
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
 $added=importProfiles($_FILES['config']??[],(int)$_POST['provider'],trim($_POST['country']??''),trim($_POST['name']??''));break;
 default:throw new RuntimeException('Unknown action');
 }
 $db->commit();
 $_SESSION['notice']=isset($added)?"Added $added profiles. Existing ZIP entries were kept.":'Changes saved.';
 $anchor=in_array($action,['provider','provider_toggle','restore','import'])?'providers':(str_starts_with($action,'server_')?'servers':'users');
 header('Location: index.php#'.$anchor);exit;
 }catch(Throwable $e){
    if ($db->inTransaction()) $db->rollBack();
    $error=$e instanceof DomainException?$e->getMessage():'Save failed. Check for duplicate names or invalid fields.';
 }
}
$users=q('SELECT users.*,(SELECT count(*) FROM sessions WHERE user_id=users.id AND expires_at>CAST(strftime("%s","now") AS INTEGER)) AS devices FROM users ORDER BY username')->fetchAll();
$providers=q("SELECT p.*, (SELECT COUNT(*) FROM servers s WHERE s.provider_id=p.id) AS profiles FROM providers p ORDER BY CASE p.name WHEN 'Surfshark' THEN 0 WHEN 'VPNBook' THEN 1 WHEN 'NordVPN' THEN 2 WHEN 'Private Internet Access' THEN 3 ELSE 4 END,p.name")->fetchAll();
$filter=(int)($_GET['filter']??0);
$search=trim($_GET['search']??'');
$page=max(1,(int)($_GET['page']??1));
$where=' FROM servers WHERE (?=0 OR provider_id=?) AND (name LIKE ? OR country LIKE ? OR provider LIKE ?)';
$args=[$filter,$filter,"%$search%","%$search%","%$search%"];
$where=str_replace('?=0','CAST(? AS INTEGER)=0',$where);
$count=(int)q('SELECT COUNT(*)'.$where,$args)->fetchColumn();
$servers=q('SELECT *'.$where.' ORDER BY country,name LIMIT 25 OFFSET '.(($page-1)*25),$args)->fetchAll();
$editing=q('SELECT * FROM servers WHERE id=?',[(int)($_GET['edit']??0)])->fetch();
$active=q('SELECT count(*) FROM servers s JOIN providers p ON p.id=s.provider_id WHERE s.enabled=1 AND p.enabled=1')->fetchColumn();
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World VPN Manager</title><link rel="stylesheet" href="style.css?v=3"></head><body>
<main><h1>GILDED WORLD VPN</h1><p>ADMINISTRATION  /  OVERVIEW</p>
<nav><a href="#providers">VPN providers</a><a href="#servers">Servers</a><a href="#users">Customers</a><a href="#admin">Administrator</a><form method="post"><?=csrf_field()?>
<button name="action" value="logout">Sign out</button>
</form></nav>
<?php if ($error):?><p role="alert"><?=h($error)?></p><?php endif;?>
<div class="metrics">
<section>Customers<strong><?=count($users)?></strong></section>
<section>Device sessions<strong><?=array_sum(array_column($users,'devices'))?></strong></section>
<section>Enabled providers<strong><?=array_sum(array_column($providers,'enabled'))?></strong></section>
<section>Enabled servers<strong><?=$active?></strong></section>
</div>
<?php require __DIR__.'/network.php'; ?>
<h2 id="users"><?php if ($notice && ($_SERVER['REQUEST_METHOD']==='GET')): ?><small><?=h($notice)?></small><?php endif;?> Customers (<?=count($users)?>)</h2>
<form method="post"><?=csrf_field()?>
<label>Username<input name="username" required></label>
<label>Password<input type="password" name="password" minlength="8" required></label>
<label>Expiry days (0 = unlimited)<input type="number" name="days" value="30" min="0" max="3650" required></label>
<label>Devices<input type="number" name="devices" required value="2" min="1" max="100"></label>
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
<h2 id="admin">Administrator</h2>
<form method="post"><?=csrf_field()?>
<label>Username<input name="username" required value="<?=h(q('SELECT username FROM admins WHERE id=?',[$_SESSION['admin']])->fetchColumn())?>"></label>
<label>Current password<input type="password" name="current" required></label>
<label>New password<input type="password" name="password" required minlength="12" maxlength="72"></label>
<button name="action" value="admin">Update and sign out</button>
</form></main></body></html>
