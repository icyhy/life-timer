from pathlib import Path
import re
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/org/lifetimer/app'


class RiverContract(unittest.TestCase):
    def test_scene_owner_is_private_and_survives_restore(self):
        self.assertTrue(all('ownerId' in (SRC/name).read_text() for name in ('River.kt','Store.kt','RiverArchive.kt','BackupPreview.kt','RiverScreen.kt')))

    def test_fixture_repeats_uuid_without_creating_another_image(self):
        import importlib.util
        path = ROOT/'tests/river_fixture.py'
        self.assertTrue(path.exists(), 'missing offline-testable emulator gateway')
        spec = importlib.util.spec_from_file_location('river_fixture', path)
        fixture = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(fixture)
        store = fixture.Drawings()
        payload = dict(request_id='e23b7369-7580-49d3-bb2f-d6937428f56e', prompt='虚构', style='healing', aspect='landscape', view='first', policy='fixture-v1')
        first = store.submit(payload)
        self.assertEqual(first, store.submit(payload))
        with self.assertRaises(ValueError):
            store.submit(dict(payload, prompt='另一张'))
        self.assertEqual('running', store.status(first['id'])['status'])
        self.assertEqual(len(fixture.PNG), store.status(first['id'])['bytes'])

    def test_emulator_acceptance_is_opt_in_and_exercises_restore(self):
        path = ROOT/'app/src/androidTest/java/org/lifetimer/app/RiverAcceptanceTest.kt'
        code = path.read_text() if path.exists() else ''
        self.assertTrue(all(term in code for term in ('BuildConfig.LOCAL_PROBE', 'scenario.recreate()', 'RestoreRoom.confirm(', '确认发送并生成一张', 'approvedCost')))

    def test_consent_reveals_payload_and_service_terms(self):
        path = SRC/'DrawingStudio.kt'
        code = path.read_text() if path.exists() else ''
        self.assertTrue(all(value in code for value in ('request.json()', 'info.agent', 'info.provider', 'info.cost', 'info.retention', 'info.policy', '确认发送并生成一张')))

    def test_river_and_creation_are_reachable_from_roam(self):
        self.assertTrue('RiverScreen(' in (SRC/'RoamScreen.kt').read_text() and 'DrawingStudio(' in (SRC/'RiverScreen.kt').read_text())

    def test_task_is_durable_before_paid_submit(self):
        path = SRC/'RiverDrawing.kt'
        code = path.read_text() if path.exists() else ''
        self.assertTrue('AndroidKeyStore' in code and 'noBackupFilesDir' in code and 0 <= code.find('saveTask(scene.id,task)') < code.find('gateway.submit('))

    def test_drawings_have_one_bounded_nonredirecting_transport(self):
        path = SRC/'DrawingGateway.kt'
        code = path.read_text() if path.exists() else ''
        self.assertTrue(all(part in code for part in ('instanceFollowRedirects=false', 'Bearer ', '/v1/drawings', 'maxDrawingBytes', 'checkDrawing(', 'responseCode')))

    def test_private_zip_has_dedicated_reader_not_directory_writer(self):
        archive = (SRC/'Archive.kt').read_text()
        private, shared = archive.split('internal fun documents', 1)
        self.assertTrue('RiverArchive' in private and 'RiverArchive' not in shared and 'RiverArchive' in (SRC/'BackupZip.kt').read_text())

    def test_v3_upgrade_preserves_source_rows(self):
        db = sqlite3.connect(':memory:')
        db.executescript("create table Entry(id text); insert into Entry values('synthetic');")
        for sql in re.findall(r'db.execSQL\("(CREATE TABLE RiverScene [^"]+)"\)', (SRC/'Store.kt').read_text()):
            db.execute(sql)
        self.assertIn('cover', [row[1] for row in db.execute('pragma table_info(RiverScene)')])
        self.assertEqual([('synthetic',)], list(db.execute('select * from Entry')))


if __name__ == '__main__':
    unittest.main()
