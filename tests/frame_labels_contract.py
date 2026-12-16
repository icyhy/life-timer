from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class FrameLabels(unittest.TestCase):
    def test_manual_flow_names_the_same_code_at_both_ends(self):
        sender = (ROOT / 'app/src/main/java/org/lifetimer/app/FramePhonePair.kt').read_text()
        receiver = (ROOT / 'frame/src/main/java/org/lifetimer/frame/FrameActivity.kt').read_text()
        self.assertTrue('生成同步码' in sender and '12 位同步码' in receiver)
        self.assertIn('五位设置码', receiver)
        self.assertNotIn('票', receiver + sender)
