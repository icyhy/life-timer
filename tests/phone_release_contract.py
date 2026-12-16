from pathlib import Path
import re
import unittest


class PhoneReleaseContract(unittest.TestCase):
    def test_phone_release_identity(self):
        config = (Path(__file__).resolve().parents[1] / 'app/build.gradle.kts').read_text()
        code = re.search(r'^\s*versionCode\s*=\s*(\d+)\s*$', config, re.MULTILINE)
        name = re.search(r'^\s*versionName\s*=\s*"([^"]+)"\s*$', config, re.MULTILINE)
        assert code is not None and name is not None
        self.assertEqual((int(code[1]), name[1]), (19, '0.13.2'))
        frame = (Path(__file__).resolve().parents[1] / 'frame/build.gradle.kts').read_text()
        self.assertIn('versionCode = 4', frame)
        self.assertIn('versionName = "0.13.0"', frame)


if __name__ == '__main__':
    unittest.main()
