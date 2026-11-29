import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/gameplay/resources/assets'
BLOCK_ASSETS = ASSETS / 'bg_vampirebiome'
MODEL = 'bg_vampirebiome:block/dead_grass'
FACES = {'up': 'dead_grass_top', 'side': 'dead_grass_side', 'down': 'dead_dirt'}
DIGESTS = {
    'dead_grass_top': 'a9242e4aeaf689085747a2931209c32b1410d2f2d13a56e2cb3fa0cb25e92ac4',
    'dead_grass_side': '2fb843c2a40adbbc93376084c4f86d706d83630825d450d69a084358b24df908',
    'dead_dirt': '88fb6194dc1a515d5992b4159058781fb5899a5a452c3f3c6584b4b4d09c673e',
}
LABELS = {'en_US': 'Dead Grass', 'es_ES': 'Hierba muerta', 'es_MX': 'Hierba muerta',
          'pt_BR': 'Bloco de Grama Morta'}
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class DeadGrass(unittest.TestCase):
    def test_native_block_and_item_models(self):
        self.assertEqual(read_json(BLOCK_ASSETS / 'blockstates/dead_grass.json'),
                         {'variants': {'': {'model': MODEL}}})
        self.assertEqual(read_json(BLOCK_ASSETS / 'items/dead_grass.json'),
                         {'model': {'type': 'minecraft:model', 'model': MODEL}})
        self.assertEqual(read_json(BLOCK_ASSETS / 'models/block/dead_grass.json'), {
            'parent': 'minecraft:block/cube_bottom_top',
            'textures': {'top': MODEL + '_top', 'side': MODEL + '_side',
                         'bottom': 'bg_vampirebiome:block/dead_dirt'},
        })

    def test_exact_face_textures(self):
        for name, digest in DIGESTS.items():
            with self.subTest(texture=name):
                png = BLOCK_ASSETS / f'textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)

    def test_exact_localized_names(self):
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                path = ASSETS / f'vampirebiomes_dead_grass/lang/{locale.lower()}.json'
                self.assertEqual(read_json(path), {'block.vampirebiomes_ground.dead_grass': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_faces_atlas_and_locales_match_pinned_values(self):
        with ZipFile(ARCHIVE) as archive:
            rp, = {member.split('/')[0] for member in archive.namelist() if member.split('/')[0].endswith(' RP')}
            block = json.loads(archive.read(f'{rp}/blocks.json'))['bg_vampirebiome:dead_grass']
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            self.assertEqual(block['textures'], {face: f'bg_vampirebiome:{name}' for face, name in FACES.items()})
            for face, name in FACES.items():
                with self.subTest(face=face):
                    sprite = atlas[block['textures'][face]]['textures']
                    self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), DIGESTS[name])
            prefix = 'tile.bg_vampirebiome:dead_grass.name='
            for locale, label in LABELS.items():
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])


if __name__ == '__main__':
    unittest.main()
