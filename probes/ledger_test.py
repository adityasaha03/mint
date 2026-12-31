"""Host-only destructive tests use a fresh, private temporary directory per case."""
import os
import secrets
import subprocess
import sys
import tempfile
import unittest
from concurrent.futures import ThreadPoolExecutor
from contextlib import closing
from pathlib import Path

import sqlcipher3 as db


def connect(path, key):
    if key is None:
        raise PermissionError("Key unavailable")
    con = db.connect(str(path), isolation_level=None, timeout=10)
    con.execute('PRAGMA key = "x\'%s\'"' % key.hex())
    con.execute("PRAGMA foreign_keys=ON")
    return con


def post(con, op, expected, legs, match=None, interrupt=False):
    """A committed request receipt and all its account movements share a transaction."""
    with con:
        con.execute("BEGIN IMMEDIATE")
        payload = repr((expected, legs, match))
        prior = con.execute("SELECT payload FROM receipt WHERE id=?", (op,)).fetchone()
        if prior:
            if prior[0] != payload:
                raise ValueError("operation ID reused for a different request")
            return "replayed"
        if match and con.execute("SELECT 1 FROM receipt WHERE source=?", (match,)).fetchone():
            return "review"
        con.execute("INSERT INTO receipt VALUES (?,?,?)", (op, payload, match))
        changes = {}
        for account, amount in legs:
            changes[account] = changes.get(account,0) + amount
        for index, (account, amount) in enumerate(changes.items()):
            changed = con.execute("UPDATE account SET amount=amount+?, rev=rev+1 "
                                  "WHERE id=? AND rev=?", (amount, account, expected[account]))
            if changed.rowcount != 1:
                raise ValueError("stale revision")
            con.executemany("INSERT INTO leg VALUES (?,?,?)", [(op,a,v) for a,v in legs if a==account])
            if index == 0 and interrupt == "kill":
                os._exit(17)
            if index == 0 and interrupt:
                raise InterruptedError
    return "committed"


class Ledger(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = Path(self.tmp.name) / 'synthetic.db'
        self.key = secrets.token_bytes(32)
        self.c = connect(self.path, self.key)
        self.addCleanup(self.c.close)
        self.c.executescript("""
        CREATE TABLE account(id TEXT PRIMARY KEY, amount INTEGER NOT NULL, rev INTEGER NOT NULL);
        CREATE TABLE receipt(id TEXT PRIMARY KEY, payload TEXT NOT NULL, source TEXT UNIQUE);
        CREATE TABLE leg(op TEXT REFERENCES receipt(id), account TEXT REFERENCES account(id), delta INTEGER);
        INSERT INTO account VALUES ('bank',3000000,0),('wallet',450000,0),('cash',200000,0);
        """)

    def state(self):
        return self.c.execute("SELECT * FROM account ORDER BY id").fetchall()

    def test_lost_ack_and_restart(self):
        args = ('move',{'bank':0,'wallet':0},[('bank',-501000),('wallet',500000)])
        self.assertEqual(post(self.c,*args),'committed')
        with closing(connect(self.path,self.key)) as reopened:
            self.assertEqual(post(reopened,*args),'replayed')
            with self.assertRaises(ValueError):
                post(reopened,'move',{'cash':0},[('cash',100)])
        self.assertEqual(self.state(),[('bank',2499000,1),('cash',200000,0),('wallet',950000,1)])

    def test_interrupted_transfer_and_batch(self):
        initial = self.state()
        with self.assertRaises(InterruptedError):
            post(self.c,'move',{'bank':0,'wallet':0},[('bank',-501000),('wallet',500000)],interrupt=True)
        with self.assertRaises(ValueError):
            post(self.c,'batch',{'cash':0,'wallet':0,'bank':9},[('cash',1),('wallet',2),('bank',3)])
        self.assertEqual(self.state(),initial)
        for table in ('leg','receipt'):
            self.assertEqual(self.c.execute('SELECT count(*) FROM '+table).fetchone()[0],0)

    def test_process_death(self):
        state = self.state()
        stop = subprocess.run([sys.executable,__file__,'--interrupt',str(self.path)],input=self.key)
        self.assertEqual(stop.returncode,17)
        with closing(connect(self.path,self.key)) as fresh:
            self.assertEqual(fresh.execute('SELECT * FROM account ORDER BY id').fetchall(),state)
            self.assertEqual(fresh.execute("SELECT count(*) FROM receipt").fetchone()[0],0)
            self.assertEqual(fresh.execute("SELECT count(*) FROM leg").fetchone()[0],0)
            self.assertEqual(fresh.execute('PRAGMA integrity_check').fetchone()[0],'ok')

    def test_parallel(self):
        def writer(args):
            with closing(connect(self.path,self.key)) as c:
                try:
                    return post(c,*args)
                except ValueError:
                    return 'conflict'
        with ThreadPoolExecutor(max_workers=3) as ex:
            same=[(q,{'cash':0},[('cash',-100)]) for q in ['tab1','tab2','phone']]
            self.assertCountEqual(ex.map(writer,same),['committed','conflict','conflict'])
            independent=[(q,{q:0},[(q,300)]) for q in ['wallet','bank']]
            self.assertEqual(list(ex.map(writer,independent)),['committed']*2)
            matches=[(q,{'cash':1},[('cash',-45000)],'confirmed-occurrence-01')
                     for q in ['manual','schedule','sms']]
            self.assertCountEqual(ex.map(writer,matches),['committed','review','review'])
        self.assertEqual(dict((n,v) for n,v,_ in self.state())['cash'],154900)

    def test_four_explicit_rows_with_one_retained_draft(self):
        drafts = [(i, 'food' if i != 3 else None, -100*i) for i in range(1,6)]
        selected = {1,2,4,5}
        valid = [("cash",delta) for i,category,delta in drafts if category and i in selected]
        self.assertEqual(len(valid),len(selected))
        self.assertEqual(post(self.c,"batch",{"cash":0},valid),"committed")
        self.assertEqual(post(self.c,"batch",{"cash":0},valid),"replayed")
        self.assertEqual([i for i,_,_ in drafts if i not in selected],[3])
        self.assertEqual(self.c.execute("SELECT amount,rev FROM account WHERE id='cash'").fetchone(),(198800,1))
        self.assertEqual(self.c.execute("SELECT count(*) FROM leg").fetchone(),(4,))

    def test_key_denial_and_restore(self):
        with self.assertRaises(PermissionError):
            connect(self.path,None)
        self.assertNotIn(b'CREATE TABLE',self.path.read_bytes())
        backup=Path(self.tmp.name)/'backup.db'
        recovery=secrets.token_bytes(32)
        self.c.execute('ATTACH DATABASE ? AS recovery KEY "x\'%s\'"' % recovery.hex(), (str(backup),))
        self.c.execute("SELECT sqlcipher_export('recovery')")
        self.c.execute('DETACH DATABASE recovery')
        with closing(connect(backup,recovery)) as recovered:
            self.assertEqual(recovered.execute('SELECT * FROM account ORDER BY id').fetchall(),self.state())
            self.assertEqual(recovered.execute('PRAGMA cipher_integrity_check').fetchall(),[])
        with closing(connect(backup,self.key)) as wrong:
            with self.assertRaises(db.DatabaseError):
                wrong.execute('SELECT * FROM account').fetchall()


if __name__=='__main__':
    if sys.argv[1:2]==['--interrupt']:
        c=connect(sys.argv[2],sys.stdin.buffer.read())
        c.execute('BEGIN IMMEDIATE')
        c.execute("UPDATE account SET amount=1 WHERE id='cash'")
        os._exit(17)
    unittest.main(verbosity=2)
