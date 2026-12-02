"""Archive-backed checks for bone soil resources and installed Dead Dirt with Bones."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
BASE = Path('assets/bg_vampirebiome')


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
class BoneSoilAssets(unittest.TestCase):
    def test_staged_family_assets(self):
        with TemporaryDirectory() as scratch, ZipFile(ARCHIVE) as archive:
            root = Path(scratch)
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            for family in ('dead', 'profane'):
                with self.subTest(family=family):
                    out = root / family
                    cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_bone_soils.py'), str(ARCHIVE),
                           str(out), family]
                    result = subprocess.run(cmd, capture_output=True, text=True)
                    self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Generated 8 bone soil resources.\n', ''))
                    name = f'{family}_dirt_bones'
                    model = f'bg_vampirebiome:block/{name}'
                    key = f'bg_vampirebiome:{name}'
                    files = {p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}
                    png = atlas[key]['textures']
                    self.assertEqual(files[BASE / f'textures/block/{name}.png'], archive.read(f'{rp}/{png}.png'))
                    expected = {
                        f'blockstates/{name}.json': {'variants': {'': {'model': model}}},
                        f'models/block/{name}.json': {'parent': 'minecraft:block/cube_all', 'textures': {'all': model}},
                        f'items/{name}.json': {'model': {'type': 'minecraft:model', 'model': model}},
                    }
                    for path, data in expected.items():
                        self.assertEqual(json.loads(files[BASE / path]), data)
                    for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                        prefix = f'tile.{key}.name='
                        value, = [line[len(prefix):] for line in archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                                  if line.startswith(prefix)]
                        lang = Path(f'assets/vampirebiomes_bone_soils/lang/{locale.lower()}.json')
                        self.assertEqual(json.loads(files[lang]), {f'block.vampirebiomes_ground.{name}': value})
                    self.assertEqual(len(files), 8)
                    if family == 'dead':
                        for path, data in files.items():
                            self.assertEqual((ROOT / 'src/gameplay/resources' / path).read_bytes(), data, path)
                    refused = subprocess.run(cmd, capture_output=True, text=True)
                    self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                                     (1, '', f'Bone soil import failed: output already exists: {min(files).as_posix()}\n'))
                    self.assertEqual({p.relative_to(out): p.read_bytes() for p in out.rglob('*') if p.is_file()}, files)
