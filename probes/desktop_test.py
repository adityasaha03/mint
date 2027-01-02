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
    server=sp.Popen(['java','-cp',os.environ['LAB_CP'],'dev.mint.bridge.HostKt',root+'/lab.p12'],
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
        tab=browser.new_page(viewport={'width':1440,'height':940})
        url='https://127.0.0.1:18443/'
        requests=[]
        tab.on("request",lambda req:requests.append(req.url))
        tab.goto(url)
        tab.set_default_timeout(15000)
        errors=[]
        tab.on('pageerror',lambda exc:errors.append(str(exc)))
        csp_errors=[]
        tab.on('console',lambda msg: csp_errors.append(msg.text) if msg.type=='error' and 'Content Security Policy' in msg.text else None)
        btn=lambda name:tab.get_by_role('button',name=name,exact=True)
        def pair(answer):
            tab.get_by_label('Invitation code').fill(command('invite'))
            btn('Request access').click()
            expect(tab.get_by_text('and approve on your phone.',exact=False)).to_be_visible()
            assert 'Chicken biryani' not in tab.locator('body').inner_text()
            command(answer)
        pair('deny')
        expect(tab.get_by_text('Session paused')).to_be_visible()
        pair('approve')
        expect(tab.get_by_text('Chicken biryani')).to_be_visible()
        assert command('count')=='3'
        btn('New transaction').click()
        tab.get_by_label('Amount',exact=True).fill('350.75')
        tab.get_by_label('Note',exact=True).fill('Lunch')
        if os.getenv('MINT_CAPTURE'):tab.screenshot(path=os.environ['MINT_CAPTURE']+'/light.png')
        tab.keyboard.press('Control+s')
        expect(tab.locator('tbody').get_by_text("Lunch",exact=True)).to_be_visible()
        assert command('count')=='4'
        tab.get_by_text('Lunch',exact=True).click()
        tab.get_by_label('Note',exact=True).fill('Preserved correction')
        command('phone')
        expect(tab.get_by_text('Ledger changed.',exact=False)).to_be_visible()
        expect(tab.get_by_label('Note',exact=True)).to_have_value('Preserved correction')
        btn('Keep draft against current version').click()
        btn('Save changes').click()
        expect(tab.locator('tbody').get_by_text('Preserved correction',exact=True)).to_be_visible()
        assert command('count')=='4'
        btn('Batch entry').click()
        today=tab.evaluate("new Date().toLocaleDateString('sv-SE',{timeZone:'Asia/Dhaka'})")
        table='\n'.join(f"{today}\tExpense\tCash\t{'' if n==2 else 'Food'}\t20\tRow {n}" for n in range(5))
        tab.get_by_label('Paste rows').fill(table)
        btn('Preview rows').click()
        expect(tab.get_by_text('4 of 5 ready')).to_be_visible()
        expect(btn('Save all')).to_be_disabled()
        tab.on('dialog',lambda dialog:dialog.accept('500' if dialog.message=='Refund amount in taka' else dialog.default_value) if dialog.type=='prompt' else dialog.accept())
        btn('Save valid only').click()
        expect(tab.get_by_text('0 of 1 ready')).to_be_visible()
        assert command('count')=='8'
        tab.locator('tbody td:nth-child(5) select').select_option(label="Food")
        btn('Save all').click()
        expect(tab.locator('tbody')).to_have_count(0)
        assert command('count')=='9'
        btn('Recurring').click()
        btn('+ Schedule').click()
        tab.get_by_label('Repeat transaction').select_option(index=1)
        tab.get_by_label('Schedule name').fill('Monthly plan')
        tab.get_by_label('Subscription').check()
        btn('Save schedule').click()
        expect(tab.get_by_text('Monthly plan',exact=True)).to_be_visible()
        btn('Pause').click()
        expect(btn('Resume')).to_be_visible()
        btn('Resume').click()
        expect(btn('Pause')).to_be_visible()
        btn('Cancel').click()
        expect(tab.get_by_text('Cancelled')).to_be_visible()
        assert command('count')=='9'
        assert command('purchase')=='ok'
        btn('Installments').click()
        btn('Start plan').click()
        tab.get_by_label('Pay from').select_option(label='DBBL')
        tab.get_by_label('Down payment').fill('12000')
        btn('Create plan').click()
        expect(tab.get_by_text('Remaining ৳48,000',exact=False)).to_be_visible()
        btn('View plan').click()
        expect(tab.get_by_label('Principal')).to_have_value('4000')
        tab.get_by_label('Principal').fill('1500')
        btn('Record payment').click()
        expect(tab.get_by_text('Remaining ৳46,500',exact=False)).to_be_visible()
        btn('View plan').click()
        expect(tab.get_by_label('Principal')).to_have_value('2500')
        tab.get_by_label('Principal').fill('46501')
        btn('Record payment').click()
        expect(tab.get_by_role('status')).not_to_have_text('Saving…')
        assert command('count')=='12'
        btn('Fill remaining amount').click()
        btn('Record payment').click()
        expect(tab.get_by_text('Settled',exact=True)).to_be_visible()
        assert command('count')=='13'
        btn('Cards').click()
        btn('Card settings').click()
        tab.get_by_label('Credit limit',exact=True).fill('7500')
        tab.get_by_label('Estimated minimum').fill('500')
        btn('Save card settings').click()
        expect(tab.get_by_text('Over limit by ৳500',exact=True)).to_be_visible()
        btn('Record issued statement').click()
        tab.get_by_label('Issued debt').fill('8100')
        btn('Confirm statement').click()
        expect(tab.get_by_text('Recorded statement ·',exact=False)).to_be_visible()
        expect(tab.get_by_text('Recorded statement differs',exact=False)).to_be_visible()
        assert command('count')=='13'
        btn('Subscriptions').click()
        btn('Add subscription').click()
        tab.get_by_label('Service name').fill('Studio trial')
        tab.get_by_label('Free trial until first payment').check()
        tab.get_by_label('Renewal price').fill('120')
        btn('Save subscription').click()
        expect(tab.get_by_text('Studio trial · ৳120')).to_be_visible()
        btn('Change price').click()
        tab.get_by_label('New price').fill('165')
        btn('Save future price').click()
        expect(tab.get_by_text('Studio trial · ৳165')).to_be_visible()
        expect(tab.get_by_text('৳165 monthly equivalent · ৳1,980 annualized')).to_be_visible()
        assert command('count')=='13'
        btn('Bank plans').click()
        btn('New bank plan').click()
        tab.get_by_label('Plan name').fill('Bank earnings')
        tab.locator('.panel').get_by_role('combobox',name='Account').select_option(label='DBBL')
        # Use the start of the previous Dhaka month to get exactly one completed period.
        from datetime import date, timedelta
        today=date.fromisoformat(tab.get_by_label('Accrual starts').input_value())
        start=(today.replace(day=1)-timedelta(days=1)).replace(day=1)
        tab.get_by_label('Accrual starts').fill(start.isoformat())
        tab.get_by_label('Annual rate (%)').fill('6')
        btn('Save bank plan').click()
        expect(btn('Confirm posting')).to_be_visible()
        assert command('count')=='13'
        btn('Confirm posting').click()
        tab.get_by_label('Bank amount').fill('385')
        btn('Save amount').click()
        expect(btn('Save amount')).to_have_count(0)
        assert command('count')=='14'
        tab.locator('summary').filter(has_text='Rates and history').click()
        btn('Correct amount').click()
        tab.get_by_label('Bank amount').fill('390')
        btn('Save amount').click()
        expect(tab.get_by_text('Actual ৳390',exact=True)).to_be_visible()
        assert command('count')=='14'
        btn('Installments').click()
        btn('View plan').click()
        btn('Record refund').click()
        expect(tab.get_by_text('Refunds ৳500',exact=False)).to_be_visible()
        assert command('count')=='15'
        btn('Budgets').click()
        btn('New budget').click()
        tab.get_by_label('Base allocation').fill('100000')
        tab.get_by_label('Carry unused funds').check()
        tab.get_by_label('Cap %',exact=False).fill('10')
        btn('Preview budget').click()
        expect(tab.get_by_text('Preview only',exact=False)).to_be_visible()
        btn('Confirm change').click()
        expect(btn('Change this period')).to_be_enabled()
        btn('Change this period').click()
        tab.get_by_label('Period allocation',exact=False).fill('0')
        btn('Preview budget').click()
        expect(tab.get_by_text('Zero allocation',exact=False)).to_be_visible()
        btn('Confirm change').click()
        expect(btn('Change this period')).to_be_enabled()
        assert command('count')=='15'
        btn('Savings').click()
        btn('Create goal').click()
        tab.get_by_label('Goal name').fill('Camera')
        tab.locator('.panel').get_by_role('combobox',name='Held in').select_option(label='DBBL')
        tab.get_by_label('Goal target').fill('9000')
        btn('Save goal').click()
        btn('Add funds').click()
        tab.get_by_label('Amount in taka').fill('5000')
        btn('Reserve funds').click()
        expect(tab.get_by_text('Reserved ৳5,000 of ৳9,000',exact=False)).to_be_visible()
        btn('Release funds').click()
        tab.get_by_label('Amount in taka').fill('2500')
        btn('Confirm release').click()
        expect(tab.get_by_text('Reserved ৳2,500 of ৳9,000',exact=False)).to_be_visible()
        btn('Cancel goal').click()
        expect(tab.get_by_text('Cancelled',exact=True)).to_be_visible()
        assert command('count')=='15'
        assert command('recovery')=='ok'
        btn('Recurring').click()
        expect(tab.get_by_text('Paused dates',exact=True)).to_be_visible()
        btn('Check due').click()
        expect(btn('Link 07:57 payment')).to_be_visible()
        btn('Link 07:57 payment').click()
        expect(btn('Link 07:57 payment')).to_have_count(0)
        assert command('count')=='21'
        btn('Check due').click()
        expect(btn('Check due')).to_be_enabled()
        assert command('count')=='21'
        btn('Loans & bills').click()
        btn('New loan').click()
        tab.get_by_label('Person',exact=True).fill('Nora')
        tab.get_by_label('Principal',exact=True).fill('2000')
        tab.locator('.panel').get_by_role('combobox',name='Account').select_option(label='DBBL')
        btn('Save loan').click()
        expect(tab.get_by_text('Outstanding ৳2,000',exact=False)).to_be_visible()
        btn('Settle').click()
        tab.get_by_label('Principal',exact=True).fill('500')
        btn('Record settlement').click()
        expect(tab.get_by_text('Outstanding ৳1,500',exact=False)).to_be_visible()
        btn('Shared bills').click()
        btn('Split a bill').click()
        tab.get_by_label('Bill name').fill('Dinner')
        tab.get_by_label('Group (optional)').fill('Study group')
        tab.get_by_label('Total in taka').fill('2000')
        tab.locator('.panel').get_by_role('combobox',name='Account').select_option(label='DBBL')
        tab.locator('.panel').get_by_role('combobox',name='Bill category').select_option(label='Food')
        tab.get_by_label('Paid by Me').fill('2000')
        for i,name in enumerate(['Robin','Kim','Joe'],1):
            if i>1:btn('Add person').click()
            tab.get_by_label('Member '+str(i)).fill(name)
        btn('Preview split').click()
        expect(tab.get_by_text('Me · ৳500',exact=True)).to_be_visible()
        assert command('count')=='23'
        btn('Confirm split').click()
        expect(tab.get_by_text('Me paid ৳2,000 · Share ৳500')).to_be_visible()
        assert command('count')=='27'
        btn('Settle').first.click()
        btn('Record settlement').click()
        expect(tab.get_by_text('Robin → Me · Settled')).to_be_visible()
        assert command('count')=='28'
        tab.locator('summary').filter(has_text='Settlement summary').click()
        summary=tab.get_by_label('Settlement summary').input_value()
        assert 'Robin →' not in summary and 'DBBL' not in summary and 'Outstanding' in summary
        btn('Accounts').click()
        tab.get_by_text('DBBL',exact=True).click()
        expect(tab.get_by_text('Account history')).to_be_visible()
        btn('Calendar').click()
        expect(tab.locator('.calendar')).to_be_visible()
        btn('Transactions').click()
        btn('Toggle theme').click()
        expect(tab.locator('.dark')).to_be_visible()
        if os.getenv('MINT_CAPTURE'):tab.screenshot(path=os.environ['MINT_CAPTURE']+'/dark.png')
        assert command('sms')=='ok'
        btn('SMS review 1').click()
        btn('bKash · Cedar Cafe · ৳321').click()
        expect(btn('Confirm suggestion')).to_be_visible()
        assert command('confirmSms')=='ok'
        expect(tab.get_by_text('Ledger changed. Close and review the latest status.')).to_be_visible()
        expect(btn('SMS review')).to_be_visible()
        expect(btn('Confirm suggestion')).to_have_count(0)
        btn('Close').click()
        expect(tab.get_by_text('No pending messages')).to_be_visible()
        btn('Confirmed').click()
        expect(btn('bKash · Cedar Cafe · ৳321')).to_be_visible()
        assert command('count')=='29'
        assert 'private-raw-tail' not in tab.locator('body').inner_text()
        assert command('moreSms')=='ok'
        expect(btn('SMS review 2')).to_be_visible()
        btn('Pending').click()
        btn('bKash · Cedar Cafe · ৳321').first.click()
        btn('Ignore').click()
        expect(btn('SMS review 1')).to_be_visible()
        btn('Ignored').click()
        expect(btn('bKash · Cedar Cafe · ৳321')).to_be_visible()
        btn('Pending').click()
        btn('bKash · Cedar Cafe · ৳321').click()
        tab.locator(".panel").get_by_role("combobox",name="Category").select_option(label="Food")
        tab.get_by_label('Note',exact=True).fill('Second purchase')
        expect(btn('Confirm suggestion')).to_be_disabled()
        tab.get_by_label('I checked matches.',exact=False).check()
        btn('Confirm suggestion').click()
        expect(tab.get_by_text('No pending messages')).to_be_visible()
        assert command('count')=='30'
        command('revoke')
        expect(tab.get_by_text('Session paused')).to_be_visible()
        pair('approve')
        expect(btn('SMS review')).to_be_visible()
        btn('SMS review').click()
        expect(tab.get_by_text('No pending messages')).to_be_visible()
        assert command('count')=='30'
        assert command('analysis')=='ok'
        btn('Statistics').click()
        btn('Earlier month').click()
        tab.get_by_text('Search and filters').click()
        tab.get_by_placeholder('Tag',exact=True).fill('at21')
        expect(tab.locator('.analysis h1')).to_have_text('৳21,500')
        expect(tab.get_by_text('-14% vs',exact=False)).to_be_visible()
        tab.locator('.twocol').get_by_role('button').filter(has_text='Food').click()
        expect(tab.locator('.analysis h1')).to_have_text('৳5,375')
        with tab.expect_download() as download:
            btn('Export CSV').click()
        import csv
        with download.value.path().open(encoding='utf-8-sig') as file:
            result=list(csv.reader(file))
        assert result[1][1]==result[5][4]=='৳5,375'
        assert result[5][2]=='Food'
        tab.pdf(path=str(Path(root,'analytics.pdf')),format='A4')
        btn('Currencies').click()
        tab.get_by_label('BDT per unit').fill('120')
        btn('Save rate').click()
        expect(tab.get_by_text('USD ·',exact=False).filter(has_text='৳120').first).to_be_visible()
        btn('Import history').click()
        tab.get_by_label('History file').set_input_files('docs/phase7/example.csv')
        btn('Preview import').click()
        expect(tab.get_by_text('Sample cash · ৳0 → ৳3,960')).to_be_visible()
        btn('Import reviewed rows').click()
        expect(tab.get_by_text('Imported 4 rows')).to_be_visible()
        btn('Preview import').click()
        expect(tab.get_by_text('Ready 0 · linked 4',exact=False)).to_be_visible()
        expect(btn('Import reviewed rows')).to_be_disabled()
        tab.get_by_text('Encrypted backup',exact=True).click()
        assert command('export')=='ok'
        with tab.expect_download() as copy:
            btn('Download encrypted backup').click()
        encrypted=copy.value.path().read_bytes()
        assert encrypted.startswith(b'MINTBD01') and b'Sample cash' not in encrypted
        assert command('upload')=='ok'
        tab.get_by_label('Send backup to phone').set_input_files({'name':'sample.mint','mimeType':'application/octet-stream','buffer':encrypted})
        expect(tab.get_by_text('Review on phone before replacing any records.')).to_be_visible()
        assert command('inspect')=='true'
        btn('Transactions').click()
        btn('New transaction').click()
        tab.get_by_label('Amount',exact=True).fill('350.75')
        tab.get_by_label('Note',exact=True).fill('Two categories')
        btn('Split by category').click()
        tab.get_by_label('Add split category').select_option(index=1)
        allocations=tab.locator('label input[inputmode="decimal"]')
        allocations.nth(-2).fill('250')
        allocations.last.fill('100.75')
        tab.keyboard.press('Control+s')
        tab.locator('tbody').get_by_text('Two categories',exact=True).click()
        btn('Record linked refund').click()
        tab.get_by_label('Amount',exact=True).fill('10')
        tab.get_by_label('Note',exact=True).fill('Partial return')
        tab.keyboard.press('Control+s')
        expect(tab.locator('tbody').get_by_text('Partial return',exact=True)).to_be_visible()
        # Verify bulk edit blocks preview when a checked field is missing a value even if another field is valid
        tab.locator('tbody tr input[type="checkbox"]').first.check()
        tab.get_by_label('Change account').check()
        tab.get_by_label('Bulk tag mode').select_option('ADD')
        tab.get_by_label('Bulk tags').fill('audit')
        expect(tab.get_by_text('Choose a BDT account or uncheck Change account.')).to_be_visible()
        expect(btn('Preview impact')).to_be_disabled()
        tab.get_by_label('Change account').uncheck()
        expect(btn('Preview impact')).to_be_enabled()
        tab.get_by_role('region',name='Bulk edit').get_by_role('button',name='Clear selection',exact=True).click()
        tab.locator('tbody').get_by_text('Partial return',exact=True).click()
        tab.get_by_role('region',name='Edit transaction').get_by_text('Details',exact=True).click()
        # Real HTTPS PNG and PDF attachment upload + CSP preview check
        import base64
        valid_png=base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==')
        valid_pdf=b'%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Count 1/Kids[3 0 R]>>endobj\n3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 72 72]>>endobj\nxref\n0 4\n0000000000 65535 f \n0000000009 00000 n \n0000000056 00000 n \n0000000111 00000 n \ntrailer<</Size 4/Root 1 0 R>>\nstartxref\n178\n%%EOF\n'
        tab.get_by_label('Upload attachment').set_input_files({'name':'receipt.png','mimeType':'image/png','buffer':valid_png})
        expect(tab.get_by_text('receipt.png',exact=True)).to_be_visible()
        tab.get_by_label('Preview receipt.png').click()
        img=tab.locator('img.attachment-preview-img')
        expect(img).to_be_visible()
        assert tab.evaluate("() => { const el = document.querySelector('img.attachment-preview-img'); return !!(el && el.complete && el.naturalWidth > 0); }"), 'PNG preview failed to render (naturalWidth == 0)'
        tab.get_by_label('Upload attachment').set_input_files({'name':'invoice.pdf','mimeType':'application/pdf','buffer':valid_pdf})
        expect(tab.get_by_text('invoice.pdf',exact=True)).to_be_visible()
        tab.get_by_label('Preview invoice.pdf').click()
        frame=tab.locator('iframe.attachment-preview-frame')
        expect(frame).to_be_visible()
        assert (frame.get_attribute('src') or '').startswith('blob:https://127.0.0.1:18443/'), frame.get_attribute('src')
        tab.wait_for_timeout(300)
        assert not csp_errors, f'CSP violations during attachment preview: {csp_errors}'
        btn('Save changes').click()
        command('revoke')
        expect(tab.get_by_text('Session paused')).to_be_visible()
        assert 'Preserved correction' not in tab.locator('body').inner_text()
        assert all(
            r.startswith(url)
            or r.startswith('blob:'+url)
            or r.startswith('chrome-extension://mhjfbmdgcfjbbpaeojofohoefgiehjai/')
            or r.startswith('chrome://resources/')
            for r in requests
        ), requests
        assert not errors,errors
        print('PASS deny, approve, save, concurrent edit, retained draft, batch 4+1, scheduling, pause, resume, cancel, installments, overpayment rejection, cards, issued statement, free trial, price change, bank reconciliation, budget preview and overrides, savings, AT05 recovery, loan repayment, AT07 split and settlement, accounts, calendar, theme, AT24 simultaneous SMS review, import, backup transfer, split transaction, refund, revoke, local assets')
        browser.close()
    finally:
        server.stdin.close()
        server.wait(timeout=15)
