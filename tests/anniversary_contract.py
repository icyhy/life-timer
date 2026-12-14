from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


class AnniversaryContract(unittest.TestCase):
    def test_actions_stay_outside_the_scrolling_album(self):
        settings=(SRC / 'AnniversarySettings.kt').read_text()
        self.assertIn('LazyColumn(Modifier.weight(1f)',settings)
        self.assertIn('\n            ActionRow {',settings)

    def test_reading_uses_a_larger_image_than_picker_thumbnails(self):
        reader=(SRC / 'AnniversaryReader.kt').read_text()
        self.assertIn('reading=true',reader)
        self.assertIn('if(reading) 1440',(SRC / 'Pages.kt').read_text())

    def test_draft_selection_is_read_only_state(self):
        settings=(SRC / 'AnniversarySettings.kt').read_text()
        self.assertIn('mutableStateOf<List<String>>',settings)

    def test_cover_only_change_does_not_revoke_photos(self):
        guards=(SRC / 'MemorySources.kt').read_text().partition('override suspend fun write(value:Moment)')[2]
        self.assertTrue('cover=value.cover' in guards)
    def test_text_consent_is_not_a_second_route_to_unselected_images(self):
        text_reader=(SRC / 'HomeControls.kt').read_text().partition('if(readingHash==source.ref.hash)')[2]
        self.assertNotIn('.images()',text_reader)

    def test_home_offers_only_a_button_on_the_settled_anniversary(self):
        clock=(SRC / 'MainActivity.kt').read_text().partition('fun ClockPage(')[2]
        self.assertTrue('goal.anniversaryAt(now)' in clock)
        gate=clock.partition('goal.anniversaryAt(now)')[2].partition('ClockMemory(')[0]
        for hook in ('availablePhotos(m.id,data,home)', 'TextButton(onClick={readPhotos(m.id)}', '时光照片'):
            self.assertIn(hook, gate)
        for forbidden in ('Photo(', 'PhotoBitmap(', '.body', '.caption'):
            self.assertNotIn(forbidden, gate)

    def test_reader_resolves_live_grants_and_only_explicitly_opens_original(self):
        activity=(SRC / 'MainActivity.kt').read_text()
        self.assertTrue('AnniversaryReader(' in activity)
        self.assertIn('重看时光照片', (SRC / 'Pages.kt').read_text())
        reader=(SRC / 'AnniversaryReader.kt').read_text()
        for hook in ('readablePhotos(owner,pool)', 'collectAsStateWithLifecycle', '上一张', '下一张', '打开原手记', 'BackHandler', 'photo.date', 'photo.image.caption'):
            self.assertIn(hook, reader)
        self.assertNotIn('.images()', reader)
        self.assertEqual(reader.count('.body'),1)
        self.assertLess(reader.index('if(originalHash==photo.ref.hash)'),reader.index('.body'))

    def test_detail_edits_a_draft_without_writing_cover_or_journal(self):
        self.assertTrue('AnniversarySettings(' in (SRC / 'Pages.kt').read_text())
        ui = (SRC / 'AnniversarySettings.kt').read_text()
        for hook in ('HomeSwitch(', '清空', '取消', '保存', 'saveAnniversary(', 'rememberSaveable', 'LazyColumn', 'PhotoBitmap('):
            self.assertIn(hook, ui)
        self.assertEqual(ui.count('saveAnniversary('), 1)
        for forbidden in ('setCover(', 'allowMemory(', '.body', 'vm.write'):
            self.assertNotIn(forbidden, ui)

    def test_photo_consent_uses_the_guarded_local_store(self):
        model = SRC / 'AnniversaryPhotos.kt'
        self.assertTrue(model.is_file(), 'missing event/photo consent model')
        code = model.read_text()
        for hook in ('dependencies(parent,', 'token("entry",entry.id)', 'photoSwitch(owner)', 'allowed(it.ref)'):
            self.assertIn(hook, code)
        save = (SRC / 'Store.kt').read_text().partition('suspend fun saveAnniversary(')[2].partition('private val db')[0]
        for hook in ('db.withTransaction', 'RestoreRoom.snapshot', 'home.update', 'replacePhotos('):
            self.assertIn(hook, save)
        for name in ('Poster', 'Archive', 'DirectorySync', 'BackupMarkdown', 'BackupZip'):
            self.assertNotIn('anniversary', (SRC / (name + '.kt')).read_text().lower())

    def test_calendar_exposes_exact_anniversary_rule(self):
        self.assertTrue('boolean anniversaryAt(Instant now)' in (SRC / 'CalendarEngine.java').read_text())
