"""Open ReportTest fixtures with independent readers. Run after :ledger:test."""
from pathlib import Path
import csv, os, subprocess
import openpyxl
from playwright.sync_api import sync_playwright

base=next(root for root in [Path('ledger/build/report-fixtures'),Path('build/report-fixtures')] if root.is_dir()).resolve()
with (base/'sample.csv').open(encoding='utf-8-sig',newline='') as stream:
    rows=list(csv.reader(stream))
assert rows[1][1]==rows[5][4]=='৳5,375'
assert rows[5][8]=="'=1+1, বাংলা"
for name,n in [('sample',1),('large',2500)]:
    book=openpyxl.load_workbook(base/(name+'.xlsx'),read_only=True)
    cells=list(book.active.rows)
    assert not any(cell.data_type=='f' for row in cells for cell in row)
    assert cells[5][4].value=='৳5,375'
    if n==1:assert cells[5][8].value=='=1+1, বাংলা'
    else:assert '2499' in cells[2504][8].value
    book.close()
with sync_playwright() as pw:
    browser=pw.chromium.launch(executable_path=os.getenv('CHROMIUM','/usr/bin/chromium'))
    p=browser.new_page()
    p.goto((base/'locked.html').as_uri())
    p.fill('input','incorrect-password')
    p.click('button')
    p.get_by_text('Check your password',exact=False).wait_for()
    p.fill('input','fixture-only')
    with p.expect_download() as d:p.click('button')
    assert d.value.path().read_bytes()==(base/'sample.csv').read_bytes()
    for name in ['sample','large']:
        p.goto((base/(name+'.html')).as_uri())
        p.emulate_media(media='print')
        assert p.evaluate('document.body.scrollWidth<=innerWidth')
        pdf=base/(name+'.pdf')
        p.pdf(path=pdf,format='A4',prefer_css_page_size=True)
        data=subprocess.check_output(['pdftotext',str(pdf),'-']).decode()
        assert '5,375' in data
        if name=='large':assert '2499' in data
    browser.close()
print('PASS independent CSV, XLSX, password download, PDF and long report checks')
