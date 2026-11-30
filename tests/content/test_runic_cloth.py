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
NAME = 'runic_block_cloth'
ID = f'{NS}:{NAME}'
MODEL = f'{NS}:block/{NAME}'
DIRECTIONS = ('down', 'up', 'north', 'south', 'west', 'east')
SPRITES = {
    'top': (NAME + '_top', 'runic_cloth_top', 'c8fce22c512b4d8f8d26531dd4e8d39358ee5fa0581487b497970e0f8f653ff4'),
    'side': (NAME + '_side', 'runic_cloth_side', 'cbbf64ad7e440666ad59893652f2ac329c5fba3a9cd18357bd0efdf5f84f8567'),
    'bottom': ('runic_block', 'runic', 'b08e40efc921059b2da99e12c7a83d386c5dcecc1a7b2939cecf38e2c1f27636'),
}
LABELS = {
    'en_US': 'Decorated Runic Block',
    'es_ES': 'Bloque Rúnico Decorado',
    'es_MX': 'Bloque Rúnico Decorado',
    'pt_BR': 'Bloco Rúnico Decorado',
}
SOURCE_ROTATIONS = {
    'north': [90, 0, 0], 'south': [90, 0, 0], 'east': [0, 90, -90], 'west': [0, 90, -90],
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


class RunicClothVisuals(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_archived_source_materials_transformations_and_labels(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            raw = archive.read(f'{bp}/blocks/vb/construction/runic_cloth.json').decode('utf-8-sig')
            # This member only uses whole-line // comments. Leave inline tokens and other members alone.
            block = json.loads('\n'.join(line for line in raw.splitlines()
                                         if not line.lstrip().startswith('//')))['minecraft:block']
            self.assertEqual(block['description']['identifier'], ID)
            self.assertEqual(block['description']['traits'], {
                'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']},
            })
            self.assertEqual(block['description']['states'], {
                f'{NS}:accepts_offers': [False, True], f'{NS}:item_index': [0, 1, 2, 3],
                f'{NS}:undestroyable': [False, True],
            })
            self.assertEqual(block['components']['minecraft:geometry'], 'minecraft:geometry.full_block')
            self.assertEqual(block['components']['minecraft:material_instances'], {
                face: {'texture': f'{NS}:{SPRITES[role][0]}', 'render_method': 'opaque'}
                for face, role in (('*', 'side'), ('up', 'top'), ('down', 'bottom'))
            })
            expected = {
                f"query.block_state('minecraft:block_face') == '{face}'": {
                    'minecraft:transformation': {'rotation': angles},
                } for face, angles in SOURCE_ROTATIONS.items()
            }
            expected.update({
                f"query.block_state('{NS}:accepts_offers')": {
                    'minecraft:tick': {'interval_range': [0, 0], 'looping': True},
                },
                f"q.block_state('{NS}:undestroyable')": {
                    'minecraft:destructible_by_explosion': False,
                    'minecraft:movable': {'movement_type': 'immovable'},
                    'minecraft:destructible_by_mining': False,
                },
            })
            self.assertEqual(len(block['permutations']), len(expected))
            self.assertEqual({p['condition']: p['components'] for p in block['permutations']}, expected)

            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
            for name, stem, digest in SPRITES.values():
                with self.subTest(sprite=name):
                    key = f'{NS}:{name}'
                    texture = f'textures/wypnt/vb/blocks/{stem}'
                    self.assertEqual(atlas[key]['textures'], texture)
                    self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{texture}.png')).hexdigest(), digest)
                    self.assertFalse(any(entry.get('atlas_tile') == key or entry.get('flipbook_texture') == texture
                                         for entry in flipbooks))
            for locale, label in LABELS.items():
                with self.subTest(locale=locale):
                    prefix = f'tile.{ID}.name='
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])

    def test_native_facing_variants(self):
        states = read_json(ASSETS / NS / f'blockstates/{NAME}.json')
        # Opposite source facings share the same transform, not a pair of inverse transforms.
        # Use facing-only selectors so the other sixteen state combinations have no model changes.
        self.assertEqual(states, {'variants': {
            'facing=up': {'model': MODEL}, 'facing=down': {'model': MODEL},
            'facing=north': {'model': MODEL + '_horizontal', 'x': 90},
            'facing=south': {'model': MODEL + '_horizontal', 'x': 90},
            'facing=east': {'model': MODEL + '_horizontal', 'x': 90, 'y': 90},
            'facing=west': {'model': MODEL + '_horizontal', 'x': 90, 'y': 90},
        }})

    def test_native_cube_materials_and_uvs(self):
        models = ASSETS / NS / 'models/block'
        textures = {role: f'{NS}:block/{name}' for role, (name, _, _) in SPRITES.items()}
        # Vanilla cube_bottom_top maps different top and bottom sprites to full-face UVs.
        self.assertEqual(read_json(models / f'{NAME}.json'), {
            'parent': 'minecraft:block/cube_bottom_top', 'textures': textures,
        })
        horizontal = read_json(models / f'{NAME}_horizontal.json')
        self.assertEqual(horizontal['parent'], 'minecraft:block/block')
        for role, texture in textures.items():
            self.assertEqual(horizontal['textures'][role], texture)
        self.assertEqual(horizontal['textures']['particle'], '#side')
        element, = horizontal['elements']
        self.assertEqual(element['from'], [0, 0, 0])
        self.assertEqual(element['to'], [16, 16, 16])
        self.assertNotIn('rotation', element)
        faces = element['faces']
        self.assertEqual(set(faces), set(DIRECTIONS))
        # Same Java horizontal UV convention as the base Rune: only the local top gets a
        # half-turn before the variant rotation. Do not use cube_column_horizontal's shared end.
        for face, data in faces.items():
            with self.subTest(face=face):
                role = {'up': 'top', 'down': 'bottom'}.get(face, 'side')
                self.assertEqual(data['texture'], '#' + role)
                self.assertEqual(data['cullface'], face)
                self.assertEqual(data.get('rotation', 0), 180 if face == 'up' else 0)
                self.assertEqual(data.get('uv', [0, 0, 16, 16]), [0, 0, 16, 16])

    def test_exact_native_pngs(self):
        for name, _, digest in SPRITES.values():
            with self.subTest(sprite=name):
                png = ASSETS / NS / f'textures/block/{name}.png'
                self.assertTrue(png.is_file(), f'missing native sprite {name}')
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)
                self.assertFalse(png.with_suffix('.png.mcmeta').exists())

    def test_native_block_item_uses_upright_model(self):
        self.assertEqual(read_json(ASSETS / NS / f'items/{NAME}.json'), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })

    def test_exact_native_localized_names(self):
        key = f'block.{NS}.{NAME}'
        for locale, expected in LABELS.items():
            with self.subTest(locale=locale):
                labels = [data[key] for path in ASSETS.glob(f'*/lang/{locale.lower()}.json')
                          if key in (data := read_json(path))]
                self.assertEqual(labels, [expected])
