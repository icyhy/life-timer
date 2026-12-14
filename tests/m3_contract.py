"""Offline source contract: evaluate the production equality decision table, not Android code."""
import re
import unittest
from tempfile import TemporaryDirectory
from pathlib import Path

SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


class Merge(unittest.TestCase):
    def test_synthetic_directory_header_round_trip(self):
        src=(SRC/'SyncMerge.kt').read_text()
        prop=re.search(r'property=Regex\("""(.*?)"""\)',src)[1].replace(r'\p{L}\p{N}',r'\w')
        self.assertIsNone(re.fullmatch(prop,'foreign: "unterminated'), 'malformed quoted YAML must not fall back to plain text')
        with TemporaryDirectory() as temp:
            path=Path(temp)/'旧名.md'
            raw='---\r\nlt_id: "a"\r\n# 注释\r\nlt_title: "标题"  # 保留\r\ncustom: "[[a]]"\r\n---\r\n\r\n正文 [[b]]\r\n'
            path.write_bytes(raw.encode()); renamed=path.rename(path.with_name('新名.md'))
            text=renamed.read_bytes().decode(); start,header,body=text.split('---\r\n',2)
            fields=[re.fullmatch(prop,line) for line in header.split('\r\n')]
            self.assertEqual('"a"',next(m[3] for m in fields if m and m[1]=='lt_id'))
            edit=next(m for m in fields if m and m[1]=='lt_title')
            self.assertEqual(('lt_title',' ','"标题"','  # 保留'),edit.groups())
            replacement=f'{edit[1]}:{edit[2]}"新标题"{edit[4]}'
            renamed.write_bytes(('---\r\n'.join((start,header.replace(edit[0],replacement),body))).encode())
            self.assertEqual(raw.replace('"标题"','"新标题"').encode(),renamed.read_bytes())

    def test_unsupported_header_can_reserve_only_an_unambiguous_id(self):
        src=(SRC/'SyncMerge.kt').read_text()
        match=re.search(r'holdId=Regex\("""(.*?)"""\)',src)
        self.assertIsNotNone(match, 'reserve stable ID before writing other records')
        pattern=match[1].replace(r'\p{L}\p{N}',r'\w')
        for line in ['lt_id: fixed', 'lt_id: "家-1"', "lt_id: 'tag_a'"]:
            self.assertIsNotNone(re.fullmatch(pattern,line))
        for line in ['lt_id: *alias', 'lt_id: ../path', '  lt_id: nested']:
            self.assertIsNone(re.fullmatch(pattern,line))

    def test_crash_replay_refuses_unrelated_bytes(self):
        file = SRC / 'DirectorySync.kt'
        guard = re.search(r'fun replayable\(before:String\?,now:String\?,after:String\?\) = (.*)',
                          file.read_text() if file.exists() else '')
        self.assertIsNotNone(guard, 'replay must check both old and intended bytes')
        for before, now, after, allowed in [(None,None,'new',True),('old','new','new',True),
                ('old','old','new',True),('old',None,'new',False),('old','other','new',False)]:
            terms = {'now==before':now==before, 'now==after':now==after}
            self.assertEqual(allowed, any(terms[t.strip()] for t in guard[1].split('||')))

    def test_three_way_decisions(self):
        file = SRC / 'SyncMerge.kt'
        rules = re.findall(r'^\s*(local == remote|local == base|remote == base|else) -> Side\.(\w+)$',
                           file.read_text() if file.exists() else '', re.M)
        def decide(base, local, remote):
            conditions = {'else': True, 'local == remote': local == remote,
                          'local == base': local == base, 'remote == base': remote == base}
            return next((side for condition, side in rules if conditions[condition]), None)
        self.assertEqual('LOCAL', decide('old', 'new', 'old'))
        self.assertEqual('REMOTE', decide('old', 'old', 'new'))
        self.assertEqual('CONFLICT', decide('old', 'ours', 'theirs'))
        self.assertNotEqual('CONFLICT', decide(None, 'same', 'same'))


if __name__ == '__main__':
    unittest.main()
