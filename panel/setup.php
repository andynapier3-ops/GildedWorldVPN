<?php
declare(strict_types=1);
if(empty($_SERVER['HTTPS'])||$_SERVER['HTTPS']==='off'){http_response_code(403);exit('HTTPS required');}
header('Cache-Control: no-store');
$path=getenv('GILDED_DB');$secret=getenv('GILDED_SETUP_SECRET');
if(!$path||$path[0]!=='/'||!$secret||strlen($secret)<24||file_exists($path)){http_response_code(404);exit('Setup unavailable');}
$error='';
if($_SERVER['REQUEST_METHOD']==='POST'){
 $name=trim($_POST['username']??'');$pass=$_POST['password']??'';
 if(!hash_equals($secret,(string)($_POST['secret']??''))||!preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$name)||strlen($pass)<12||strlen($pass)>72){$error='Invalid setup details';}
 else{
 umask(0077);
 $lock=fopen($path.'.setup.lock','c');
 if(!$lock||!flock($lock,LOCK_EX)){http_response_code(503);exit('Setup locked');}
 try{
 if(file_exists($path))exit('Already installed');
 $db=new PDO('sqlite:'.$path,null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
 $db->beginTransaction();
 $db->exec(file_get_contents(__DIR__.'/schema.sql'));
 $db->prepare('INSERT INTO admins(username,password_hash) VALUES(?,?)')->execute([$name,password_hash($pass,PASSWORD_DEFAULT)]);
 $db->commit();
 header('Location: login.php');exit;
 }catch(Throwable $e){$error='Setup failed. Check private database path and PHP SQLite support.';}
 finally{flock($lock,LOCK_UN);fclose($lock);}
 }
}
?><!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Gilded World Setup</title><link rel="stylesheet" href="style.css"></head><body class="login"><main><h1>GILDED WORLD VPN</h1><h2>Administrator setup</h2><form method="post"><label>Hosting setup secret<input type="password" name="secret" required></label><label>Administrator username<input name="username" required></label><label>Administrator password<input type="password" name="password" minlength="12" maxlength="72" required></label><button>Create administrator</button><p><?=htmlspecialchars($error,ENT_QUOTES,'UTF-8')?></p></form></main></body></html>
