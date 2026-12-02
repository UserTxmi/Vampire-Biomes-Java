"""Check each wood chest against archived geometry, sprites, labels and recipe."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
ASSET = Path('assets') / NS
DATA = Path('data') / NS
CENTERS = {'dead': 'minecraft:chest', 'plasmatic': 'minecraft:gold_ingot'}


class WoodChests(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
    def test_source_bindings_and_regeneration(self):
        with TemporaryDirectory() as scratch, ZipFile(ARCHIVE) as z:
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_wood_chests.py'), str(ARCHIVE), scratch]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Generated 20 wood chest resources.\n', ''))
            output = Path(scratch)
            files = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(len(files), 20)
            for path, data in files.items():
                self.assertEqual(data, (RES / path).read_bytes(), path)
            rp, = {p.split('/')[0] for p in z.namelist() if ' RP/' in p}
            atlas = json.loads(z.read(f'{rp}/textures/item_texture.json'))['texture_data']
            for wood, center in CENTERS.items():
                with self.subTest(wood=wood):
                    name = wood + '_chest'
                    id_ = f'{NS}:{name}'
                    desc = json.loads(z.read(f'{rp}/entity/bg/chest/{wood}.json'))['minecraft:client_entity']['description']
                    self.assertEqual(files[ASSET / f'textures/block/{name}.png'], z.read(f"{rp}/{desc['textures']['default']}.png"))
                    self.assertEqual(files[ASSET / f'textures/item/{name}.png'], z.read(f"{rp}/{atlas[id_]['textures']}.png"))
                    geom, = json.loads(z.read(f'{rp}/models/entity/bg/chest/{wood}.json'))['minecraft:geometry']
                    model = json.loads(files[ASSET / f'models/block/{name}.json'])
                    cubes = [c for b in geom['bones'] for c in b.get('cubes', [])]
                    self.assertEqual(len(model['elements']), len(cubes))
                    for cube, el in zip(cubes, model['elements'], strict=True):
                        inflate = cube.get('inflate', 0)
                        offset = [8, 0, 8]
                        self.assertEqual(el['from'], [round(o + c - inflate, 6) for o, c in zip(offset, cube['origin'])])
                        self.assertEqual(el['to'], [round(o + c + s + inflate, 6)
                                                   for o, c, s in zip(offset, cube['origin'], cube['size'])])
                        for face, uv in cube['uv'].items():
                            u, v = uv['uv']; du, dv = uv['uv_size']
                            self.assertEqual(el['faces'][face], {'texture': '#chest', 'uv': [u / 8, v / 8, (u + du) / 8, (v + dv) / 8]})
                    recipe = json.loads(files[DATA / f'recipe/{name}.json'])
                    planks = f'{NS}:{wood}_planks'
                    self.assertEqual(recipe, {'type': 'minecraft:crafting_shaped', 'category': 'misc',
                                              'pattern': ['AAA', 'ACA', 'AAA'], 'key': {'A': planks, 'C': center},
                                              'result': {'id': id_, 'count': 1}})
                    unlock = json.loads(files[DATA / f'advancement/recipes/building_blocks/{name}.json'])
                    self.assertEqual(unlock['criteria'], {'has_ingredient': {'trigger': 'minecraft:inventory_changed',
                                                                              'conditions': {'items': [{'items': planks}]}}})
                    self.assertEqual(unlock['requirements'], [['has_ingredient']])
                    self.assertEqual(unlock['rewards'], {'recipes': [id_]})
            refused = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                             (1, '', f'Wood chest import failed: output already exists: {min(files).as_posix()}\n'))
            self.assertEqual({p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}, files)
