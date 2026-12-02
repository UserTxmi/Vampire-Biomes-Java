import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

from test_branches import BRANCH_NAMES, BRANCH_RECIPES
from test_logs import LOG_GENERATOR, LOG_NAMES, LOG_REPORT, WOOD_NAMES
from test_plank_fences import FENCE_NAMES
from test_plank_shapes import SHAPE_NAMES
from test_planks import NAMES as PLANK_NAMES
from test_plasmatic_logs import (
    PLASMATIC_FENCES, PLASMATIC_NAMES, PLASMATIC_PLANK, PLASMATIC_PLANK_NAMES, PLASMATIC_SHAPES, PLASMATIC_WOOD,
)

from test_profane_sapling import SAPLING
from test_profane_vine import VINE


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
GENERATOR = ROOT / 'tools/content/generate.py'
RESOURCES = ROOT / 'src/main/resources'
NS = 'bg_vampirebiome'
NAMES = {
    'elder_vampire_heart': 'Elder Vampire Heart',
    'hunter_heart': 'Hunter Heart',
    'plasmatic_bone': 'Plasmatic Bone',
    'vampiric_heart': 'Vampiric Heart',
    'villager_heart': 'Villager Heart',
    'mossy_rocks': 'Mossy Rocks',
    'rocks': 'Rocks',
    'plasmatic_bricks': 'Plasmatic Bricks',
    'skull_block': 'Skull Block',
}
TEXTURES = {
    'elder_vampire_heart': '9e4f3b6d5178ffc3d5b31386549f223d03d95f220ceaa827bd52b7b6dd38eacb',
    'hunter_heart': 'be4d6dccc81ea992c6a41b1198fd6f26949dc08165d14db4a867f9527ef24d0e',
    'plasmatic_bone': 'b3af7924589bff35362ef47ea1b5cfee07e36ca29937ffdb7eb8d39863eb64d7',
    'vampiric_heart': '807198b8d59af7a74194b0d1fe75c4bab33a16e6a41e999c0d0a49ba0cf0534e',
    'villager_heart': '72137c076179d42971d042d380cf1efafc752f2e4950cc6dad5c81aafc3e2455',
    'mossy_rocks': '5b07d691eb456505dcc499ceddf35ace2eb39c11c7a7f3dbe194a547040e3a15',
    'rocks': '27d6cf7f9619d01f734d76d3e4dd3b5cba17a9ec67437c0a629f6ee67d5b9bbe',
    'plasmatic_bricks': 'c0eb04a9c42ccec598d5b6c2ac9607c06eb3bd320bfde51c4864612ca1f3254d',
    'skull_block': '76470fffcaa5766c5a63148196c3ea84190b46a3542fe308026827a8f2716ec6',
}
PLASMATIC_BONE = 'plasmatic_bone'
BLOCK_RECIPES = {
    'mossy_rocks': ([' I ', 'IXI', ' I '], {'I': 'minecraft:cobblestone', 'X': 'minecraft:moss_block'}, 4,
                    'minecraft:cobblestone'),
    'rocks': (['A'], {'A': 'minecraft:cobblestone'}, 4, 'minecraft:cobblestone'),
    'plasmatic_bricks': (['XXX', 'III', 'XXX'], {'X': 'minecraft:nether_brick', 'I': f'{NS}:plasma_drop'}, 3,
                         f'{NS}:plasma_drop'),
    'skull_block': (['AAA', 'AAA', 'AAA'], {'A': 'minecraft:bone'}, 3, 'minecraft:bone'),
}
WOOD_RECIPES = {
    'dead_wood': f'{NS}:dead_log', 'profane_wood': f'{NS}:profane_log', 'plasmatic_wood': f'{NS}:plasmatic_log',
}
WOOD_PATTERN = ['AA', 'AA']
BONE_PATTERN = ['AAA', 'ABA', 'AAA']
BONE_KEY = {'A': f'{NS}:plasma_drop', 'B': 'minecraft:bone'}
REPORT = (
    'Imported 5 standalone items, 4 blocks with block items, 5 recipes, 4 loot tables, 9 textures.\n'
    'Skipped bg_vampirebiome:mossy_rocks_slab: output not in slice\n'
    'Skipped bg_vampirebiome:mossy_rocks_stair: output not in slice\n'
    'Skipped bg_vampirebiome:mossy_rocks_wall: output not in slice\n'
    'Skipped bg_vampirebiome:plasmatic_bricks_slab: output not in slice\n'
    'Skipped bg_vampirebiome:plasmatic_bricks_stair: output not in slice\n'
    'Skipped bg_vampirebiome:plasmatic_bricks_wall: output not in slice\n'
    'Skipped bg_vampirebiome:rocks_slab: output not in slice\n'
    'Skipped bg_vampirebiome:rocks_stair: output not in slice\n'
    'Skipped bg_vampirebiome:rocks_wall: output not in slice\n'
)


def load(path):
    return json.loads(path.read_text(encoding='utf-8'))


def checked_in_bytes(path):
    payload = path.read_bytes()
    # Compare generated JSON with its canonical LF form on CRLF checkouts too.
    return payload.replace(b'\r\n', b'\n') if path.suffix == '.json' else payload


class JavaContentTest(unittest.TestCase):
    def test_item_assets_preserve_names_textures_and_model_references(self):
        assets = RESOURCES / 'assets' / NS
        names = load(assets / 'lang/en_us.json')
        self.assertEqual({p.stem for p in (assets / 'items').glob('*.json')},
                         NAMES.keys() | LOG_NAMES.keys() | WOOD_NAMES.keys() | PLANK_NAMES.keys()
                         | SHAPE_NAMES.keys() | FENCE_NAMES.keys() | set(PLASMATIC_NAMES)
                         | set(PLASMATIC_PLANK_NAMES) | set(BRANCH_NAMES) | {VINE, SAPLING})
        for name, display_name in NAMES.items():
            with self.subTest(name=name):
                block = name in BLOCK_RECIPES
                kind = 'block' if block else 'item'
                ref = f'{NS}:{kind}/{name}'
                self.assertEqual(names[f'{kind}.{NS}.{name}'], display_name)
                self.assertEqual(load(assets / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': ref}
                })
                self.assertEqual(load(assets / f'models/{kind}/{name}.json'), {
                    'parent': 'minecraft:block/cube_all' if block else 'minecraft:item/generated',
                    'textures': {'all' if block else 'layer0': ref},
                })
                if block:
                    self.assertEqual(load(assets / f'blockstates/{name}.json'), {
                        'variants': {'': {'model': ref}}
                    })
                texture = assets / f'textures/{kind}/{name}.png'
                self.assertEqual(hashlib.sha256(texture.read_bytes()).hexdigest(), TEXTURES[name])

    def test_supported_recipes_and_unlocks(self):
        data = RESOURCES / 'data' / NS
        self.assertEqual({p.stem for p in (data / 'recipe').glob('*.json')},
                         BLOCK_RECIPES.keys() | WOOD_RECIPES.keys() | PLANK_NAMES.keys()
                         | SHAPE_NAMES.keys() | FENCE_NAMES.keys() | set(PLASMATIC_PLANK_NAMES)
                         | BRANCH_RECIPES | {PLASMATIC_BONE})
        for name, (pattern, key, count, trigger_item) in BLOCK_RECIPES.items():
            with self.subTest(name=name):
                item = f'{NS}:{name}'
                self.assertEqual(load(data / f'recipe/{name}.json'), {
                    'type': 'minecraft:crafting_shaped', 'category': 'building',
                    'pattern': pattern, 'key': key, 'result': {'id': item, 'count': count},
                })
                advancement = load(data / f'advancement/recipes/building_blocks/{name}.json')
                self.assertEqual(advancement, {
                    'parent': 'minecraft:recipes/root',
                    'criteria': {
                        'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                           'conditions': {'items': [{'items': trigger_item}]}},
                        'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': item}},
                    },
                    'requirements': [['has_ingredient', 'has_the_recipe']],
                    'rewards': {'recipes': [item]},
                })

    def test_wood_recipes_and_ingredient_only_unlocks(self):
        data = RESOURCES / 'data' / NS
        advancements = data / 'advancement/recipes'
        for name, ingredient in WOOD_RECIPES.items():
            with self.subTest(name=name):
                item = f'{NS}:{name}'
                self.assertEqual(load(data / f'recipe/{name}.json'), {
                    'type': 'minecraft:crafting_shaped', 'category': 'building',
                    'pattern': WOOD_PATTERN, 'key': {'A': ingredient}, 'result': {'id': item, 'count': 3},
                })
                self.assertEqual(load(advancements / f'building_blocks/{name}.json'), {
                    'parent': 'minecraft:recipes/root',
                    'criteria': {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                                    'conditions': {'items': [{'items': ingredient}]}}},
                    'requirements': [['has_ingredient']],
                    'rewards': {'recipes': [item]},
                })
        for name in (WOOD_NAMES.keys() | PLASMATIC_WOOD) - WOOD_RECIPES.keys():
            self.assertEqual(list(advancements.rglob(f'{name}.json')), [])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_wood_source_recipes(self):
        with ZipFile(ARCHIVE) as archive:
            for name in WOOD_NAMES.keys() | PLASMATIC_WOOD:
                with self.subTest(name=name):
                    path, = (path for path in archive.namelist() if path.endswith(f'/recipes/vp/blocks/{name}.json'))
                    source = json.loads(archive.read(path).decode('utf-8-sig'))['minecraft:recipe_shaped']
                    if name in WOOD_RECIPES:
                        item = f'{NS}:{name}'
                        ingredient = WOOD_RECIPES[name]
                        self.assertEqual(source, {
                            'description': {'identifier': item}, 'tags': ['crafting_table'],
                            'pattern': WOOD_PATTERN, 'key': {'A': {'item': ingredient}},
                            'unlock': [{'item': ingredient}], 'result': {'item': item, 'count': 3},
                        })
                    else:
                        self.assertEqual(source['tags'], ['deprecated'])

    def test_plasmatic_bone_recipe_and_unlocks(self):
        data = RESOURCES / 'data' / NS
        item = f'{NS}:{PLASMATIC_BONE}'
        self.assertEqual(load(data / f'recipe/{PLASMATIC_BONE}.json'), {
            'type': 'minecraft:crafting_shaped', 'category': 'misc',
            'pattern': BONE_PATTERN, 'key': BONE_KEY, 'result': {'id': item, 'count': 1},
        })
        self.assertEqual(load(data / f'advancement/recipes/misc/{PLASMATIC_BONE}.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {
                'has_ingredient_1': {'trigger': 'minecraft:inventory_changed',
                                     'conditions': {'items': [{'items': BONE_KEY['A']}]}},
                'has_ingredient_2': {'trigger': 'minecraft:inventory_changed',
                                     'conditions': {'items': [{'items': BONE_KEY['B']}]}},
                'has_the_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipes': item}},
            },
            'requirements': [['has_ingredient_1', 'has_ingredient_2', 'has_the_recipe']],
            'rewards': {'recipes': [item]},
        })

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_plasmatic_bone_source_recipe(self):
        with ZipFile(ARCHIVE) as archive:
            path, = (path for path in archive.namelist()
                     if path.endswith(f'/recipes/vp/blocks/{PLASMATIC_BONE}.json'))
            source = json.loads(archive.read(path).decode('utf-8-sig'))['minecraft:recipe_shaped']
        item = f'{NS}:{PLASMATIC_BONE}'
        self.assertEqual(source, {
            'description': {'identifier': item}, 'tags': ['crafting_table'],
            'pattern': BONE_PATTERN, 'key': BONE_KEY,
            'unlock': [{'item': BONE_KEY['A']}, {'item': BONE_KEY['B']}],
            'result': {'item': item, 'count': 1},
        })

    def test_native_block_loot_and_tool_tags(self):
        data = RESOURCES / 'data'
        entries = {
            'pickaxe': ['mossy_rocks', 'rocks', 'plasmatic_bricks', 'mossy_rocks_slab', 'rocks_slab', 'rocks_stair',
                        'mossy_rocks_stair', 'rocks_wall', 'mossy_rocks_wall', 'plasmatic_bricks_slab',
                        'plasmatic_bricks_stair', 'plasmatic_bricks_wall'],
            'shovel': ['skull_block', 'profane_dirt', 'profane_dirt_bones', 'vampire_path', 'profane_grass',
                       'dead_dirt', 'dead_grass', 'plasmatic_grass', 'dead_dirt_bones'],
            'axe': [*LOG_NAMES, *WOOD_NAMES, *PLANK_NAMES, PLASMATIC_PLANK,
                    *SHAPE_NAMES, *PLASMATIC_SHAPES, *FENCE_NAMES, *PLASMATIC_FENCES, *PLASMATIC_NAMES, *BRANCH_NAMES,
                    'plasmatic_nucleus', 'aged_bookshelf', 'old_bookshelf'],
        }
        for tool, names in entries.items():
            self.assertEqual(load(data / f'minecraft/tags/block/mineable/{tool}.json'), {
                'replace': False, 'values': [f'{NS}:{name}' for name in names],
            })
        for name in BLOCK_RECIPES:
            with self.subTest(name=name):
                pool = {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{name}'}]}
                pool['condition'] = ({'type': 'minecraft:survives_explosion'} if name == 'skull_block' else {
                    'type': 'minecraft:match_tool', 'predicate': {'items': '#minecraft:pickaxes'},
                })
                self.assertEqual(load(data / NS / f'loot_table/blocks/{name}.json'), {
                    'type': 'minecraft:block', 'pools': [pool], 'random_sequence': f'{NS}:blocks/{name}',
                })

        stairs = {name for name in SHAPE_NAMES if name.endswith('_stair')}
        self_drops = LOG_NAMES.keys() | WOOD_NAMES.keys() | PLANK_NAMES.keys() | stairs | FENCE_NAMES.keys()
        plasmatic_self_drops = {name for name in (*PLASMATIC_NAMES, *PLASMATIC_PLANK_NAMES)
                                if not name.endswith('_slab')}
        for name in self_drops | plasmatic_self_drops | set(BRANCH_NAMES):
            with self.subTest(name=name):
                self.assertEqual(load(data / NS / f'loot_table/blocks/{name}.json'), {
                    'type': 'minecraft:block',
                    'pools': [{
                        'rolls': 1, 'conditions': [{'condition': 'minecraft:survives_explosion'}],
                        'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{name}'}],
                    }],
                    'random_sequence': f'{NS}:blocks/{name}',
                })

    def test_vampire_path_model_and_textures(self):
        assets = ROOT / 'src/gameplay/resources/assets' / NS
        model = f'{NS}:block/vampire_path'
        self.assertEqual(load(assets / 'blockstates/vampire_path.json'), {'variants': {'': {'model': model}}})
        self.assertEqual(load(assets / 'items/vampire_path.json'), {
            'model': {'type': 'minecraft:model', 'model': model},
        })
        self.assertEqual(load(assets / 'models/block/vampire_path.json'), {
            'parent': 'minecraft:block/template_cube_bottom_top_indented',
            'textures': {'top': f'{model}_top', 'side': f'{model}_side', 'bottom': f'{NS}:block/profane_dirt'},
        })
        for side, digest in {
            'top': 'bd27bce0df4d7f4d39b30c3d75737a6c3ad2bcb179a8326a1c595f2c396e1966',
            'side': 'b2bf044e72da4e1928044f3bca709ee3a24f5dd919a98ad0f08e26d861037849',
        }.items():
            self.assertEqual(hashlib.sha256((assets / f'textures/block/vampire_path_{side}.png').read_bytes()).hexdigest(),
                             digest)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_archive_reproduces_checked_in_outputs(self):
        def snapshot(root):
            return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}

        def generate(generator, report, output):
            result = subprocess.run([sys.executable, '-B', generator, ARCHIVE, output],
                                    capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, report, ''), generator.name)
            return snapshot(output)

        with tempfile.TemporaryDirectory() as scratch:
            scratch = Path(scratch)
            generators = ((GENERATOR, REPORT), (LOG_GENERATOR, LOG_REPORT))
            generated = {}
            for generator, report in generators:
                files = generate(generator, report, scratch / generator.stem)
                self.assertEqual(generated.keys() & files.keys(), set(), generator.name)
                generated.update(files)

            expected = {p.relative_to(RESOURCES) for kind in ('assets', 'data')
                        for p in (RESOURCES / kind).rglob('*') if p.is_file()}
            self.assertEqual(generated.keys(), expected)
            for path, payload in generated.items():
                self.assertEqual(payload, checked_in_bytes(RESOURCES / path), str(path))

            protected = snapshot(ROOT / 'src/gameplay/resources')
            self.assertEqual(generated.keys() & protected.keys(), set())
            pristine = generated | protected
            output = scratch / 'combined'
            for path, payload in pristine.items():
                dest = output / path
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(payload)

            for generator, report in generators:
                self.assertEqual(generate(generator, report, output), pristine, generator.name)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_rocks_unlock_can_be_a_non_ingredient_item(self):
        with tempfile.TemporaryDirectory() as scratch:
            alternate = Path(scratch) / 'alternate.mcaddon'
            output = Path(scratch) / 'resources'
            with ZipFile(ARCHIVE) as source, ZipFile(alternate, 'w') as target:
                rocks, = (path for path in source.namelist() if path.endswith('/recipes/vp/blocks/rocks.json'))
                for entry in source.infolist():
                    payload = source.read(entry)
                    if entry.filename == rocks:
                        recipe = json.loads(payload.decode('utf-8-sig'))
                        recipe['minecraft:recipe_shaped']['unlock'] = [{'item': 'minecraft:stone'}]
                        payload = json.dumps(recipe).encode('utf-8')
                    target.writestr(entry, payload)

            result = subprocess.run([sys.executable, '-B', GENERATOR, alternate, output], capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, REPORT, ''))
            recipe = Path(f'data/{NS}/recipe/rocks.json')
            self.assertEqual((output / recipe).read_bytes(), checked_in_bytes(RESOURCES / recipe))
            advancement = Path(f'data/{NS}/advancement/recipes/building_blocks/rocks.json')
            expected = load(RESOURCES / advancement)
            expected['criteria']['has_ingredient']['conditions']['items'] = [{'items': 'minecraft:stone'}]
            self.assertEqual(load(output / advancement), expected)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_plasmatic_bricks_skip_bedrock_nether_brick_block(self):
        with tempfile.TemporaryDirectory() as scratch:
            alternate = Path(scratch) / 'alternate.mcaddon'
            output = Path(scratch) / 'resources'
            with ZipFile(ARCHIVE) as source, ZipFile(alternate, 'w') as target:
                bricks, = (path for path in source.namelist()
                           if path.endswith('/recipes/vp/blocks/plasmatic_bricks.json'))
                for entry in source.infolist():
                    payload = source.read(entry)
                    if entry.filename == bricks:
                        recipe = json.loads(payload.decode('utf-8-sig'))
                        recipe['minecraft:recipe_shaped']['key']['X'] = {'item': 'minecraft:nether_brick'}
                        payload = json.dumps(recipe).encode('utf-8')
                    target.writestr(entry, payload)

            result = subprocess.run([sys.executable, '-B', GENERATOR, alternate, output], capture_output=True, text=True)
            expected_report = REPORT.replace(
                '5 recipes, 4 loot tables, 9 textures.\n',
                '4 recipes, 4 loot tables, 9 textures.\n'
                f'Skipped {NS}:plasmatic_bricks: needs minecraft:nether_brick\n',
            )
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, expected_report, ''))
            self.assertFalse((output / f'data/{NS}/recipe/plasmatic_bricks.json').exists())
            self.assertFalse((output / f'data/{NS}/advancement/recipes/building_blocks/plasmatic_bricks.json').exists())

    def test_generator_rejects_an_invalid_archive_without_outputs(self):
        with tempfile.TemporaryDirectory() as scratch:
            sources = Path(scratch)
            invalid = sources / 'invalid.mcaddon'
            invalid.write_bytes(b'not a ZIP')
            output = sources / 'resources'
            result = subprocess.run([sys.executable, GENERATOR, invalid, output], capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', 'Import failed: File is not a zip file\n'))
            self.assertEqual(list(sources.iterdir()), [invalid])


if __name__ == '__main__':
    unittest.main()
