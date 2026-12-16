import unittest
import xml.etree.ElementTree as ET
from pathlib import Path


FRAME = Path(__file__).resolve().parents[1] / 'frame/src/main'
SRC = FRAME / 'java/org/lifetimer/frame'
ANDROID = '{http://schemas.android.com/apk/res/android}'


class FrameFeedContracts(unittest.TestCase):
    def source(self, name):
        path = SRC / (name + '.kt')
        self.assertTrue(path.is_file(), name + ' is missing')
        return path.read_text()

    def test_private_read_only_transport(self):
        manifest = ET.parse(FRAME / 'AndroidManifest.xml')
        self.assertIn('android.permission.INTERNET', [p.get(ANDROID + 'name')
                      for p in manifest.findall('uses-permission')])
        self.assertEqual(manifest.find('application').get(ANDROID + 'usesCleartextTraffic'), 'false')
        transport = self.source('FrameFeed')
        for contract in ('File(noBackupFilesDir, "frame.json")', 'Regex("[A-Za-z0-9_-]{43}")',
                         'uri.scheme == "https"', 'uri.rawUserInfo == null', 'uri.rawQuery == null',
                         'uri.rawFragment == null', '"/v1/family/frame"', 'HttpsURLConnection',
                         'requestMethod = "POST"', '"Authorization", "Bearer ', '"Content-Type", "application/json"',
                         'instanceFollowRedirects = false', 'useCaches = false', '"no-store"',
                         'connectTimeout =', 'readTimeout =', 'responseCode == 200', 'disconnect()',
                         'readBounded(', 'JsonToken.END_DOCUMENT', 'JsonToken.STRING', 'name !in fields'):
            self.assertIn(contract, transport)
        for forbidden in ('android.util.Log', 'printStackTrace', 'HostnameVerifier', 'SSLSocketFactory',
                          'FileOutputStream', 'getExternalFilesDir', 'cacheDir'):
            self.assertNotIn(forbidden, transport)

    def test_reply_is_validated_before_bitmap_allocation(self):
        reply = self.source('FrameReply')
        for contract in ('fields.isEmpty()', 'hashPattern.matches(sha)', 'sha == after',
                         'Base64.getDecoder()', 'MAX_BASE64', 'MAX_PNG', 'MessageDigest.getInstance("SHA-256")',
                         'PNG_SIGNATURE', '"IHDR"', '1..2048', '"IEND"', 'CRC32'):
            self.assertIn(contract, reply)
        display = self.source('FramePhoto')
        self.assertLess(display.index('inJustDecodeBounds = true'), display.index('val bitmap ='))
        for contract in ('"image/png"', 'outWidth in 1..2048', 'outHeight in 1..2048'):
            self.assertIn(contract, display)

    def test_ui_lifecycle(self):
        screen=self.source('FrameActivity')
        for text in ('onResume()', 'onPause()', 'slides.stop()', 'noBackupFilesDir', 'ContentScale.Fit', '暂停轮播', '恢复轮播', 'keepScreenOn'):
            self.assertIn(text,screen)

    def test_session_lease_and_pause(self):
        session = self.source('FrameSlideshow')
        for contract in ('SystemClock.elapsedRealtime()', 'INTERVAL = 15_000L', 'LEASE = 30_000L',
                         'val deadline = started + LEASE', 'expireJob = scope.launch',
                         'delay(deadline - now())', 'check(now() < deadline)', 'now() < expiresAt',
                         'delay(started + INTERVAL - now())', 'loadJob?.cancel()', 'playJob?.cancel()',
                         'photo = null', 'if (paused) return', 'withContext(io)', 'throw cancelled'):
            self.assertIn(contract, session)
