<?php
declare(strict_types=1);
if(PHP_SAPI!=='cli'){http_response_code(404);exit;}
if($argc!==2 || $argv[1][0]!=='/' || file_exists($argv[1])) exit("Usage: php install.php /absolute/private/database.sqlite\n");
$username=trim(readline('Administrator username: '));
if(!preg_match('/^[a-zA-Z0-9_.-]{3,64}$/D',$username)) exit("Invalid username\n");
echo "Administrator password (minimum 12 characters): ";
system('stty -echo');
try {$password=rtrim((string)fgets(STDIN),"\r\n");} finally {system('stty echo');echo "\n";}
if(strlen($password)<12 || strlen($password)>72) exit("Invalid password length\n");
umask(0077);
$db=new PDO('sqlite:'.$argv[1],null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
$db->exec(file_get_contents(__DIR__.'/schema.sql'));
$db->prepare('INSERT INTO admins(username,password_hash) VALUES(?,?)')->execute([$username,password_hash($password,PASSWORD_DEFAULT)]);
echo "Administrator created. Set GILDED_DB to ".$argv[1]." in your PHP hosting environment.\n";
