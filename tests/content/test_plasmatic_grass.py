import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/gameplay/resources/assets'
BLOCK_ASSETS = ASSETS / 'bg_vampirebiome'
MODEL = 'bg_vampirebiome:block/plasmatic_grass'
FACES = {'up': 'plasmatic_grass_top', 'side': 'plasmatic_grass_side', 'down': 'profane_dirt_bones'}
DIGESTS = {
    'plasmatic_grass_top': '68c72c9a806ac90a82c2c61f1d97e181f19a38f9e4e1b975ba3b6f91a2cc5c81',
    'plasmatic_grass_side': '608b1185234b7032af95a358e909be02f6f9da8c8f81fe908ea734db56035d6b',
    'profane_dirt_bones': 'cce33e153cd62c753e88d968fc84b9182aefee3aa994a0a4454983843aa31971',
}
LABELS = {'en_US': 'Plasmatic Grass', 'es_ES': 'Hierba plasmática', 'es_MX': 'Hierba plasmática',
          'pt_BR': 'Bloco de Grama Plasmática'}
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlasmaticGrass(unittest.TestCase):
    def test_native_block_and_item_models(self):
        self.assertEqual(read_json(BLOCK_ASSETS / 'blockstates/plasmatic_grass.json'),
                         {'variants': {'': {'model': MODEL}}})
        self.assertEqual(read_json(BLOCK_ASSETS / 'items/plasmatic_grass.json'),
                         {'model': {'type': 'minecraft:model', 'model': MODEL}})
        self.assertEqual(read_json(BLOCK_ASSETS / 'models/block/plasmatic_grass.json'), {
            'parent': 'minecraft:block/cube_bottom_top',
            'textures': {'top': MODEL + '_top', 'side': MODEL + '_side',
                         'bottom': 'bg_vampirebiome:block/profane_dirt_bones'},
        })

    def test_exact_face_textures(self):
        for name, digest in DIGESTS.items():
            with self.subTest(texture=name):
                png = BLOCK_ASSETS / f'textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)

    def test_exact_localized_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                path = ASSETS / f'vampirebiomes_plasmatic_grass/lang/{locale.lower()}.json'
                self.assertEqual(read_json(path), {'block.vampirebiomes_ground.plasmatic_grass': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_faces_atlas_and_locales_match_pinned_values(self):
        with ZipFile(ARCHIVE) as archive:
            rp, = {member.split('/')[0] for member in archive.namelist() if member.split('/')[0].endswith(' RP')}
            block = json.loads(archive.read(f'{rp}/blocks.json'))['bg_vampirebiome:plasmatic_grass']
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            self.assertEqual(block['textures'], {face: f'bg_vampirebiome:{name}' for face, name in FACES.items()})
            for face, name in FACES.items():
                with self.subTest(face=face):
                    sprite = atlas[block['textures'][face]]['textures']
                    self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), DIGESTS[name])
            prefix = 'tile.bg_vampirebiome:plasmatic_grass.name='
            for locale, label in LABELS.items():
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])


if __name__ == '__main__':
    unittest.main()
