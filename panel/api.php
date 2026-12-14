<?php
declare(strict_types=1);
header('Content-Type: application/json');
header('Cache-Control: no-store');
function respond(int $status,array $data): never { http_response_code($status); echo json_encode($data,JSON_UNESCAPED_SLASHES); exit; }
require_once __DIR__.'/vault.php';
try {
if ($_SERVER['REQUEST_METHOD'] !== 'POST') respond(405,['error'=>'POST required']);
if (empty($_SERVER['HTTPS']) || $_SERVER['HTTPS']==='off') respond(403,['error'=>'HTTPS required']);
require_once __DIR__.'/storage.php';
$path=databasePath();
if (!$path || !is_file($path)) respond(503,['error'=>'Panel not configured']);
$db=new PDO('sqlite:'.$path,null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
$db->exec('PRAGMA busy_timeout=5000');
$body=json_decode(file_get_contents('php://input',false,null,0,65536),true,32,JSON_THROW_ON_ERROR);
if (!is_array($body)) respond(400,['error'=>'Invalid request']);
function query(string $sql,array $args=[]): PDOStatement { global $db; $s=$db->prepare($sql); $s->execute($args); return $s; }
$action=$_GET['action']??'';
$now=time();
if ($action==='login') {
 $name=trim((string)($body['username']??'')); $pass=(string)($body['password']??''); $device=(string)($body['device_id']??'');
 if (!$name || !$pass || !preg_match('/^[a-zA-Z0-9_-]{16,128}$/D',$device) || strlen($pass)>1024) respond(400,['error'=>'Invalid login']);
 $db->exec('BEGIN IMMEDIATE');
 $ip=hash('sha256',$_SERVER['REMOTE_ADDR']??'unknown');
 query('DELETE FROM attempts WHERE stamp < ?',[$now-900]);
 if ((int)query('SELECT COUNT(*) FROM attempts WHERE ip=?',[$ip])->fetchColumn()>=20) { $db->exec('COMMIT'); respond(429,['error'=>'Try again later']); }
 query('INSERT INTO attempts(ip,stamp) VALUES(?,?)',[$ip,$now]);
 $u=query('SELECT * FROM users WHERE username=?',[$name])->fetch(PDO::FETCH_ASSOC);
 if (!$u || !password_verify($pass,$u['password_hash']) || !$u['enabled'] || ($u['expires_at']!==null && $u['expires_at']<=$now)) { $db->exec('COMMIT'); respond(401,['error'=>'Access denied']); }
 query('DELETE FROM sessions WHERE expires_at<=?',[$now]);
 query('DELETE FROM sessions WHERE user_id=? AND device_id=?',[$u['id'],$device]);
 if ((int)query('SELECT COUNT(*) FROM sessions WHERE user_id=?',[$u['id']])->fetchColumn()>=(int)$u['max_devices']) { $db->exec('ROLLBACK'); respond(409,['error'=>'Device limit reached']); }
 $token=bin2hex(random_bytes(32));
 query('INSERT INTO sessions(token_hash,user_id,device_id,expires_at) VALUES(?,?,?,?)',[hash('sha256',$token),$u['id'],$device,$now+86400]);
 $db->exec('COMMIT'); respond(200,['token'=>$token,'expires_at'=>$u['expires_at'],'heartbeat_seconds'=>60]);
}
$auth=$_SERVER['HTTP_AUTHORIZATION']??'';
if (!preg_match('/^Bearer ([a-f0-9]{64})$/D',$auth,$m)) respond(401,['error'=>'Authentication required']);
$hash=hash('sha256',$m[1]);
$s=query('SELECT s.*,u.enabled,u.expires_at AS user_expiry FROM sessions s JOIN users u ON u.id=s.user_id WHERE s.token_hash=?',[$hash])->fetch(PDO::FETCH_ASSOC);
if (!$s || !$s['enabled'] || $s['expires_at']<=$now || ($s['user_expiry']!==null && $s['user_expiry']<=$now)) respond(401,['error'=>'Session expired']);
switch($action) {
case 'heartbeat': respond(200,['active'=>true,'expires_at'=>$s['user_expiry']]);
case 'logout': query('DELETE FROM sessions WHERE token_hash=?',[$hash]); respond(200,['ok'=>true]);
case 'servers': respond(200,['servers'=>query('SELECT s.id,s.name,s.country,s.provider FROM servers s LEFT JOIN providers p ON p.id=s.provider_id WHERE s.enabled=1 AND (s.provider_id IS NULL OR p.enabled=1) ORDER BY s.country,s.name')->fetchAll(PDO::FETCH_ASSOC)]);
case 'profile':
 $p=query('SELECT s.id,s.config,p.credentials_encrypted FROM servers s LEFT JOIN providers p ON p.id=s.provider_id WHERE s.id=? AND s.enabled=1 AND (s.provider_id IS NULL OR p.enabled=1)',[(string)($body['server_id']??'')])->fetch(PDO::FETCH_ASSOC);
 if (!$p) respond(404,['error'=>'Server unavailable']);
 if (str_starts_with($p['config'],'sealed:')) $p['config']=unseal(substr($p['config'],7));
 $credentials=$p['credentials_encrypted'];
 unset($p['credentials_encrypted']);
 if ($credentials) $p['credentials']=json_decode(unseal($credentials),true,8,JSON_THROW_ON_ERROR);
 respond(200,$p);
default: respond(404,['error'=>'Unknown action']);
}
} catch(Throwable $e) { error_log('Gilded API failure: '.get_class($e)); respond(500,['error'=>'Server error']); }
