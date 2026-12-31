"""Illustrative SQLCipher query baselines. No UI or phone measurements."""
import secrets
import tempfile
from contextlib import closing
from pathlib import Path
from statistics import median
from time import perf_counter_ns
from ledger_test import connect

with tempfile.TemporaryDirectory() as root, closing(connect(Path(root)/'sample.db',secrets.token_bytes(32))) as db:
    print('SQLCipher',db.execute('pragma cipher_version').fetchone()[0])
    db.executescript('''
    CREATE TABLE sample(id INTEGER PRIMARY KEY,day INTEGER, category INTEGER,amount INTEGER);
    CREATE INDEX period ON sample(day DESC,id DESC);
    BEGIN;
    ''')
    db.executemany('INSERT INTO sample VALUES(?,?,?,?)',
                   ((i,i%1826,i%31,(i*137)%800000+1) for i in range(50000)))
    db.execute('COMMIT')
    for name,query in [
        ('latest 100','SELECT * FROM sample ORDER BY day DESC,id DESC LIMIT 100'),
        ('month','SELECT category,SUM(amount) FROM sample WHERE day BETWEEN 1700 AND 1730 GROUP BY category'),
        ('annual','SELECT category,SUM(amount) FROM sample WHERE day BETWEEN 1461 AND 1825 GROUP BY category')]:
        expected=db.execute(query).fetchall()
        timings=[]
        for _ in range(100):
            start=perf_counter_ns()
            result=db.execute(query).fetchall()
            timings.append((perf_counter_ns()-start)/1e6)
            assert result==expected
        print(name,'median %.3f ms, p95 %.3f ms'%(median(timings),sorted(timings)[94]))
