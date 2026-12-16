from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]

class FrameContract(unittest.TestCase):
    def test_independent_application(self):
        self.assertIn('include(":frame")', (ROOT / 'settings.gradle.kts').read_text())
        self.assertIn('applicationId = "org.lifetimer.frame"', (ROOT / 'frame/build.gradle.kts').read_text())
        import xml.etree.ElementTree as ET
        manifest=ET.parse(ROOT / 'frame/src/main/AndroidManifest.xml')
        self.assertEqual([tag.get('{http://schemas.android.com/apk/res/android}name') for tag in manifest.findall('uses-permission')], ['android.permission.INTERNET'])
