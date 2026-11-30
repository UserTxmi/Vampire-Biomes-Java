import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
ASSETS = ROOT / 'src/gameplay/resources/assets'
NS = 'bg_vampirebiome'
NAME = 'cursed_bricks'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:block/{NAME}'
NAME_KEY = f'block.{NS}.{NAME}'
SPRITE = 'textures/wypnt/vb/blocks/cursed_bricks'
DIGEST = '324c829f5db1be4ab6fe3881a970ca66ebfa81a89e820a0bf5ce2ce10ab03eb9'
LABELS = {
    'en_US': 'Cursed Bricks',
    'es_ES': 'Ladrillos Malditos',
    'es_MX': 'Ladrillos Malditos',
    'pt_BR': 'Tijolos Amaldiçoados',
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class CursedBricksVisuals(unittest.TestCase):
    def test_native_blockstate_and_models(self):
        assets = ASSETS / NS
        self.assertEqual(read_json(assets / f'blockstates/{NAME}.json'), {'variants': {'': {'model': MODEL}}})
        self.assertEqual(read_json(assets / f'models/block/{NAME}.json'), {
            'parent': 'minecraft:block/cube_all', 'textures': {'all': MODEL},
        })
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })

    def test_exact_native_sprite(self):
        png = ASSETS / NS / f'textures/block/{NAME}.png'
        self.assertTrue(png.is_file(), 'missing Cursed Bricks sprite')
        self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), DIGEST)
        self.assertFalse(png.with_suffix('.png.mcmeta').exists())

    def test_exact_native_block_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                matches = [data[NAME_KEY] for path in ASSETS.glob(f'*/lang/{locale.lower()}.json')
                           if NAME_KEY in (data := read_json(path))]
                self.assertEqual(matches, [label])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_archived_block_texture_chain_and_names(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            block = json.loads(archive.read(f'{bp}/blocks/vb/cursed_bricks.json'))['minecraft:block']
            block_id = block['description']['identifier']
            self.assertEqual(block_id, ID)
            self.assertFalse(block['description'].get('states'))
            self.assertFalse(block['description'].get('traits'))
            self.assertFalse(block.get('permutations'))
            for key in ('minecraft:geometry', 'minecraft:material_instances'):
                self.assertNotIn(key, block['components'], 'texture comes from the RP block table')
            metadata = json.loads(archive.read(f'{rp}/blocks.json'))[block_id]
            terrain_key = metadata['textures']
            self.assertEqual(terrain_key, ID)
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            sprite = atlas[terrain_key]['textures']
            self.assertEqual(sprite, SPRITE)
            self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), DIGEST)
            flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
            self.assertFalse(any(entry.get('atlas_tile') == terrain_key or entry.get('flipbook_texture') == sprite
                                 for entry in flipbooks))
            prefix = f'tile.{block_id}.name='
            for locale, label in LABELS.items():
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])
