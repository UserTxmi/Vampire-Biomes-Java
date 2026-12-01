import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
LANG = 'assets/vampirebiomes_bookshelf/lang'
SHARED_SPRITE = ROOT / 'src/main/resources' / ASSETS / 'textures/block/dead_planks.png'
LABELS = {
    'en_US': ('Aged Bookshelf', 'Old Bookshelf'),
    'es_ES': ('Estantería envejecida', 'estantería vieja'),
    'es_MX': ('Estantería envejecida', 'estantería vieja'),
    'pt_BR': ('Estante Envelhecida', 'Estante Antiga'),
}
NAMES = ('aged_bookshelf', 'old_bookshelf')


def read_json(path):
    return json.loads(path.read_bytes())


class BookshelfVisuals(unittest.TestCase):
    def test_native_blockstate_cube_and_inventory_models(self):
        for name in NAMES:
            with self.subTest(name=name):
                model = f'{NS}:block/{name}'
                self.assertEqual(read_json(RESOURCES / ASSETS / f'blockstates/{name}.json'), {
                    'variants': {'': {'model': model}},
                })
                self.assertEqual(read_json(RESOURCES / ASSETS / f'models/block/{name}.json'), {
                    'parent': 'minecraft:block/cube_bottom_top',
                    'textures': {'top': f'{NS}:block/dead_planks', 'bottom': f'{NS}:block/dead_planks', 'side': model},
                })
                self.assertEqual(read_json(RESOURCES / ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': model},
                })
        self.assertFalse((RESOURCES / ASSETS / 'textures/block/dead_planks.png').exists())

    def test_exact_native_names(self):
        for locale, labels in LABELS.items():
            with self.subTest(locale=locale):
                path = f'lang/{locale.lower()}.json'
                expected = {f'block.{NS}.{name}': label for name, label in zip(NAMES, labels)}
                self.assertEqual(read_json(RESOURCES / LANG / f'{locale.lower()}.json'), expected)
                for key, label in expected.items():
                    matches = [data[key] for root in (RESOURCES, ROOT / 'src/main/resources', ROOT / 'src/world/resources')
                               for lang in (root / 'assets').glob(f'*/{path}') if key in (data := read_json(lang))]
                    self.assertEqual(matches, [label])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_all_six_faces_and_names_match_archive(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))

            def source_json(path):
                return json.loads(archive.read(path).decode('utf-8-sig'))

            blocks = source_json(f'{rp}/blocks.json')
            atlas = source_json(f'{rp}/textures/terrain_texture.json')['texture_data']
            flipbooks = source_json(f'{rp}/textures/flipbook_textures.json')
            for name in NAMES:
                block_id = f'{NS}:{name}'
                block = source_json(f'{bp}/blocks/vb/{name}.json')['minecraft:block']
                item = source_json(f'{bp}/items/bg/dead/{name}.json')['minecraft:item']
                self.assertEqual(block['description']['identifier'], block_id)
                self.assertFalse(block['description'].get('states') or block['description'].get('traits')
                                 or block.get('permutations'))
                self.assertFalse({'minecraft:geometry', 'minecraft:material_instances'} & block['components'].keys())
                self.assertEqual(item['description']['identifier'], block_id)
                self.assertEqual(item['components']['minecraft:block_placer'], {'block': block_id, 'replace_block_item': True})
                self.assertNotIn('minecraft:icon', item['components'])
                model = read_json(RESOURCES / ASSETS / f'models/block/{name}.json')
                for face in ('up', 'down', 'north', 'east', 'south', 'west'):
                    with self.subTest(name=name, face=face):
                        source_face, model_slot = {'up': ('up', 'top'), 'down': ('down', 'bottom')}.get(face, ('side', 'side'))
                        atlas_key = blocks[block_id]['textures'][source_face]
                        sprite = atlas[atlas_key]['textures']
                        self.assertFalse(any(e.get('atlas_tile') == atlas_key or e.get('flipbook_texture') == sprite
                                             for e in flipbooks))
                        texture_name = model['textures'][model_slot].removeprefix(f'{NS}:block/')
                        png = (SHARED_SPRITE if texture_name == 'dead_planks' else
                               RESOURCES / ASSETS / f'textures/block/{texture_name}.png')
                        self.assertEqual(png.read_bytes(), archive.read(f'{rp}/{sprite}.png'))
                        self.assertFalse(png.with_suffix('.png.mcmeta').exists())
                for locale in LABELS:
                    with self.subTest(name=name, locale=locale):
                        native = read_json(RESOURCES / LANG / f'{locale.lower()}.json')[f'block.{NS}.{name}']
                        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                        for prefix in (f'tile.{block_id}.name=', f'item.{block_id}='):
                            self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [native])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_cli_twice_matches_only_repository_bookshelf_assets(self):
        paths = {f'{ASSETS}/{folder}/{name}.{ext}' for name in NAMES for folder, ext in (
            ('blockstates', 'json'), ('models/block', 'json'), ('items', 'json'), ('textures/block', 'png'),
        )} | {f'{LANG}/{locale.lower()}.json' for locale in LABELS}
        command = [sys.executable, '-B', str(ROOT / 'tools/content/generate_bookshelf_visuals.py'), str(ARCHIVE)]
        shared_before = (SHARED_SPRITE.read_bytes(), SHARED_SPRITE.stat().st_mtime_ns)
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp)
            for _ in range(2):
                result = subprocess.run([*command, str(output)], capture_output=True, text=True)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Imported 12 visual and language resources for bookshelves.\n', ''))
                self.assertEqual({p.relative_to(output).as_posix(): p.read_bytes()
                                  for p in output.rglob('*') if p.is_file()},
                                 {p: (RESOURCES / p).read_bytes() for p in paths})
                self.assertEqual((SHARED_SPRITE.read_bytes(), SHARED_SPRITE.stat().st_mtime_ns), shared_before)
