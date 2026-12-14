"""Run with Playwright, Chromium and PHP 8.2 against a disposable restricted installation."""
from pathlib import Path
import os, shutil, subprocess, tempfile, time, zipfile, json
from playwright.sync_api import sync_playwright

def exercise(p, site):
    p.set_default_timeout(5000)
    base='http://localhost:18766/'
    def submit(form,values,button='button'):
        for k,v in values.items():
            t=form.locator('[name="'+k+'"]')
            if isinstance(v,bool): t.set_checked(v)
            elif t.evaluate('el=>el.tagName')=='SELECT': t.select_option(v)
            elif t.get_attribute('type')=='file': t.set_input_files(v)
            else: t.fill(v)
        with p.expect_navigation():
            form.locator(button).click()
        assert not p.locator('[role=alert]').count(),p.locator('[role=alert]').inner_text()
    def action(a,values={},scope=None):
        scope=scope or p
        target='button[value="'+a+'"]'
        submit(scope.locator('form:has('+target+')').first,values,target)
    def login(user,password):
        submit(p.locator('form'),dict(username=user,password=password))
        p.locator('#providers').wait_for()
    p.goto(base)
    submit(p.locator('form'),dict(username='manager',password='password-1234'))
    login('manager','password-1234')
    assert p.locator('.cards section').count()==13
    for width in [390,1366]:
        p.set_viewport_size({'width':width,'height':900})
        assert p.evaluate('document.documentElement.scrollWidth<=innerWidth')
    for i,(name,count) in enumerate([('Surfshark',284),('VPNBook',40),('NordVPN',312),('Private Internet Access',166)],1):
        card=p.locator('#provider-'+str(i))
        assert str(count)+' profiles' in card.inner_text()
        with p.expect_download() as d: card.get_by_text('Download '+name+' ZIP').click()
        path=d.value.path()
        assert len(zipfile.ZipFile(path).namelist())==count
        assert path.read_bytes()==(site/'packs'/d.value.suggested_filename).read_bytes()
        if i!=1:card.locator('summary').first.click()
        action('provider',dict(account='demo'+str(i),secret='private-pass',enabled=True),card)
        assert 'Enabled' in card.inner_text()
        assert 'private-pass' not in p.content()
        card.locator('summary').last.click()
        action('import',dict(config=site/'packs'/d.value.suggested_filename),card)
        assert 'Added 0 profiles' in p.locator('[role=status]').first.inner_text()
        action('restore',scope=card)
        action('provider_toggle',scope=card)
        assert 'Disabled' in card.inner_text()
        action('provider_toggle',scope=card)
        print(name,'ZIP download, upload, restore and credentials passed',flush=True)
    submit(p.locator('#custom'),dict(name='Example',account='manual',secret='my-ovpn',enabled=True))
    submit(p.locator('#custom'),dict(name='Certificate',certificate=True,enabled=False))
    sample='client\nremote custom.invalid 1122\nproto udp\nauth-user-pass\n'
    file=site.parent/'manual.ovpn'
    file.write_text(sample)
    card=p.locator('#provider-14')
    card.locator('summary').last.click()
    action('import',dict(name='Single',country='Test',config=file),card)
    p.locator('#editor summary').click()
    action('server_save',dict(provider='14',name='Pasted',country='Ireland',ovpn=sample))
    p.locator('#editor summary').click()
    with zipfile.ZipFile(site/'packs/Surfshark.zip') as z:
        ca=z.read(z.namelist()[0]).decode().split('<ca>')[1].split('</ca>')[0]
    action('server_save',dict(provider='14',name='Manual',country='UK',host='test.invalid',port='1194',protocol='udp',ca=ca))
    def search():
        submit(p.locator('#find'),dict(filter='14',search='Manual'))
        return p.locator('#results tr').nth(1)
    row=search()
    assert 'test.invalid 1194 udp' in row.inner_text()
    row.get_by_text('Edit',exact=True).click()
    action('server_save',dict(name='Manual 2',country='Canada',port='443',protocol='tcp',host='changed.invalid'))
    assert 'changed.invalid 443 tcp' in search().inner_text()
    action('server_toggle',scope=row)
    assert 'Disabled' in search().inner_text()
    action('server_delete',scope=row)
    search()
    assert p.locator('#results tr').count()==1
    action('add_user',dict(username='customer',password='customer8',days='14',devices='3'))
    p.get_by_text('Edit customer').click()
    action('edit',dict(username='edited',password='updated8',devices='2',expiry='2035-06-01T12:30'))
    def api(op,data={},token=None):
        res=p.request.post(base+'api.php?action='+op,data=data,headers={'Authorization':'Bearer '+token} if token else {})
        assert res.ok,(op,res.status)
        return res.json()
    token=api('login',dict(username='edited',password='updated8',device_id='1234567890123456'))['token']
    servers=api('servers',token=token)['servers']
    assert len(servers)==804,len(servers)
    for name,user in [('Surfshark','demo1'),('VPNBook','demo2'),('NordVPN','demo3'),('Private Internet Access','demo4'),('Example','manual')]:
        s=next(s for s in servers if s['provider']==name)
        profile=api('profile',dict(server_id=s['id']),token)
        assert profile['credentials']['username']==user and 'remote ' in profile['config']
    api('logout',token=token)
    for a in ['revoke','toggle','toggle','delete']:action(a)
    action('admin',dict(username='updated',current='password-1234',password='fresh-password'))
    login('updated','fresh-password')
    action('logout')
    print('Signed out at',p.url)
    p.get_by_role('button',name='Sign in').wait_for()
    p.goto(base+'index.php')
    assert p.url.endswith('login.php')
    print('Browser fields and app API passed')

with tempfile.TemporaryDirectory() as tmp,sync_playwright() as pw:
    root=Path(tmp)
    site=root/'public_html'/'panel'
    shutil.copytree(Path(__file__).resolve().parents[1]/'panel',site,ignore=shutil.ignore_patterns('gw-data'))
    (root/'sessions').mkdir()
    init=root/'sessions/init.php'
    init.write_text('<?php $_SERVER["HTTPS"]="on";')
    env={k:v for k,v in os.environ.items() if not k.startswith('GILDED_')}
    with open(root/'log','w') as out:
        proc=subprocess.Popen(['php','-d',f'open_basedir={site}:{root}/sessions','-d',f'session.save_path={root}/sessions','-d',f'upload_tmp_dir={root}/sessions','-d',f'auto_prepend_file={init}','-S','127.0.0.1:18766','-t',str(site)],env=env,stderr=out)
        try:
            b=pw.chromium.launch(executable_path=shutil.which('chromium'))
            exercise(b.new_page(),site)
            b.close()
            assert 'Warning:' not in (root/'log').read_text()
        finally:
            proc.terminate()
            proc.wait()
