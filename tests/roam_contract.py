"""Offline wiring checks; RoamDateTest exercises the date rules on the JVM."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/org/lifetimer/app'


def source(name):
    path = SRC / name
    return path.read_text() if path.exists() else ''


class RoamContract(unittest.TestCase):
    def test_queued_lake_style_does_not_restore_a_recycled_dream(self):
        writes = source('RoamSaves.kt').partition('fun changeScene(')[2].partition('fun save(')[0]
        self.assertTrue('vm.snapshot.value.dreams' in writes and '!it.deleted' in writes,
                        'Apply only the lake settings to the still-active saved record')
        self.assertIn('look.applyTo(stored)', writes)

    def test_lake_controls_update_immediately_and_saves_outlive_the_scene(self):
        writes = source('RoamSaves.kt')
        self.assertTrue('previous?.join()' in writes, 'Serialize explicit edits, even after leaving the scene')
        self.assertIn('viewModelScope.launch', writes)
        self.assertIn('mutableStateMapOf', writes)
        screen = source('RoamScreen.kt')
        for token in ('DreamLake(', 'home.still', 'saves.changeScene(', 'saves.display(', 'exampleStyle', 'onExit={lake=""}'):
            self.assertIn(token, screen)
        self.assertLess(screen.index('val dreamScroll='), screen.index('DreamLake('))

    def test_picked_photos_are_imported_on_save_and_reopened_by_local_id(self):
        editor = source('RoamDreamEditor.kt')
        self.assertTrue('OpenMultipleDocuments' in editor, 'Use the SAF multi-image picker')
        self.assertIn('"image/*"', editor)
        self.assertIn('additions=', editor)
        shelf = source('RoamDreams.kt')
        self.assertIn('dream.photoIds()', shelf)
        self.assertIn('PhotoBitmap(', shelf)
        self.assertNotIn('openInputStream', editor)

    def test_dream_changes_are_explicit_and_keep_existing_fields(self):
        editor = source('RoamDreamEditor.kt')
        self.assertTrue('source.copy(' in editor, 'Edit the existing dream; do not replace its identity or album')
        for token in ('title.isNotBlank()', 'date.isBlank()', 'roamIsoDate(', '未来日记 · 想象', '"" to "不关联"'):
            self.assertIn(token, editor)
        screen = source('RoamScreen.kt')
        for token in ('编辑原稿', '移入回收站', '恢复', 'copy(deleted=!dream.deleted)'):
            self.assertIn(token, screen)
        self.assertIn('vm.saveDream(', source('RoamSaves.kt'))

    def test_dream_shelf_is_available_when_empty_and_distinguishes_imagination(self):
        shelf = source('RoamDreams.kt')
        self.assertTrue('退休后的一天' in shelf, 'Offer a lake example without creating a record')
        for token in ('未来日记 · 想象', '去湖边', 'ZIP', '目录同步', '未定日期', 'dream.date', '回收站'):
            self.assertIn(token, shelf)
        self.assertIn('RoamExample(', source('RoamScreen.kt'))

    def test_calendar_navigation_never_mutates_the_store_or_home_focus(self):
        calendar = source('RoamCalendar.kt')
        self.assertTrue('onRoamDay(day)' in calendar, 'Show resolved events for the tapped date')
        for token in ('今天', '上一年', '下个月', '选中', 'roamAge(', '.involves(', 'state=="active"', 'onDay('):
            self.assertIn(token, calendar)
        self.assertNotIn('LifeViewModel', calendar)
        self.assertNotIn('saveDream', calendar)
        screen = source('RoamScreen.kt')
        for token in ('rememberSaveable', 'rememberLazyListState()', 'RoamCalendar(', 'LocalWallTime.current'):
            self.assertIn(token, screen)

    def test_date_slice_preserves_precision_and_zone(self):
        dates = source('RoamDate.kt')
        self.assertTrue('day in first..last' in dates, 'Match the whole resolved civil-date window')
        for token in ('phase(now)', 'zone.id', 'ageOn(', '尚未出生', '生日未填写', '待确认'):
            self.assertIn(token, dates)

    def test_dream_provenance_is_visible_without_opening_the_editor(self):
        card = source('RoamDreams.kt').partition('fun RoamDreamCard(')[2].partition('fun RoamPhotos(')[0]
        for token in ('dream.contentType', '含 AI 生成', '本人原作','dream.source', 'dream.generationNote', '查看来源'):
            self.assertTrue(token in card, token)

    def test_selected_dream_picture_opens_in_a_bounded_swipe_view(self):
        photos = source('RoamDreams.kt').partition('fun RoamPhotos(')[2]
        for token in ('查看大图','HorizontalPager(', 'initialPage=', 'photos[page]', 'full=true','关闭大图','onDismissRequest'):
            self.assertTrue(token in photos, token)

    def test_river_is_root_with_one_dream_filter(self):
        roam, river = source('RoamScreen.kt'), source('RiverScreen.kt')
        self.assertFalse('if(river)' in roam or 'FilterChip(' in roam, 'intermediate calendar / dream shelf still present')
        self.assertTrue('RiverScreen(' in roam and 'onClick={page="calendar"}' in river)
        self.assertEqual(river.count('listOf("全部","回忆","梦想")'),1)
        self.assertTrue('新建梦想' not in roam and 'create("梦想","")' in river)

    def test_home_entry_even_without_events(self):
        main = source('MainActivity.kt')
        actions = main.partition('ActionRow(Modifier.padding(horizontal=8.dp))')[2].partition('if (items.isEmpty())')[0]
        self.assertTrue('TextButton(onClick=roam)' in actions and '时光漫游' in actions,
                        'Clock action row must open roam outside the empty/nonempty branch')
        self.assertIn('roaming -> roaming=false', main)
        self.assertIn('SaveableStateProvider("clock")', main)
        self.assertIn('RoamScreen(', main)


if __name__ == '__main__':
    unittest.main()
