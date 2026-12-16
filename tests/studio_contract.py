"""Offline editor wiring. Prompt output is covered by DreamPromptTest."""
from pathlib import Path
import unittest


SRC = Path(__file__).resolve().parents[1] / 'app/src/main/java/org/lifetimer/app'


def code(name):
    return (SRC / f'{name}.kt').read_text()


class StudioContract(unittest.TestCase):
    def test_editor_renders_local_preview_from_current_inputs(self):
        self.assertIn('DreamStudio(title', code('RoamDreamEditor'))
        studio = code('DreamStudio')
        self.assertIn('if(!expanded) return', studio)
        self.assertIn('dreamPrompt(title,scene,style,orientation', studio)
        self.assertIn('Text(preview)', studio)

    def test_diary_requires_fresh_opt_in(self):
        studio = code('DreamStudio')
        self.assertIn('includeDiary by remember { mutableStateOf(false) }', studio)
        self.assertIn('if(includeDiary) diary else null', studio)
        self.assertIn('DreamStudio(title,diary={ diary })', code('RoamDreamEditor'))

    def test_only_copy_action_writes_exact_preview(self):
        studio = code('DreamStudio')
        self.assertRegex(studio, r'Button\(onClick=\{\s*clipboard\.setText\(AnnotatedString\(preview\)\)\s*copied=true\s*\}\) \{ Text\("复制提示词"\)')
        self.assertEqual(studio.count('clipboard.'), 1)

    def test_preview_explains_excerpt_limit_without_changing_drafts(self):
        self.assertIn('每项最多取 $promptExcerptLimit 个字', code('DreamStudio'))

    def test_recording_preview_requires_separate_action_and_preserves_notes(self):
        studio = code('DreamStudio')
        editor = code('RoamDreamEditor')
        self.assertTrue('onClick={ keepPrompt(preview) }' in studio)
        self.assertIn('把提示词记入生成说明', studio)
        self.assertIn('generationNote=appendPrompt(generationNote,preview)',editor)
        self.assertIn('showSource=true',editor)

    def test_editable_sources_round_trip_without_rewriting(self):
        editor = code('RoamDreamEditor')
        self.assertIn('if(showSource)', editor)
        save = editor.split('saves.save(vm,source.copy(')[1].split('additions=')[0]
        for prop, draft in [('contentType', 'contentType'), ('source', 'sourceText'), ('generationNote', 'generationNote')]:
            self.assertIn(f'{draft} by rememberSaveable {{ mutableStateOf(source.{prop}) }}', editor)
            self.assertRegex(save, rf'\b{prop}={draft}\s*[,)]')
            self.assertIn(f'{{ {draft}=it }}', editor)


if __name__ == '__main__':
    unittest.main()
