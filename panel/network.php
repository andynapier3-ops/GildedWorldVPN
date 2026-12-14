<?php
if (!isset($db)) {http_response_code(404);exit;}
function feedback(): void {
    global $notice;
    if ($notice) echo '<p role="status">'.h($notice).'</p>';
}
?>
<h2 id="providers">VPN providers</h2>
<?php feedback() ?>
<p>Use the provider’s manual OpenVPN credentials. Customers sign in with their own panel accounts.</p>
<div class="cards">
<?php foreach ($providers as $p):
    $pid=(int)$p['id'];
    $stored=$p['credentials_encrypted'];
    $account='';
    if ($stored) {
        try { $account=json_decode(unseal($stored),true,8,JSON_THROW_ON_ERROR)['username']; }
        catch (Throwable $e) { $account=''; }
    }
    $pack=isset(PACKS[$p['name']]);
?>
<section id="provider-<?=$pid?>">
<h3><?=h($p['name'])?></h3>
<a href="?filter=<?=$pid?>#servers"><?=$p['profiles']?> profiles</a>
 · <?=$p['enabled']?'Enabled':($stored?'Disabled':'Setup needed')?>
<?php if ($pack): ?>
<p><?=h(PACKS[$p['name']])?></p>
<a href="?download=<?=$pid?>">Download <?=h($p['name'])?> ZIP</a>
<form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=$pid?>">
<button name="action" value="restore">Restore missing profiles</button></form>
<?php endif;?>
<details <?=$pid===($providers[0]['id']??null)?'open':''?>>
<summary>Edit credentials</summary>
<form method="post" autocomplete="off"><?=csrf_field()?><input type="hidden" name="id" value="<?=$pid?>">
<label>OpenVPN username<input name="account" value="<?=h($account)?>" <?=$pack?'required':''?>></label>
<label>OpenVPN password<input type="password" name="secret" autocomplete="new-password" placeholder="<?=$stored?'Leave blank to keep password':'Provider password'?>" <?=$pack&&!$stored?'required':''?>></label>
<?php if (!$pack):?><label><input type="checkbox" name="certificate" <?=$stored&&!$account?'checked':''?>> Certificate only</label><?php endif;?>
<label><input type="checkbox" name="enabled" <?=$p['enabled']||!$stored?'checked':''?>> Enable for customers</label>
<button name="action" value="provider">Save credentials</button>
</form></details>
<details><summary>Upload <?=h($p['name'])?> ZIP or OVPN</summary>
<form method="post" enctype="multipart/form-data"><?=csrf_field()?>
<input type="hidden" name="provider" value="<?=$pid?>">
<label>Server name for one profile<input name="name" placeholder="Use filename"></label>
<label>Country override<input name="country" placeholder="Use ZIP folder"></label>
<label>OpenVPN file<input type="file" name="config" accept=".ovpn,.zip" required></label>
<button name="action" value="import">Import profiles</button>
</form></details>
<?php if ($stored):?><form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=$pid?>">
<button name="action" value="provider_toggle"><?=$p['enabled']?'Disable':'Enable'?> provider</button>
</form><?php endif;?>
</section>
<?php endforeach;?>
</div>
<h3>Add another provider</h3>
<form method="post" id="custom"><?=csrf_field()?>
<label>Provider name<input name="name" required maxlength="90"></label>
<label>OpenVPN username<input name="account"></label>
<label>OpenVPN password<input type="password" name="secret" autocomplete="new-password"></label>
<label><input type="checkbox" name="certificate"> Certificate only</label>
<label><input type="checkbox" name="enabled" checked> Enable for customers</label>
<button name="action" value="provider">Add provider</button>
</form>
<h2 id="servers">OpenVPN servers</h2>
<?php feedback();
[$host,$port,$proto]=$editing?endpoint(plainProfile($editing['config'])):['','',''];
?>
<details id="editor" <?=$editing?'open':''?>><summary><?=$editing?'Edit '.h($editing['name']):'Add a server manually'?></summary>
<p>Paste a complete OVPN profile or supply a host, port, protocol and PEM CA certificate. Endpoint fields override all remote lines. Clear all three to keep the endpoints in the profile.</p>
<form method="post" id="server-form"><?=csrf_field()?><input type="hidden" name="id" value="<?=$editing['id']??0?>">
<label>Provider<select name="provider" required><?php foreach($providers as $p):?><option value="<?=$p['id']?>" <?=$p['id']==($editing['provider_id']??$filter)?'selected':''?>><?=h($p['name'])?></option><?php endforeach;?></select></label>
<label>Server name<input name="name" required value="<?=h($editing['name']??'')?>"></label>
<label>Country<input name="country" required value="<?=h($editing['country']??'')?>"></label>
<label>Hostname or IP<input name="host" value="<?=h($host)?>"></label>
<label>Port<input type="number" name="port" min="1" max="65535" value="<?=h($port)?>"></label>
<label>Protocol<select name="protocol"><option value="">From profile</option><?php foreach(['udp','tcp','tcp-client','udp4','udp6','tcp4-client','tcp6-client'] as $protocol):?><option value="<?=$protocol?>" <?=$proto===$protocol?'selected':''?>><?=strtoupper($protocol)?></option><?php endforeach;?></select></label>
<label class="wide">Complete OVPN configuration<textarea name="ovpn" rows="5" placeholder="<?=$editing?'Leave blank to keep saved configuration':'Paste .ovpn contents including certificates'?>"></textarea></label>
<?php if (!$editing):?><label class="wide">CA certificate for manual setup<textarea name="ca" rows="3" placeholder="-----BEGIN CERTIFICATE-----"></textarea></label><?php endif;?>
<button name="action" value="server_save">Save server</button><a href="index.php#servers">Cancel</a>
</form></details>
<form method="get" action="index.php#servers" id="find">
<label>Filter provider<select name="filter"><option value="0">All providers</option><?php foreach($providers as $p):?><option value="<?=$p['id']?>" <?=$filter==$p['id']?'selected':''?>><?=h($p['name'])?></option><?php endforeach;?></select></label>
<label>Search servers<input name="search" value="<?=h($search)?>" placeholder="Name or country"></label><button>Search</button><a href="index.php#servers">Clear</a>
</form>
<p><?=$count?> results · Page <?=$page?> of <?=max(1,ceil($count/25))?>
<?php foreach ([-1=>'Previous',1=>'Next'] as $delta=>$label): if ($page+$delta>0 && ($page+$delta-1)*25<$count):?>
<a href="?<?=h(http_build_query(['page'=>$page+$delta,'filter'=>$filter,'search'=>$search]))?>#servers"><?=$label?></a><?php endif;endforeach;?></p>
<div class="scroll"><table id="results"><tr><th>Server</th><th>Country</th><th>Provider</th><th>Endpoint</th><th>Profile</th><th>Actions</th></tr>
<?php foreach ($servers as $s):
    [$address,$number,$type]=endpoint(plainProfile($s['config'])); ?>
<tr><td><?=h($s['name'])?></td><td><?=h($s['country'])?></td><td><?=h($s['provider'])?></td><td><?=h("$address $number $type")?></td><td><?=$s['enabled']?'Enabled':'Disabled'?></td>
<td><form method="post"><?=csrf_field()?><input type="hidden" name="id" value="<?=$s['id']?>">
<a href="?edit=<?=$s['id']?>#editor">Edit</a>
<button name="action" value="server_toggle"><?=$s['enabled']?'Disable':'Enable'?></button>
<button name="action" value="server_delete">Delete</button></form></td></tr>
<?php endforeach;?></table></div>
