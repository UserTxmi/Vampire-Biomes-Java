"""Compare the isolated Java trapdoor recipe outputs with the original pack."""

from itertools import product
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
GENERATOR = ROOT / 'tools/content/generate_trapdoor_recipes.py'
RESOURCES = ROOT / 'src/gameplay/resources'
DATA = Path('data/bg_vampirebiome')
FAMILIES = {'dead': 'trapdoor', 'profane': 'profane_trapdoor', 'plasmatic': 'plasmatic_trapdoor'}


def snapshot(output):
    return {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}


def run(output, archive=ARCHIVE):
    return subprocess.run([sys.executable, '-B', str(GENERATOR), str(archive), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


def matches(recipe, grid):
    """Resolve the checked-in shaped recipe's exact ingredients in a 3x3 grid."""
    pattern = recipe['pattern']
    height, width = len(pattern), len(pattern[0])
    for y, x in product(range(4 - height), range(4 - width)):
        candidate = [None] * 9
        for dy, row in enumerate(pattern):
            for dx, symbol in enumerate(row):
                candidate[(y + dy) * 3 + x + dx] = recipe['key'].get(symbol)
        if candidate == grid:
            return True
    return False


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
class TrapdoorRecipes(unittest.TestCase):
    def test_regeneration_shape_result_unlock_and_wood_isolation(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            root = Path(directory)
            for output in (root / 'first', root / 'second'):
                result = run(output)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Generated 6 trapdoor recipe resources.\n', ''))
            generated = snapshot(root / 'first')
            self.assertEqual(generated, snapshot(root / 'second'))
            expected = set()
            bp, = {n.split('/')[0] for n in archive.namelist() if ' BP/' in n}
            for family, source_name in FAMILIES.items():
                with self.subTest(family=family):
                    name = f'{family}_trapdoor'
                    source = json.loads(archive.read(f'{bp}/recipes/vp/blocks/{source_name}.json'))['minecraft:recipe_shaped']
                    rid = source['description']['identifier']
                    self.assertEqual(rid, f'bg_vampirebiome:{name}')
                    self.assertEqual(source['tags'], ['crafting_table'])
                    self.assertEqual(source['pattern'], ['XXX', 'XXX'])
                    plank = f'bg_vampirebiome:{family}_planks'
                    self.assertEqual(source['unlock'], [{'item': plank}])
                    self.assertEqual(source['result'], rid)
                    recipe_path = DATA / f'recipe/{name}.json'
                    advancement_path = DATA / f'advancement/recipes/building_blocks/{name}.json'
                    expected.update((recipe_path, advancement_path))
                    recipe = json.loads(generated[recipe_path])
                    advancement = json.loads(generated[advancement_path])
                    self.assertEqual(recipe, {
                        'type': 'minecraft:crafting_shaped', 'category': 'building', 'pattern': source['pattern'],
                        'key': source['key'], 'result': {'id': source['result'], 'count': 1},
                    })
                    self.assertEqual(advancement, {
                        'parent': 'minecraft:recipes/root',
                        'criteria': {
                            'has_planks': {'trigger': 'minecraft:inventory_changed',
                                           'conditions': {'items': [{'items': source['unlock'][0]['item']}]}},
                            'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': rid}},
                        },
                        'requirements': [['has_planks', 'has_the_recipe']], 'rewards': {'recipes': [rid]},
                    })
                    self.assertTrue(matches(recipe, [None] * 3 + [plank] * 6))
                    self.assertFalse(matches(recipe, [plank, plank, None] * 3))
                    self.assertFalse(matches(recipe, [plank] * 5 + [None] * 4))
                    predicate, = advancement['criteria']['has_planks']['conditions']['items']
                    for wrong in ['minecraft:oak_planks', *(f'bg_vampirebiome:{f}_planks' for f in FAMILIES if f != family)]:
                        self.assertFalse(matches(recipe, [wrong] * 6 + [None] * 3))
                        self.assertFalse(matches(recipe, [plank] * 5 + [wrong] + [None] * 3))
                        self.assertNotEqual(predicate['items'], wrong)
            self.assertEqual(set(generated), expected)
            for path in expected:
                self.assertEqual(generated[path], (RESOURCES / path).read_bytes(), str(path))

    def test_wrong_source_unlock_rejects_batch_without_output(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as original:
            root = Path(directory)
            changed = root / 'changed.mcaddon'
            with ZipFile(changed, 'w') as archive:
                for name in original.namelist():
                    if not name.endswith(tuple(f'/recipes/vp/blocks/{p}.json' for p in FAMILIES.values())):
                        continue
                    data = original.read(name)
                    if name.endswith('/plasmatic_trapdoor.json'):
                        doc = json.loads(data)
                        doc['minecraft:recipe_shaped']['unlock'] = [{'item': 'bg_vampirebiome:dead_planks'}]
                        data = json.dumps(doc).encode()
                    archive.writestr(name, data)
            output = root / 'output'
            result = run(output, changed)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (
                1, '', 'Trapdoor recipe import failed: unexpected source recipe for bg_vampirebiome:plasmatic_trapdoor\n',
            ))
            self.assertFalse(output.exists())

    def test_existing_target_prevents_all_writes(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            existing = DATA / 'recipe/profane_trapdoor.json'
            path = output / existing
            path.parent.mkdir(parents=True)
            path.write_bytes(b'keep')
            result = run(output)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (
                1, '', f'Trapdoor recipe import failed: output already exists: {existing.as_posix()}\n',
            ))
            self.assertEqual(snapshot(output), {existing: b'keep'})


if __name__ == '__main__':
    unittest.main()
