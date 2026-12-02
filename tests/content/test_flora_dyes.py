"""Check the seven archive-defined flora dye recipes and advancement bindings."""

import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RESOURCES = ROOT / 'src/gameplay/resources'
DATA = Path('data/bg_vampirebiome')
NS = 'bg_vampirebiome:'
CASES = (
    ('red_dye_from_eye_tall_plant', 'eye_tall_plant', 'red_dye'),
    ('black_dye_from_soul_plant', 'soul_plant', 'black_dye'),
    ('red_dye_from_dead_flower', 'dead_flower', 'gray_dye'),
    ('red_dye_from_despair_flower', 'despair_flower', 'gray_dye'),
    ('blue_dye_from_midnight_flower', 'midnight_flower', 'blue_dye'),
    ('black_dye_from_lost_plant', 'lost_plant', 'black_dye'),
    ('black_dye_from_tear_plant', 'tear_plant', 'black_dye'),
)


class FloraDyes(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_archive_generation_and_overwrite_rejection(self):
        with TemporaryDirectory() as scratch:
            args = [sys.executable, '-B', str(ROOT / 'tools/content/generate_flora_dyes.py'), str(ARCHIVE), scratch]
            output = Path(scratch)
            run = subprocess.run(args, capture_output=True, text=True)
            self.assertEqual((run.returncode, run.stdout, run.stderr), (0, 'Generated 14 flora dye resources.\n', ''))
            files = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(len(files), 14)
            for name, plant, dye in CASES:
                for path, value in expected(name, plant, dye).items():
                    self.assertEqual(json.loads(files[path]), value)
            run = subprocess.run(args, capture_output=True, text=True)
            first = min(files).as_posix()
            self.assertEqual((run.returncode, run.stdout, run.stderr),
                             (1, '', f'Flora dye import failed: output already exists: {first}\n'))
            self.assertEqual({p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}, files)

    def test_native_resources_for_all_seven_plants(self):
        for case in CASES:
            with self.subTest(recipe=case[0]):
                for file, value in expected(*case).items():
                    self.assertEqual(json.loads((RESOURCES / file).read_bytes()), value)


def expected(name, plant, dye):
    recipe_id = NS + name
    ingredient = NS + plant
    return {
        DATA / f'recipe/{name}.json': {'type': 'minecraft:crafting_shapeless', 'category': 'misc', 'group': dye,
                                       'ingredients': [ingredient], 'result': {'id': 'minecraft:' + dye, 'count': 1}},
        DATA / f'advancement/recipes/misc/{name}.json': {'parent': 'minecraft:recipes/root', 'criteria': {
            'has_plant': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': ingredient}]}},
            'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': recipe_id}},
        }, 'requirements': [['has_plant', 'has_the_recipe']], 'rewards': {'recipes': [recipe_id]}},
    }
