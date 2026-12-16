"""Offline migration contract: execute production SQL against the exported v1 schema."""
import json
import re
import sqlite3
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/org/lifetimer/app'


class Migration(unittest.TestCase):
    def test_week_markers_follow_the_foreground_clock(self):
        grid=(SRC / 'Pages.kt').read_text().split('fun WeekGrid(',1)[1].split('fun Timeline(',1)[0]
        self.assertRegex(grid, r'val counts=remember\([^)]*\bnow\b[^)]*\)')

    def test_multi_photo_notes_have_renderable_links(self):
        for name in ['Archive','BackupMarkdown']:
            self.assertTrue('albumLinks(' in (SRC / f'{name}.kt').read_text(), name)

    def test_missing_new_draft_cannot_create_an_orphan(self):
        restore=(SRC / 'RestoreRoom.kt').read_text().partition('suspend fun record(')[2].partition('suspend fun confirm')[0]
        self.assertTrue('image.id in staged || image.id in existing' in restore)

    def test_external_anchor_blocks_event_recycling(self):
        store=(SRC / 'Store.kt').read_text().partition('suspend fun recycleEvent')[2]
        self.assertTrue('require(event.parent in affected)' in store, 'external countdown would silently become a fixed date')

    def test_drilldown_uses_week_range_and_keeps_pages(self):
        pages=(SRC / 'Pages.kt').read_text()
        activity=(SRC / 'MainActivity.kt').read_text()
        self.assertTrue('weekStart(' in pages and 'HistoryFilter(' in pages)
        self.assertTrue('SaveableStateProvider' in activity and 'weekTimeline' in activity)

    def test_album_is_not_dropped_by_archive_or_recovery(self):
        for name in ['Archive', 'BackupZip', 'BackupPreview', 'RestoreRoom']:
            with self.subTest(name=name):
                self.assertTrue('.images()' in (SRC / f'{name}.kt').read_text(), name)

    def test_old_photo_and_deleted_event_survive_upgrade(self):
        schema = json.loads((ROOT / 'app/schemas/org.lifetimer.app.LifeDb/1.json').read_text())
        db = sqlite3.connect(':memory:')
        for entity in schema['database']['entities']:
            table = entity['tableName']
            db.execute(entity['createSql'].replace('${TABLE_NAME}', table))
            values = [0 if prop['affinity'] == 'INTEGER' else '' for prop in entity['fields']]
            db.execute(f'insert into `{table}` values ({",".join("?" * len(values))})', values)
        db.execute("update Entry set id='journal', picture='abcd', body='原文'")
        db.execute("update Moment set state='deleted'")
        original = {}
        for entity in schema['database']['entities']:
            columns = ','.join('`' + prop['columnName'] + '`' for prop in entity['fields'])
            query = f"select rowid,{columns} from `{entity['tableName']}` order by rowid"
            original[query] = db.execute(query).fetchall()
        store = (SRC / 'Store.kt').read_text()
        for sql in re.findall(r'db\.execSQL\("([^"]+)"\)', store):
            db.execute(sql)
        self.assertEqual(('abcd', '原文', '', 0), db.execute('select picture,body,album,deleted from Entry').fetchone())
        self.assertEqual(('deleted', ''), db.execute('select state,cover from Moment').fetchone())
        for query, rows in original.items():
            self.assertEqual(rows, db.execute(query).fetchall())
        self.assertIn('.addMigrations(MIGRATION_1_2,MIGRATION_2_3,MIGRATION_3_4)', store)

    def test_trash_restore_changes_only_selected_flag(self):
        db = sqlite3.connect(':memory:')
        db.execute('create table Entry (id text, deleted integer, album text)')
        db.executemany('insert into Entry values (?,0,?)', [('j','aa:;bb:'), ('other','cc:')])
        sql = re.search(r'@Query\("(UPDATE Entry SET deleted=[^"]+)"\)', (SRC / 'Store.kt').read_text())
        self.assertIsNotNone(sql, 'must update a tombstone, never physically remove the row')
        for flag in (1,0):
            db.execute(sql[1], dict(id='j', deleted=flag))
            self.assertEqual([('j',flag,'aa:;bb:'),('other',0,'cc:')], list(db.execute('select * from Entry')))


if __name__ == '__main__':
    unittest.main()
