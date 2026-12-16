"""Offline wiring checks. Behavioral tests live alongside the Kotlin backup tests."""
from pathlib import Path
import json
import re
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/org/lifetimer/app'


def source(name):
    return (SRC / (name + '.kt')).read_text()


class DreamData(unittest.TestCase):
    def test_export_verifies_no_dream_was_omitted(self):
        self.assertTrue('backup.scan.data.dreams==data.dreams' in source('Store'))

    def test_archive_preview_shows_dream_count(self):
        self.assertTrue('records.dreams.size' in source('ArchiveButton'))

    def test_restore_commits_only_new_dreams_with_photos(self):
        confirm = source('RestoreRoom').split('suspend fun confirm(')[1]
        self.assertTrue('dream.id in add' in confirm and 'install(dream.photoIds())' in confirm and 'dao.write(dream)' in confirm)

    def test_preview_compares_rows_photos_and_dependencies(self):
        preview = source('BackupPreview')
        self.assertTrue(all(key in preview for key in ('data.dreams.forEach', 'local.dreams.flatMap', 'scan.data.dreams.flatMap', 'is Dream -> listOf(row.eventId)')))

    def test_zip_verifies_dream_attachments(self):
        self.assertTrue('scan.data.dreams' in source('BackupZip') and 'BackupZip.albumLimit' in source('BackupZip'))

    def test_sync_never_loads_or_accepts_dreams(self):
        self.assertTrue('RestoreRoom.snapshot(' not in source('DirectorySync') and 'allowDreams=false' in source('SyncMerge') and 'require(allowDreams)' in source('BackupMarkdown'))

    def test_zip_decodes_every_dream_field_and_checks_links(self):
        reader = source('BackupMarkdown').partition('"dream" ->')[2].partition('"statistic" ->')[0]
        self.assertTrue(all(key in reader for key in ('generation_note','content_type','source','album_files','photoIds()', 'removeSuffix', 'validate()')))

    def test_zip_writes_dream_rows_and_images(self):
        archive = source('Archive')
        self.assertTrue('includeDreams=true' in archive and 'in data.dreams' in archive and 'dream.photoIds().map(filename)' in archive)

    def test_recovery_keeps_committed_dream_photos(self):
        self.assertIn('backupDreams().flatMap { it.photoIds() }', source('RestoreRoom').split('suspend fun syncSnapshot')[0])

    def test_save_uses_owned_files_and_rollback(self):
        save = source('RestoreRoom').partition('suspend fun saveDream(')[2].partition('suspend fun record(')[0]
        self.assertTrue('suspend fun saveDream(dream:Dream' in source('Store') and all(x in save for x in ('copyPhoto(', 'retained.all', 'withTransaction', 'files.rollback()', 'dao.write(')))

    def test_dream_validates_photo_ids_and_metadata(self):
        model = source('Dream')
        self.assertTrue(all(part in model for part in ('fun Dream.photoIds()', 'distinct()', 'LocalDate.parse(date)', 'AlbumImage(', 'contentType in', 'style in', 'light in')))

    def test_live_and_zip_snapshots(self):
        self.assertTrue('combine(dao.dreams())' in source('Store') and 'dao.backupDreams()' in source('RestoreRoom'))

    def test_v2_upgrade_is_additive(self):
        store = source('Store')
        self.assertRegex(store, r'Dream::class,RiverScene::class\], version=4\)')
        schema = json.loads((ROOT / 'app/schemas/org.lifetimer.app.LifeDb/2.json').read_text())
        db = sqlite3.connect(':memory:')
        for table in schema['database']['entities']:
            db.execute(table['createSql'].replace('${TABLE_NAME}', table['tableName']))
        before = db.iterdump()
        old = set(before)
        for sql in re.findall(r'db\.execSQL\("([^"]+)"\)', store.split('val MIGRATION_2_3=')[1].split('@Database')[0]):
            db.execute(sql)
        self.assertTrue(old <= set(db.iterdump()))
        self.assertEqual(['id','title','date','diary','eventId','deleted','style','light','still','album','source','contentType','generationNote'],
                         [row[1] for row in db.execute('pragma table_info(Dream)')])


if __name__ == '__main__':
    unittest.main()
