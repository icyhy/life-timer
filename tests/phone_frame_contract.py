from pathlib import Path
import unittest

src=Path(__file__).resolve().parents[1]/'app/src/main/java/org/lifetimer/app'
class Consent(unittest.TestCase):
    def test_confirm_only_on_sent(self):
        screen=(src/'FamilyScreen.kt').read_text()
        before,sent=screen.split('private fun FamilySent(')
        self.assertNotIn('api.display(',before)
        self.assertIn('FamilyConfirm("在相框展示"',sent)
        self.assertIn('api.display(state.link,work.id,enabled)',sent)
        self.assertIn('停止相框展示',sent)
        api=(src/'FamilyGateway.kt').read_text()
        self.assertIn('call("display",familyJson("link" to link,"id" to id,"enabled" to enabled))',api)
        self.assertIn('optJSONArray("displayed")',api)
