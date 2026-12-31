"""Apply Room's exported SQL to fresh SQLCipher files, exercising v1 to v2 and rollback."""
import json
import secrets
import tempfile
import unittest
from pathlib import Path
from ledger_test import connect
from contextlib import closing

SCHEMA=Path(__file__).resolve().parents[1]/"mobile/schemas/dev.mint.mobile.Database"

def tables(version):
    model=json.loads((SCHEMA/f"{version}.json").read_text())["database"]
    return {e["tableName"]:e["createSql"].replace("${TABLE_NAME}",e["tableName"]) for e in model["entities"]}

class StorageTest(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path=Path(self.tmp.name)/"fixture.db"
        self.key=secrets.token_bytes(32)
        self.db=connect(self.path,self.key)
        self.addCleanup(self.db.close)
        for sql in tables(1).values():
            self.db.execute(sql)
        self.db.execute("PRAGMA user_version=1")
        self.db.execute("INSERT INTO Head VALUES(1,23)")
        self.db.execute("INSERT INTO Block VALUES(0,?)",(b"synthetic prior ledger",))

    def assert_original(self,version):
        with closing(connect(self.path,self.key)) as c:
            self.assertEqual(c.execute("PRAGMA user_version").fetchone(),(version,))
            self.assertEqual(c.execute("SELECT * FROM Head").fetchall(),[(1,23)])
            self.assertEqual(c.execute("SELECT * FROM Block").fetchall(),[(0,b"synthetic prior ledger")])
            self.assertEqual(c.execute("PRAGMA cipher_integrity_check").fetchall(),[])

    def upgrade(self,interrupt=False):
        storage=(SCHEMA.parents[1]/"src/main/java/dev/mint/mobile/Storage.kt").read_text()
        sql=storage.split('db.execSQL("')[1].split('")')[0]
        with self.db:
            self.db.execute("BEGIN IMMEDIATE")
            self.db.execute(sql)
            self.db.execute("PRAGMA user_version=2")
            if interrupt:
                raise InterruptedError

    def test_migration(self):
        with self.assertRaises(InterruptedError):
            self.upgrade(True)
        self.assert_original(1)
        self.assertIsNone(self.db.execute("SELECT name FROM sqlite_master WHERE name='Scratch'").fetchone())
        self.upgrade()
        self.assert_original(2)
        with closing(connect(":memory:",self.key)) as fresh:
            for table,sql in tables(2).items():
                fresh.execute(sql)
                query=f"PRAGMA table_info({table})"
                self.assertEqual(fresh.execute(query).fetchall(),self.db.execute(query).fetchall())
        self.db.execute("INSERT INTO Scratch VALUES (1,?)",(b"temporary form",))
        self.assert_original(2)
        self.assertNotIn(b"synthetic prior ledger",self.path.read_bytes())

    def test_replacement_interruptions(self):
        self.upgrade()
        for i in range(4):
            with self.assertRaises(InterruptedError), self.db:
                self.db.execute("BEGIN IMMEDIATE")
                self.db.execute("DELETE FROM Block")
                for j in range(i):
                    self.db.execute("INSERT INTO Block VALUES(?,?)",(j,b"x"*262144))
                if i==3:
                    self.db.execute("UPDATE Head SET revision=24")
                raise InterruptedError
            self.assert_original(2)

if __name__=="__main__":
    unittest.main(verbosity=2)
