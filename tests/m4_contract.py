"""Offline wiring checks complementary to the executable model/DAO tests."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


class HomeWiring(unittest.TestCase):
    def test_settings_and_clock_share_scene_and_motion_controls(self):
        clock = (SRC / 'MainActivity.kt').read_text()
        ui = (SRC / 'HomeControls.kt').read_text() if (SRC / 'HomeControls.kt').exists() else ''
        lake = (SRC.parents[6] / 'shared/src/main/java/org/lifetimer/app/Lake.kt').read_text()
        for text in ('home.scene.at(', 'home.still', 'Lifecycle.State.RESUMED'):
            self.assertIn(text, clock)
        for text in ('Scene.NIGHT', 'drawOval', 'MotionDurationScale', 'Lifecycle.State.RESUMED'):
            self.assertIn(text, lake)
        for text in ('Scene.entries', '减少动态', '首页回忆', 'Lake('):
            self.assertIn(text, ui)
        self.assertIn('HomeSettings(vm)', (SRC / 'Pages.kt').read_text())

    def test_only_settled_foreground_page_can_consume_a_memory(self):
        clock = (SRC / 'MainActivity.kt').read_text()
        self.assertRegex(clock, r'if\([^\n]*i==pager.settledPage[^\n]*!pager.isScrollInProgress[^\n]*\)')
        self.assertIn('ClockMemory(', clock)
        ui = (SRC / 'HomeControls.kt').read_text()
        for text in ('remember(data,owner,day)', 'remember(sources,home,day)', 'LaunchedEffect(', 'seen(', '回到时光', '隐藏这条'):
            self.assertIn(text, ui)
        self.assertIn('boundsInWindow()', ui)

    def test_consent_is_item_specific_and_local_only(self):
        store = (SRC / 'Store.kt').read_text()
        self.assertIn('HomeFile(File(app.noBackupFilesDir', store)
        self.assertIn('HomeDao(it.rawDao(),home)', store)
        self.assertGreaterEqual((SRC / 'Pages.kt').read_text().count('MemoryPermission('), 2)
        for filename in ('Poster.kt', 'Archive.kt', 'DirectorySync.kt', 'BackupMarkdown.kt'):
            self.assertNotIn('HomePrefs', (SRC / filename).read_text())

    def test_compact_text_and_reader_survive_rotation_without_saving_prose(self):
        clock = (SRC / 'MainActivity.kt').read_text()
        self.assertIn('fontScale', clock)
        ui = (SRC / 'HomeControls.kt').read_text()
        self.assertIn('readingHash', ui)
        self.assertIn('readingHash==source.ref.hash', ui)


if __name__ == '__main__':
    unittest.main()
