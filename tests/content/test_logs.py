import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from test_branches import BRANCH_NAMES
from test_plank_fences import FENCE_NAMES
from test_plank_shapes import SHAPE_NAMES
from test_planks import NAMES as PLANK_NAMES
from test_plasmatic_logs import PLASMATIC_NAMES, PLASMATIC_PLANK_NAMES
from test_profane_sapling import SAPLING
from test_profane_vine import VINE_NAMES


ROOT = Path(__file__).resolve().parents[2]
LOG_GENERATOR = ROOT / 'tools/content/generate_logs.py'
LOG_REPORT = ('Imported 272 resources for 4 logs, 4 wood blocks, 4 plank blocks, 6 plank shapes, '
              '6 plank fences and gates, 4 Plasmatic logs and wood blocks, 3 branches, 1 vine, and 1 sapling.\n')
ASSETS = ROOT / 'src/main/resources/assets'
NS = 'bg_vampirebiome'
LOG_NAMES = {
    'dead_log': ('Dead Log', 'Registro muerto', 'Tronco Morto'),
    'stripped_dead_log': ('Stripped Dead Log', 'Tronco muerto despojado', 'Tronco Morto Descascado'),
    'profane_log': ('Profane Log', 'Registro profano', 'Tronco Profano'),
    'stripped_profane_log': ('Stripped Profane Log', 'Registro profano despojado', 'Tronco Profano Descascado'),
}
WOOD_NAMES = {
    'dead_wood': ('Dead Wood', 'madera muerta', 'Madeira Morta'),
    'stripped_dead_wood': ('Stripped Dead Wood', 'Madera Muerta Despojada', 'Madeira Morta Descascada'),
    'profane_wood': ('Profane Wood', 'Madera Profana', 'Madeira Profana'),
    'stripped_profane_wood': ('Stripped Profane Wood', 'Madera Profana Despojada', 'Madeira Profana Descascada'),
}
WOOD_TEXTURES = {
    'dead_wood': 'dead_log_side',
    'stripped_dead_wood': 'stripped_dead_log_side',
    'profane_wood': 'profane_log_side',
    'stripped_profane_wood': 'stripped_profane_log_side',
    'plasmatic_wood': 'plasmatic_log_side',
    'stripped_plasmatic_wood': 'stripped_plasmatic_log_side',
}
TEXTURES = {
    'dead_log': (
        'd33bee14292ec826bc41fd2743b19d339e114450e8770a129146ddd9d96e0395',
        'babe03a11040adda11b187f6bef046a5e488b7700cc98d34ef9dd4a41fab6871',
    ),
    'stripped_dead_log': (
        'c55f7dd0dd92ffafa0b0b361dc20cc9ff7c316295760864ead01a4c0f895bd38',
        '1f7ff555057517a53eafa07366e1374c752f46d8f8571f6994d3469080f9db3e',
    ),
    'profane_log': (
        'c31258d5349fa9b216434a76d76cbda8633c4df7f1a94f638709751fd175f604',
        'e4ba5f35bbf75aa9b38f47cc8539225ab131f897986e97ce81ec8c49ff177e78',
    ),
    'stripped_profane_log': (
        'a6cf618e5fcb0303347b8769933f6aa6c9bb34fbb48acef3bc0f8aedb0f9c04c',
        'da75e0ea3d8db6125135fd3eca4f5ade9cd164707510a3954246899fa1c452fa',
    ),
}


def load(path):
    return json.loads((ASSETS / path).read_text(encoding='utf-8'))


class LogContentTest(unittest.TestCase):
    def test_log_wood_and_plank_names_in_all_locales(self):
        for locale, index in (('en_us', 0), ('es_es', 1), ('es_mx', 1), ('pt_br', 2)):
            with self.subTest(locale=locale):
                names = load(f'vampirebiomes_logs/lang/{locale}.json')
                archive_names = (*PLASMATIC_NAMES, *PLASMATIC_PLANK_NAMES, *BRANCH_NAMES, SAPLING)
                archive_keys = {f'block.vampirebiomes_logs.{name}' for name in archive_names}
                self.assertTrue(archive_keys <= names.keys())
                self.assertEqual({key: value for key, value in names.items() if key not in archive_keys}, {
                    f'block.vampirebiomes_logs.{name}': translations[index]
                    for name, translations in (LOG_NAMES | WOOD_NAMES | PLANK_NAMES | SHAPE_NAMES | FENCE_NAMES | VINE_NAMES).items()
                })

    def test_log_and_wood_models_and_textures(self):
        for name in LOG_NAMES.keys() | WOOD_NAMES.keys() | set(PLASMATIC_NAMES):
            with self.subTest(name=name):
                ref = f'{NS}:block/{name}'
                self.assertEqual(load(f'{NS}/items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': ref},
                })
                self.assertEqual(load(f'{NS}/blockstates/{name}.json'), {'variants': {
                    'axis=x': {'model': f'{ref}_horizontal', 'x': 90, 'y': 90},
                    'axis=y': {'model': ref},
                    'axis=z': {'model': f'{ref}_horizontal', 'x': 90},
                }})
                if name in WOOD_TEXTURES:
                    side = f'{NS}:block/{WOOD_TEXTURES[name]}'
                    textures = {'side': side, 'end': side}
                else:
                    textures = {'side': f'{ref}_side', 'end': f'{ref}_top'}
                for suffix in ('', '_horizontal'):
                    self.assertEqual(load(f'{NS}/models/block/{name}{suffix}.json'), {
                        'parent': f'minecraft:block/cube_column{suffix}',
                        'textures': textures,
                    })
                for face, digest in zip(('side', 'top'), TEXTURES.get(name, ())):
                    texture = ASSETS / NS / f'textures/block/{name}_{face}.png'
                    self.assertEqual(hashlib.sha256(texture.read_bytes()).hexdigest(), digest, texture.name)

    def test_log_generator_rejects_an_invalid_archive_without_outputs(self):
        with tempfile.TemporaryDirectory() as scratch:
            sources = Path(scratch)
            invalid = sources / 'invalid.mcaddon'
            invalid.write_bytes(b'not a ZIP')
            output = sources / 'resources'
            result = subprocess.run([sys.executable, '-B', LOG_GENERATOR, invalid, output],
                                    capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', 'Log import failed: File is not a zip file\n'))
            self.assertEqual(list(sources.iterdir()), [invalid])
            self.assertEqual(invalid.read_bytes(), b'not a ZIP')
