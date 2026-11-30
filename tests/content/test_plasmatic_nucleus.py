import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
NS = 'bg_vampirebiome'
NAME = 'plasmatic_nucleus'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:block/{NAME}'
GAMEPLAY = ROOT / 'src/gameplay/resources'
MAIN = ROOT / 'src/main/resources'
LOCALES = {'en_US': 'Plasmatic Nucleus', 'es_ES': 'Núcleo plasmático', 'es_MX': 'Núcleo plasmático',
           'pt_BR': 'Núcleo Plasmático'}
TEXTURES = {
    NAME: '7d96ecc598574f6cfab43fb8ef3610b0dbe05f5d98364f6db5eb4863749e71d9',
    'plasmatic_log_top': '6a0270803b08caf5d51cf1a25dc14ffaedab568798ec9e72a41522c6293b5570',
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class PlasmaticNucleus(unittest.TestCase):
    def test_native_block_axes_and_item_model(self):
        assets = GAMEPLAY / f'assets/{NS}'
        self.assertEqual(read_json(assets / f'blockstates/{NAME}.json'), {'variants': {
            'axis=x': {'model': MODEL + '_horizontal', 'x': 90, 'y': 90},
            'axis=y': {'model': MODEL},
            'axis=z': {'model': MODEL + '_horizontal', 'x': 90},
        }})
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {'model': {'type': 'minecraft:model', 'model': MODEL}})
        for suffix in ('', '_horizontal'):
            with self.subTest(model=suffix):
                self.assertEqual(read_json(assets / f'models/block/{NAME}{suffix}.json'), {
                    'parent': 'minecraft:block/cube_column' + suffix,
                    'textures': {'end': f'{NS}:block/plasmatic_log_top', 'side': MODEL},
                })

    def test_exact_side_and_shared_end_texture_bytes(self):
        for root, name in ((GAMEPLAY, NAME), (MAIN, 'plasmatic_log_top')):
            with self.subTest(texture=name):
                png = root / f'assets/{NS}/textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), TEXTURES[name])

    def test_exact_names(self):
        for locale, name in LOCALES.items():
            with self.subTest(locale=locale):
                path = GAMEPLAY / f'assets/vampirebiomes_plasmatic_nucleus/lang/{locale.lower()}.json'
                self.assertEqual(read_json(path), {f'block.{NS}.{NAME}': name})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_archive_defines_exact_visuals_placement_fuel_recipe_and_unlock(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/')[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            block = json.loads(archive.read(f'{bp}/blocks/vb/plasmatic/nucleus.json'))['minecraft:block']
            self.assertEqual(block['description']['traits'], {
                'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']}})
            self.assertEqual({p['condition'].split("'")[-2]: p['components']['minecraft:transformation']['rotation']
                              for p in block['permutations']},
                             {'north': [90, 0, 0], 'south': [90, 0, 0], 'east': [0, 90, -90], 'west': [0, 90, -90]})
            faces = block['components']['minecraft:material_instances']
            self.assertEqual({face: value['texture'] for face, value in faces.items()},
                             {'*': ID, 'up': f'{NS}:plasmatic_log_top', 'down': f'{NS}:plasmatic_log_top'})
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            for name, digest in TEXTURES.items():
                sprite = atlas[f'{NS}:{name}']['textures']
                self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), digest)
            item = json.loads(archive.read(f'{bp}/items/bg/plasmatic/nucleus.json'))['minecraft:item']
            self.assertEqual(item['description']['identifier'], ID)
            self.assertEqual(item['components'], {'minecraft:max_stack_size': 64, 'minecraft:fuel': {'duration': 15},
                                                  'minecraft:block_placer': {'block': ID, 'replace_block_item': True}})
            recipe = json.loads(archive.read(f'{bp}/recipes/vp/blocks/plasma_nucleus.json'))['minecraft:recipe_furnace']
            self.assertEqual(recipe, {'description': {'identifier': ID}, 'tags': ['furnace'], 'unlock': [ID],
                                      'input': ID, 'output': {'item': f'{NS}:plasma_drop', 'count': 16}})
            prefix = f'tile.{ID}.name='
            for locale, label in LOCALES.items():
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])


if __name__ == '__main__':
    unittest.main()
