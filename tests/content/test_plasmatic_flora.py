"""Verify the Lost/Tear resource bindings and archive reproduction."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RES = ROOT / 'src/gameplay/resources'
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
NAMES = ('lost_plant', 'tear_plant')


class PlasmaticFloraAssets(unittest.TestCase):
    def test_bindings(self):
        def read(path):
            return json.loads((RES / ASSETS / path).read_bytes())
        lost = f'{NS}:block/lost_plant'
        self.assertEqual(read('models/block/lost_plant.json'), {
            'parent': 'minecraft:block/cross', 'ambientocclusion': False, 'textures': {'cross': lost},
        })
        self.assertEqual(read('blockstates/lost_plant.json'), {'variants': {'': {'model': lost}}})
        self.assertEqual(read('blockstates/tear_plant.json'), {'variants': {
            f'half={half}': {'model': f'{NS}:block/batch_tall_plant_tear_plant_{half}'} for half in ('lower', 'upper')
        }})
        for name, sprite in zip(NAMES, (lost, f'{NS}:block/batch_tall_plant_tear_plant_upper'), strict=True):
            self.assertEqual(read(f'items/{name}.json'), {'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'}})
            self.assertEqual(read(f'models/item/{name}.json'), {
                'parent': 'minecraft:item/generated', 'textures': {'layer0': sprite},
            })
        for half in ('lower', 'upper'):
            name = f'batch_tall_plant_tear_plant_{half}'
            self.assertEqual(read(f'models/block/{name}.json'), {
                'parent': f'{NS}:block/batch_tall_plant_{half}', 'textures': {'plant': f'{NS}:block/{name}'},
            })
            self.assertFalse((RES / ASSETS / f'textures/block/{name}.png.mcmeta').exists())
        self.assertFalse((RES / ASSETS / 'textures/block/lost_plant.png.mcmeta').exists())

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_reproduction_and_source_sprites(self):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            out = Path(directory)
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_plasmatic_flora.py'),
                   str(ARCHIVE), str(RES), directory]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Generated 12 plasmatic flora resources.\n', ''))
            generated = {p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}
            self.assertEqual(len(generated), 12)
            for file, data in generated.items():
                self.assertEqual(data, (RES / file).read_bytes(), file)
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            for sprite, target in (('lost_plant', 'lost_plant'), ('tear_plant_bottom', 'batch_tall_plant_tear_plant_lower'),
                                   ('tear_plant_upper', 'batch_tall_plant_tear_plant_upper')):
                path = atlas[f'{NS}:{sprite}']['textures']
                self.assertEqual((RES / ASSETS / f'textures/block/{target}.png').read_bytes(), archive.read(f'{rp}/{path}.png'))
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                source = dict(line.split('=', 1) for line in lines if '=' in line)
                expected = {f'{prefix}.{NS}.{name}': source[key] for name in NAMES for prefix, key in
                            (('block', f'tile.{NS}:{name}.name'), ('item', f'item.{NS}:{name}'))}
                self.assertEqual(json.loads(generated[Path(f'assets/vampirebiomes_plasmatic_flora/lang/{locale.lower()}.json')]), expected)
            refused = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                             (1, '', f'Plasmatic flora import failed: output already exists: {min(generated).as_posix()}\n'))
            self.assertEqual({p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}, generated)
