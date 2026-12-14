<?php
// CLI only: php install.php /absolute/private/database.sqlite admin
declare(strict_types=1);
if(PHP_SAPI!=='cli') {http_response_code(404);exit;}
if($argc!==3 || $argv[1][0]!=='/' || file_exists($argv[1])) exit("Supply a new absolute private database path and admin username.\n");
umask(0077);
$db=new PDO('sqlite:'.$argv[1],null,null,[PDO::ATTR_ERRMODE=>PDO::ERRMODE_EXCEPTION]);
$db->exec(file_get_contents(__DIR__.'/schema.sql'));
$password=bin2hex(random_bytes(16));
$db->prepare('INSERT INTO admins(username,password_hash) VALUES(?,?)')->execute([$argv[2],password_hash($password,PASSWORD_DEFAULT)]);
echo "Admin password: ".$password."\nSet GILDED_DB to ".$argv[1]." in your PHP hosting environment.\n";
