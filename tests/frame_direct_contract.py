import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main/java/org/lifetimer/app'
FRAME = ROOT / 'frame/src/main/java/org/lifetimer/frame'


class DirectBinding(unittest.TestCase):
    def test_phone_wire_routes(self):
        api = (APP / 'FamilyGateway.kt').read_text()
        for route in ('frame_bind', 'frame_direct_state', 'frame_direct_add', 'frame_direct_remove', 'frame_unbind'):
            self.assertIn('"' + route + '"', api, route)
        self.assertNotIn('frame_pair_code', api)

    def test_settings_and_visible_version_have_independent_entry(self):
        settings = (APP / 'Pages.kt').read_text()
        self.assertTrue('DirectFrameScreen(' in settings and 'FramePhone { direct=true }' in settings)
        self.assertIn('管理直连相框', (APP / 'FramePhone.kt').read_text())
        river = (APP / 'RiverScreen.kt').read_text()
        self.assertTrue('DirectFrameScreen(' in river and 'direct(work.version)' in river)
        self.assertIn('scene.ownerId=="self" && !scene.hidden', river)

    def test_frame_routes_use_existing_transport(self):
        feed = (FRAME / 'FrameFeed.kt').read_text()
        self.assertTrue('"frame_pair_code"' in feed and '"frame_unbind"' in feed)
        self.assertNotIn('frame_direct_add', feed)
        self.assertIn('FrameBindingControls(', (FRAME / 'FrameActivity.kt').read_text())
