"""Offline source wiring checks for the phone frame draft and SAF export."""
from pathlib import Path
import re
import unittest


SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


class FramePhoneContract(unittest.TestCase):
    def test_settings_embeds_frame_after_home(self):
        pages = (SRC / 'Pages.kt').read_text()
        self.assertTrue(re.search(r'HomeSettings\(vm\)\s+HorizontalDivider\(\)\s+FramePhone\s*\{', pages),
                        'My settings must show the frame draft after HomeSettings')

    def phone_source(self):
        path = SRC / 'FramePhone.kt'
        self.assertTrue(path.is_file(), 'Missing phone frame editor')
        return path.read_text()

    def test_offline_preview_uses_shared_style_and_supported_lights(self):
        phone = self.phone_source()
        for hook in ('时光相框', 'rememberSaveable', 'FrameStyle(', 'FrameArtwork(style)',
                     'Sail.entries', 'it.label', 'style.code()'):
            self.assertIn(hook, phone)
        self.assertEqual(set(re.findall(r'Scene\.([A-Z]+)\b', phone)),
                         {'AUTO', 'DAWN', 'DAY', 'DUSK', 'NIGHT'})
        for forbidden in ('Scene.entries', 'LifeViewModel', 'Snapshot', 'SharedPreferences', 'androidx.room'):
            self.assertNotIn(forbidden, phone)

    def test_exports_displayed_code_off_main(self):
        phone = self.phone_source()
        self.assertIn('CreateDocument("text/plain")', phone)
        self.assertRegex(phone, r'val code\s*=\s*style\.code\(\)')
        self.assertIn('Text(code', phone)
        self.assertRegex(phone, r'pendingCode\s*=\s*code\s+launcher\.launch')
        self.assertRegex(phone, r'val payload\s*=\s*pendingCode')
        self.assertRegex(phone, r'(?s)withContext\(Dispatchers\.IO\)\s*\{[^}]*openOutputStream\(uri\)[^}]*write\(payload')


if __name__ == '__main__':
    unittest.main()
