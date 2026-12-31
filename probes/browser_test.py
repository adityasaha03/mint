"""Run on Linux with OpenSSL, NSS certutil, Chromium, Python Playwright and LAB_CP."""
import os
import secrets
import subprocess as sp
import tempfile
from pathlib import Path
from playwright.sync_api import sync_playwright, expect

with tempfile.TemporaryDirectory() as root, sync_playwright() as pw:
    env = dict(os.environ, HOME=root, XDG_CONFIG_HOME=root+'/.config',
               LAB_PASSWORD=secrets.token_hex(16))

    def run(*args):
        sp.run(args, cwd=root, check=True, env=env, capture_output=True)

    run('openssl','req','-x509','-newkey','rsa:2048','-nodes','-days','1',
        '-subj','/CN=Mint disposable root','-addext','basicConstraints=critical,CA:TRUE',
        '-keyout','ca.key','-out','ca.pem')
    run('openssl','req','-newkey','rsa:2048','-nodes','-subj','/CN=127.0.0.1',
        '-keyout','leaf.key','-out','leaf.csr')
    Path(root,'ext').write_text('subjectAltName=IP:127.0.0.1\nextendedKeyUsage=serverAuth\nbasicConstraints=CA:FALSE\n')
    run('openssl','x509','-req','-in','leaf.csr','-CA','ca.pem','-CAkey','ca.key',
        '-CAcreateserial','-days','1','-extfile','ext','-out','leaf.pem')
    run('openssl','pkcs12','-export','-in','leaf.pem','-inkey','leaf.key','-out','lab.p12',
        '-passout','env:LAB_PASSWORD')
    for loc in ['.pki/nssdb','.local/share/pki/nssdb']:
        path=Path(root,loc)
        path.mkdir(parents=True)
        run('certutil','-N','--empty-password','-d','sql:'+str(path))
        run('certutil','-A','-n','lab','-t','C,,','-d','sql:'+str(path),'-i','ca.pem')
    server=sp.Popen(['java','-cp',os.environ['LAB_CP'],'HostKt',root+'/lab.p12'],
                    env=env,stdin=sp.PIPE,stdout=sp.PIPE,text=True)
    def command(s):
        server.stdin.write(s+'\n')
        server.stdin.flush()
        return server.stdout.readline().strip()

    try:
        print('Server initialization ms', int(server.stdout.readline()))
        browser=pw.chromium.launch(executable_path=os.getenv('CHROMIUM','/usr/bin/chromium'),env=env,
               args=['--disable-background-networking','--no-proxy-server'])
        print('Linux Chromium',browser.version)
        tab=browser.new_page()
        url='https://127.0.0.1:18443/'
        requests=[]
        tab.on("request",lambda req:requests.append(req.url))
        tab.goto(url)
        def post(endpoint,headers={}):
            return tab.evaluate("""async ([url,headers])=>{
              const r=await fetch(url,{method:'POST',headers:{Authorization:'Bearer '+token,...headers}});
              return [r.status,await r.text()]
            }""",[endpoint,headers])
        assert post('read')[0]==403
        code=command('invite')
        assert post('pair',{'X-Code':'invalid'})[0]==403
        def pair(code):
            tab.fill('#code',code)
            tab.click('#pair')
            expect(tab.locator('#value')).not_to_have_text('Locked')
        pair(code)
        assert post('pair',{'X-Code':code})[0]==403
        other=browser.new_page()
        other.on("request",lambda req:requests.append(req.url))
        other.goto(url)
        other.fill('#code',command('invite'))
        other.click('#pair')
        expect(other.locator('#value')).to_have_text('0,100')
        other.fill('#amount','990')
        tab.fill('#amount','45050')
        tab.click('#save')
        expect(tab.locator('#value')).to_have_text('1,45050')
        other.click('#save')
        expect(other.locator('#msg')).to_contain_text('Conflict')
        expect(other.locator('#amount')).to_have_value('990')
        headers={'X-Rev':'0','X-Amount':'3','X-Operation':'other-edit'}
        assert post('write',headers)[0]==409
        headers['X-Rev']='1'
        assert post('write',headers)==[200,'saved']
        assert post('write',headers)==[200,'replayed']
        expect(tab.locator('#msg')).to_contain_text('Changed')
        tab.click('#save')
        expect(tab.locator('#msg')).to_contain_text('Conflict')
        expect(tab.locator('#amount')).to_have_value('45050')
        command('revoke')
        assert post('write',headers)[0]==403
        expect(tab.locator('#value')).to_have_text('Locked')
        expect(other.locator('#value')).to_have_text('Locked')
        pair(command('invite'))
        expect(tab.locator('#value')).to_have_text('2,3')
        tab.wait_for_timeout(3700)
        assert post('read')[0]==403
        expect(tab.locator('#value')).to_have_text('Locked')
        assert all(r.startswith(url) for r in requests)
        print('PASS pairing, local assets, edit, retry, stale conflict, change notice, revocation, timeout')
        print(next(line for line in Path('/proc',str(server.pid),'status').read_text().splitlines() if 'VmRSS' in line))
        browser.close()
    finally:
        server.stdin.close()
        server.wait(timeout=10)
