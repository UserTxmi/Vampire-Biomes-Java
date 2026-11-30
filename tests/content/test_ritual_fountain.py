"""Static fountain model parity, not a client render, collision, or particle-behavior test.

Java models retain the zero-thickness planes and signed UV endpoints, omitting only
faces with zero UV area. Level 1 has two coincident west-wall planes in the source;
this oracle preserves both but does not establish their rendered ordering. Bedrock
alpha-test is checked at the source and the PNG is copied unchanged; Java atlas
transparency, lighting, and actual destruction particles are not exercised here.
"""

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
NAME = 'ritual_fountain'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:block/{NAME}'
GEOMETRY = 'models/blocks/bg/ritual_fountain.json'
GEOMETRY_HASH = '028ad513751efbcca195ffa44245365385bddc029f6d6785b5d341d915df6d63'
TEXTURES = {
    NAME: ('textures/wypnt/vb/blocks/decoration/ritual_fountain',
           '9167551ab79909bc9343bce42425e12983242af940a7e376405587c91e3cff2e'),
    'runic_block': ('textures/wypnt/vb/blocks/runic',
                    'b08e40efc921059b2da99e12c7a83d386c5dcecc1a7b2939cecf38e2c1f27636'),
}
LABELS = {'en_US': 'Ritual Fountain', 'es_ES': 'Fuente ritual', 'es_MX': 'Fuente ritual',
          'pt_BR': 'Fonte de Ritual'}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def level_model(level):
    return f'{MODEL}_{level}'


def expected_element(cube):
    # The existing native Pot conversion translates centered X/Z by +8. This source
    # has no bone/cube rotation or scaling; each atlas unit is 1/4 Java UV unit.
    origin = [coordinate + offset for coordinate, offset in zip(cube['origin'], (8, 0, 8), strict=True)]
    end = [start + size for start, size in zip(origin, cube['size'], strict=True)]
    faces = {}
    for direction, face in cube['uv'].items():
        u, v = face['uv']
        du, dv = face['uv_size']
        if du and dv:
            faces[direction] = {'texture': '#fountain', 'uv': [u / 4, v / 4, (u + du) / 4, (v + dv) / 4]}
    return {'from': origin, 'to': end, 'faces': faces}


class RitualFountain(unittest.TestCase):
    def test_level_selection_and_empty_block_item(self):
        assets = ASSETS / NS
        self.assertEqual(read_json(assets / f'blockstates/{NAME}.json'), {'variants': {
            f'liquid_level={level}': {'model': level_model(level)} for level in range(5)
        }})
        self.assertEqual(read_json(assets / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': level_model(0)},
        })

    def test_exact_native_textures_and_names(self):
        for name, (_, digest) in TEXTURES.items():
            with self.subTest(texture=name):
                png = ASSETS / NS / f'textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                path = ASSETS / f'vampirebiomes_ritual_fountain/lang/{locale.lower()}.json'
                self.assertEqual(read_json(path), {f'block.{NS}.{NAME}': label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_geometry_selection_atlas_and_names(self):
        with ZipFile(ARCHIVE) as archive:
            bp, = {n.split('/')[0] for n in archive.namelist() if n.split('/')[0].endswith(' BP')}
            rp, = {n.split('/')[0] for n in archive.namelist() if n.split('/')[0].endswith(' RP')}
            block = json.loads(archive.read(f'{bp}/blocks/vb/construction/{NAME}.json'))['minecraft:block']
            self.assertEqual(block['description']['identifier'], ID)
            states = block['description']['states']
            self.assertEqual(states[f'{NS}:liquid_level'], list(range(5)))
            self.assertEqual(states[f'{NS}:half_level'], [False, True])
            components = block['components']
            self.assertEqual(components['minecraft:material_instances'], {
                '*': {'texture': ID, 'render_method': 'alpha_test'},
            })
            self.assertEqual(components['minecraft:destruction_particles'], {'texture': f'{NS}:runic_block'})
            self.assertEqual(components['minecraft:geometry'], {
                'identifier': 'geometry.bg_vampirebiome_ritual_fountain',
                'bone_visibility': {f'liquid_{level}': f"query.block_state('{NS}:liquid_level') == {level}"
                                    for level in range(5)},
            })
            for permutation in block['permutations']:
                self.assertNotIn('minecraft:geometry', permutation['components'])
                self.assertNotIn('minecraft:transformation', permutation['components'])
            self.assertFalse(any(n.startswith(f'{bp}/items/') and n.endswith(f'/{NAME}.json')
                                 for n in archive.namelist()), 'fountain uses the implicit block item')
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            for name, (sprite, digest) in TEXTURES.items():
                self.assertEqual(atlas[f'{NS}:{name}']['textures'], sprite)
                self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), digest)
            prefix = f'tile.{ID}.name='
            for locale, label in LABELS.items():
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])
            payload = archive.read(f'{rp}/{GEOMETRY}')
            self.assertEqual(hashlib.sha256(payload).hexdigest(), GEOMETRY_HASH)
            geometry, = json.loads(payload)['minecraft:geometry']
            self.assertEqual(geometry['description']['identifier'], components['minecraft:geometry']['identifier'])
            self.assertEqual((geometry['description']['texture_width'], geometry['description']['texture_height']), (64, 64))
            self.assertEqual([bone['name'] for bone in geometry['bones']], [NAME, *(f'liquid_{i}' for i in range(5))])
            for bone in geometry['bones']:
                self.assertEqual(set(bone), {'name', 'pivot', 'cubes'})
                self.assertEqual(bone['pivot'], [0, 0, 0])
                for cube in bone['cubes']:
                    self.assertEqual(set(cube), {'origin', 'size', 'uv'})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_each_java_model_preserves_coordinates_and_signed_face_uvs(self):
        with ZipFile(ARCHIVE) as archive:
            path, = (p for p in archive.namelist() if p.endswith('/' + GEOMETRY))
            geometry, = json.loads(archive.read(path))['minecraft:geometry']
            shell, *liquids = geometry['bones']
            for level, liquid in enumerate(liquids):
                with self.subTest(level=level):
                    model = read_json(ASSETS / NS / f'models/block/{NAME}_{level}.json')
                    self.assertEqual(model['textures'], {
                        'fountain': MODEL, 'particle': f'{NS}:block/runic_block',
                    })
                    self.assertEqual(model['elements'], [expected_element(cube)
                                                        for cube in shell['cubes'] + liquid['cubes']])


if __name__ == '__main__':
    unittest.main()
