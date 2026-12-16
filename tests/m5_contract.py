"""Offline Compose wiring checks; calendar and storage behavior run separately in JUnit."""
from pathlib import Path
import unittest

SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


class HarborWiring(unittest.TestCase):
    def test_preview_edits_a_draft_not_memory_or_live_settings(self):
        self.assertIn('EventStyleButton(d,vm)', (SRC / 'Pages.kt').read_text())
        editor = (SRC / 'HarborEditor.kt').read_text()
        for hook in ('rememberSaveable', '恢复默认', '取消', '保存', '前一天', '当天', '次日',
                     'styleFor(', 'withStyle(', 'Lake(', 'harborFrame('):
            self.assertIn(hook, editor)
        self.assertEqual(editor.count('home.update'), 1)
        for forbidden in ('ClockMemory', '.seen(', 'allowMemory', 'vm.write'):
            self.assertNotIn(forbidden, editor)

    def test_pager_resolves_current_event_and_passes_frame_to_shared_canvas(self):
        clock = (SRC / 'MainActivity.kt').read_text()
        for hook in ('items.getOrNull(pager.currentPage)', 'styleFor(', 'harborFrame(',
                     'style.scene(', 'Lake(past,scene,', 'home.still', 'goal.count(now,m.unit)'):
            self.assertIn(hook, clock)
        shared = SRC.parents[6] / 'shared/src/main/java/org/lifetimer/app'
        self.assertIn('drawHarbor(', (shared / 'Lake.kt').read_text())
        drawing = (shared / 'HarborDrawing.kt').read_text()
        for hook in ('frame.progress', 'frame.lit', 'Brush.radialGradient', 'Sail.CLAY', 'Sail.APRICOT', 'Sail.LAKE'):
            self.assertIn(hook, drawing)


if __name__ == '__main__':
    unittest.main()
