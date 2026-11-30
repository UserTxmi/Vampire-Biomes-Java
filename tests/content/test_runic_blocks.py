import hashlib
import json
from pathlib import Path
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
NS = 'bg_vampirebiome'
ASSETS = ROOT / 'src/gameplay/resources/assets'
SPRITES = {
    'runic_block': ('runic', 'b08e40efc921059b2da99e12c7a83d386c5dcecc1a7b2939cecf38e2c1f27636'),
    'runic_block_activated': ('runic_activated', '1c2e484052cc499e66694117a1175bff5af7c968efef9ae49772e4f812675e9c'),
}
LABELS = {
    'en_US': ('Runic Block', 'Runic Block Activated'),
    'es_ES': ('Bloque Rúnico', 'Bloque Rúnico Activado'),
    'es_MX': ('Bloque Rúnico', 'Bloque Rúnico Activado'),
    'pt_BR': ('Bloco Rúnico', 'Bloco Rúnico Ativado'),
}
SOURCE_ROTATIONS = {
    'north': [90, 0, 0], 'south': [90, 0, 0], 'east': [0, 90, -90], 'west': [0, 90, -90],
}


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def source_blocks(archive, root):
    ids = {f'{NS}:{name}' for name in SPRITES}
    blocks = {}
    for member in archive.namelist():
        if not member.startswith(f'{root}/blocks/') or not member.endswith('.json'):
            continue
        try:
            block = json.loads(archive.read(member)).get('minecraft:block', {})
        except json.JSONDecodeError:
            # Unrelated definitions contain JSONC or trailing commas. Required IDs are checked below.
            continue
        identifier = block.get('description', {}).get('identifier')
        if identifier in ids:
            if identifier in blocks:
                raise ValueError(f'Duplicate block definition for {identifier}')
            blocks[identifier] = block
    return blocks


class RunicBlocks(unittest.TestCase):
    def test_native_face_variants_and_full_face_uvs(self):
        assets = ASSETS / NS
        for name in SPRITES:
            with self.subTest(block=name):
                model = f'{NS}:block/{name}'
                states = read_json(assets / f'blockstates/{name}.json')['variants']
                # Match the source's three visual orientations, not six unique rotations.
                # As with the Nucleus, cube_column_horizontal supplies the turned end-face UV;
                # the vanilla parents cover the full 0..16 face and rotate with the block (no uvlock).
                expected = {
                    'up': {'model': model}, 'down': {'model': model},
                    'north': {'model': model + '_horizontal', 'x': 90},
                    'south': {'model': model + '_horizontal', 'x': 90},
                    'east': {'model': model + '_horizontal', 'x': 90, 'y': 90},
                    'west': {'model': model + '_horizontal', 'x': 90, 'y': 90},
                }
                # A facing-only selector covers both activated is_breakable states; explicit
                # selectors are also valid if both breakability values use the same appearance.
                facing_only = {f'facing={face}': value for face, value in expected.items()}
                if name == 'runic_block_activated' and states != facing_only:
                    self.assertEqual(states, {f'facing={face},is_breakable={flag}': value
                                              for face, value in expected.items() for flag in ('false', 'true')})
                else:
                    self.assertEqual(states, facing_only)
                for suffix in ('', '_horizontal'):
                    self.assertEqual(read_json(assets / f'models/block/{name}{suffix}.json'), {
                        'parent': f'minecraft:block/cube_column{suffix}',
                        'textures': {'end': model, 'side': model},
                    })

    def test_exact_static_native_textures(self):
        for name, (_, digest) in SPRITES.items():
            with self.subTest(block=name):
                png = ASSETS / NS / f'textures/block/{name}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)
                self.assertFalse(png.with_suffix('.png.mcmeta').exists(), 'source has no flipbook for this texture')

    def test_exact_native_block_names(self):
        for locale, labels in LABELS.items():
            with self.subTest(locale=locale):
                lang = ASSETS / f'vampirebiomes_runic_blocks/lang/{locale.lower()}.json'
                self.assertEqual(read_json(lang), {f'block.{NS}.{name}': label
                                                  for name, label in zip(SPRITES, labels, strict=True)})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_source_definitions_atlas_and_names(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            blocks = source_blocks(archive, bp)
            self.assertEqual(set(blocks), {f'{NS}:{name}' for name in SPRITES})
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            flipbook = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
            for name, (stem, digest) in SPRITES.items():
                with self.subTest(block=name):
                    identifier = f'{NS}:{name}'
                    block = blocks[identifier]
                    self.assertEqual(block['description']['traits'], {
                        'minecraft:placement_position': {'enabled_states': ['minecraft:block_face']},
                    })
                    self.assertEqual(block['description'].get('states', {}),
                                     {f'{NS}:is_breakable': [False, True]} if name.endswith('_activated') else {})
                    self.assertEqual(block['components']['minecraft:geometry'], 'minecraft:geometry.full_block')
                    self.assertEqual(block['components']['minecraft:material_instances'], {
                        face: {'texture': identifier, 'render_method': 'opaque'} for face in ('*', 'up', 'down')
                    })
                    self.assertEqual({p['condition']: p['components'] for p in block['permutations']}, {
                        f"query.block_state('minecraft:block_face') == '{face}'": {
                            'minecraft:transformation': {'rotation': rotation},
                        } for face, rotation in SOURCE_ROTATIONS.items()
                    })
                    sprite = atlas[identifier]['textures']
                    self.assertEqual(sprite, f'textures/wypnt/vb/blocks/{stem}')
                    self.assertEqual(hashlib.sha256(archive.read(f'{rp}/{sprite}.png')).hexdigest(), digest)
                    self.assertFalse(any(entry.get('atlas_tile') == identifier or entry.get('flipbook_texture') == sprite
                                         for entry in flipbook))
                    prefix = f'tile.{identifier}.name='
                    for locale, labels in LABELS.items():
                        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                        label = dict(zip(SPRITES, labels, strict=True))[name]
                        self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [label])
