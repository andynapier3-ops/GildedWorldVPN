"""Build the PHP provider seed from official OpenVPN ZIPs, in the order below."""
import json, re, sys, zipfile
from pathlib import Path

countries = {c['alpha_2'].lower():c.get('common_name',c['name']) for c in json.load(open('/usr/share/iso-codes/json/iso_3166-1.json'))['3166-1']}
countries.update(uk='United Kingdom',us='United States',gb='United Kingdom')
profiles = {}
for name, path in zip(['Surfshark','VPNBook','NordVPN','Private Internet Access'],sys.argv[1:],strict=True):
    rows = profiles[name] = []
    seen = set()
    with zipfile.ZipFile(path) as archive:
        for file in archive.namelist():
            if not file.endswith('.ovpn'): continue
            label = Path(file).stem
            cc = label[:2].lower()
            country = countries.get(cc,cc.upper())
            if name=='NordVPN':
                if not label.endswith('_2.6'): continue
                key=(cc,file.split('/')[0])
                if key in seen: continue
                seen.add(key)
                label=label.replace('.nordvpn.com.', ' ').replace('_2.6','')
            if name=='Surfshark': label=label.replace('.prod.surfshark.com_', ' ')
            if name=='Private Internet Access': country=label.replace('-',' ').title()
            config=archive.read(file).decode()
            assert re.search(r'^remote ',config,re.M) and '<ca>' in config and 'auth-user-pass' in config
            rows.append([label,country,config])
    print(name,len(rows))
out=Path('panel/packs')
out.mkdir(exist_ok=True)
for provider, rows in profiles.items():
    with zipfile.ZipFile(out/(provider.replace(' ','-')+'.zip'),'w',zipfile.ZIP_DEFLATED) as dest:
        for label,country,config in rows:
            dest.writestr(country.replace('/','-')+'/'+label+'.ovpn',config)
