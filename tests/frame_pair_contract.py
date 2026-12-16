"""Offline source wiring; FramePair*Test exercises the actual Kotlin behavior."""
from pathlib import Path
import unittest


ROOT = Path(__file__).resolve().parents[1]
SHARED = 'shared/src/main/java/org/lifetimer/app/'
PHONE = 'app/src/main/java/org/lifetimer/app/'
FRAME = 'frame/src/main/java/org/lifetimer/frame/'
JVM = 'frame/src/test/java/org/lifetimer/app/'


class FramePairContract(unittest.TestCase):
    def source(self, path):
        self.assertTrue((ROOT / path).is_file(), f'Missing {path}')
        return (ROOT / path).read_text()

    def test_checked_numeric_protocol_and_behavior_tests(self):
        protocol = self.source(SHARED + 'FramePairCode.kt')
        for hook in ('FrameStyle.fromIndex', 'pairCode(', 'parseTicket(', 'parseReceipt(', 'epochMinute'):
            self.assertIn(hook, protocol)
        self.assertNotIn('import android.', protocol)
        self.assertIn('everyStyleAndSingleDigitError', self.source(JVM + 'FramePairCodeTest.kt'))

    def test_offline_state_transitions(self):
        state = self.source(SHARED + 'FramePairState.kt')
        for hook in ('FrameReceiver', 'FrameSender', 'parseReceipt(', 'parseTicket(', 'preview(', 'applyTicket(', 'unlink('):
            self.assertIn(hook, state)
        self.assertNotIn('import android.', state)
        self.assertIn('lostReceiptAndRestart', self.source(JVM + 'FramePairStateTest.kt'))

    def test_frame_uses_saved_state_and_explicit_actions(self):
        frame = self.source(FRAME + 'FrameActivity.kt')
        for hook in ('FrameReceiver.restore(', 'Random.nextInt(', 'frame.offer(', 'frame.preview(',
                     'frame.applyTicket(', 'versionName', 'frame.receipt', 'frame.legacy(',
                     'FrameUnlinkDialog(', 'frame.unlink()', 'remove("style")', 'next.record()',
                     'Dispatchers.IO', '.commit()', 'verticalScroll(', 'OpenDocument()'):
            self.assertIn(hook, frame)
        ui = self.source(SHARED + 'FramePairUi.kt')
        self.assertIn('KeyboardType.Number', ui)
        self.assertIn('确认解除', ui)

    def test_phone_issues_from_editor_and_checks_returned_receipt(self):
        phone = self.source(PHONE + 'FramePhone.kt')
        for hook in ('FramePhoneStore(', 'store.sender.style', 'store.sender.edit(', 'FramePhonePair(store)', 'FrameArtwork(style)'):
            self.assertIn(hook, phone)
        pairing = self.source(PHONE + 'FramePhonePair.kt')
        for hook in ('FrameSender.restore(', 'next.record()', 'sender.link(', 'sender.issue()', 'sender.confirm(',
                     'sender.confirmation', 'sender.ticket', 'FrameUnlinkDialog(', 'sender.unlink()', '已生效', '等待同步'):
            self.assertIn(hook, pairing)

    def test_legacy_apply_returns_to_artwork_and_explains_invalidated_receipt(self):
        frame = self.source(FRAME + 'FrameActivity.kt')
        self.assertIn('save(frame.legacy(legacy), closeAfterSave = true)', frame)
        self.assertIn('if (closeAfterSave) open = false', frame)
        self.assertIn('原回执已失效', frame)


if __name__ == '__main__':
    unittest.main()
