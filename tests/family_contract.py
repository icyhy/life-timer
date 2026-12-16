import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'app/src/main/java/org/lifetimer/app'


def source(name):
    path = SRC / (name + '.kt')
    return path.read_text() if path.exists() else ''


class FamilyContract(unittest.TestCase):
    def test_only_current_relationship_can_say_waiting(self):
        ui = source('FamilyScreen')
        self.assertIn('"waiting" -> Text("等待 ${state.peer}', ui)
        self.assertNotIn('已接受，等待对方确认', ui, 'stale waiting message')

    def test_pause_and_deadline_invalidate_images_and_requests(self):
        screen, session = source('FamilyScreen'), source('FamilySession')
        for flag in ('Lifecycle.Event.ON_PAUSE', 'onDispose', 'session?.close()', 'LocalSaveableStateRegistry provides null'):
            self.assertIn(flag, screen)
        for flag in ('SystemClock.elapsedRealtime', 'scope.cancel()', 'images.clear()', 'familyDeadline(started)', 'minOf(', 'snapshot=null'):
            self.assertIn(flag, session)
        self.assertRegex(screen, r'onClick=\{session.cancelRequest\(\)\}.*停止等待')
        self.assertIn('operation?.cancel()', session)

    def test_pair_states_and_confirmed_retry_wired(self):
        ui = source('FamilyScreen') + source('FamilyShare')
        for flag in ('"invited"','"waiting"','"review"','"paired"','api.confirm(', 'api.disconnect(',
                     'api.invite(', 'api.accept(', 'api.revoke(', 'session.send(', 'PasswordVisualTransformation',
                     'familyReceived(', '我的分享', '确认分享', '重试同一笔'):
            self.assertIn(flag, ui)
        send = source('FamilySession').partition('fun send(')[2]
        self.assertRegex(send, r'(?s)persistPending\(.+api\.share\(.+acknowledged\(')

    def test_minimal_wire_fields_and_transport(self):
        api = source('FamilyGateway')
        for name, fields in {'invite':['name'], 'accept':['code','name'], 'confirm':['link'],
                             'disconnect':['link'], 'state':[], 'image':['link','id'], 'revoke':['link','id']}.items():
            method = re.search(r'fun '+name+r'\([^\n]+', api)
            self.assertIsNotNone(method, name)
            self.assertEqual(fields, re.findall(r'"(\w+)" to ', method.group()))
        wire = re.search(r'fun shareBody\(.+?\n\}', api, re.S)
        self.assertIsNotNone(wire)
        self.assertEqual(set(re.findall(r'"(\w+)" to ', wire.group())),
                         set('link id title kind when start end sha256 png'.split()))
        for flag in ('gatewayBase(base)', '/v1/family/', 'Bearer $token', 'instanceFollowRedirects=false',
                     'useCaches=false', 'invokeOnCancellation', 'code!=200'):
            self.assertIn(flag, api)

    def test_private_storage_and_selected_png_only(self):
        store = source('FamilyStore')
        for flag in ('DrawingVault(context,"family")','scene.art()', 'Bitmap.CompressFormat.PNG',
                     'Base64.getEncoder()', 'persistPending', 'art.hash'):
            self.assertIn(flag, store)
        self.assertNotRegex(store, r'scene\.(photos|story|journal)|art\.prompt')
        self.assertIn('android:allowBackup="false"', (ROOT/'app/src/main/AndroidManifest.xml').read_text())
        for path in ('Archive','BackupZip','DirectorySync','RiverArchive'):
            self.assertNotIn('FamilyStore', source(path))

    def test_river_and_selected_version_open_family(self):
        river = source('RiverScreen')
        self.assertRegex(river, r'onClick=\{page="family"\}.*那时的我们')
        self.assertIn('share(work.version)', river)
        self.assertIn('FamilyScreen(', river)

    def test_offline_demo_opens_same_draggable_gallery(self):
        ui = source('FamilyScreen')
        self.assertRegex(ui, r'onClick=\{demo=true\}.*虚构')
        self.assertIn('FamilyDemo {', ui)
        gallery = source('FamilyGallery')
        self.assertRegex(gallery, r'fun FamilyDemo\([^}]+FamilyGallery\(')
        for flag in ('detectHorizontalDragGestures', '时间未定', '这里还没有展示的画',
                     'ORIENTATION_LANDSCAPE', '等末班船', '到家前下了雨'):
            self.assertIn(flag, gallery)


if __name__ == '__main__':
    unittest.main()
