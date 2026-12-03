"""Archive-backed checks for both short-grass visual and inventory bindings."""
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
NS = 'bg_vampirebiome'
ASSETS = f'assets/{NS}'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
class ShortGrassAssets(unittest.TestCase):
    def test_regenerates_two_stateless_species(self):
        with TemporaryDirectory() as scratch, ZipFile(ARCHIVE) as archive:
            output = Path(scratch)
            cmd = [sys.executable, '-B', str(ROOT / 'tools/content/generate_short_grass_family.py'),
                   str(ARCHIVE), scratch]
            result = subprocess.run(cmd, capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (0, 'Generated 20 short grass resources.\n', ''))
            files = {p.relative_to(output).as_posix(): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            rp, = {p.split('/')[0] for p in archive.namelist() if ' RP/' in p}
            for wood in ('dead', 'profane'):
                name = f'{wood}_short_grass'
                block, item = f'{NS}:block/{name}', f'{NS}:item/{name}'
                for atlas in ('terrain', 'item'):
                    data = json.loads(archive.read(f'{rp}/textures/{atlas}_texture.json'))['texture_data']
                    texture = data[f'{NS}:{name}']['textures']
                    self.assertEqual(files[f'{ASSETS}/textures/block/{name}.png'], archive.read(f'{rp}/{texture}.png'))
                for path, data in {
                    f'blockstates/{name}.json': {'variants': {'': {'model': block}}},
                    f'models/block/{name}.json': {'parent': 'minecraft:block/cross', 'ambientocclusion': False,
                                                 'textures': {'cross': block}},
                    f'items/{name}.json': {'model': {'type': 'minecraft:model', 'model': item}},
                    f'models/item/{name}.json': {'parent': 'minecraft:item/generated', 'textures': {'layer0': block}},
                }.items():
                    self.assertEqual(json.loads(files[f'{ASSETS}/{path}']), data)
                lang_dir = 'vampirebiomes_short_grass' if wood == 'profane' else 'vampirebiomes_dead_short_grass'
                for locale in LOCALES:
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    prefix = f'tile.{NS}:{name}.name='
                    label, = [line[len(prefix):] for line in lines if line.startswith(prefix)]
                    path = f'assets/{lang_dir}/lang/{locale.lower()}.json'
                    expected = {f'block.vampirebiomes_logs.{name}': label}
                    if wood == 'dead':
                        prefix = f'item.{NS}:{name}='
                        item_label, = [line[len(prefix):] for line in lines if line.startswith(prefix)]
                        expected[f'item.{NS}.{name}'] = item_label
                    self.assertEqual(json.loads(files[path]), expected)
                loot = json.loads(files[f'data/{NS}/loot_table/blocks/{name}.json'])
                self.assertEqual(loot['random_sequence'], f'{NS}:blocks/{name}')
                self.assertEqual(len(loot['pools']), 2)
                for pool, drop, term in zip(loot['pools'], ('minecraft:wheat_seeds', f'{NS}:{name}'), (
                    {'type': 'minecraft:random_chance', 'chance': 0.0225},
                    {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}},
                ), strict=True):
                    self.assertEqual(pool, {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': drop}],
                                            'condition': {'type': 'minecraft:all_of', 'terms': [
                                                {'type': 'minecraft:entity_properties', 'entity': 'this',
                                                 'predicate': {'minecraft:type_specific/player': {'gamemode': ['survival']}}},
                                                {'type': 'minecraft:inverted', 'term': 'minecraft:tool/can_silk_touch'},
                                                term,
                                            ]}})
            self.assertEqual(len(files), 20)
            prod = ROOT / 'src/gameplay/resources'
            for path, data in files.items():
                self.assertTrue((prod / path).is_file(), path)
                self.assertEqual((prod / path).read_bytes(), data, path)
            legacy_cmd = [*cmd[:2], str(ROOT / 'tools/content/generate_profane_short_grass.py'), *cmd[3:]]
            for importer in (cmd, legacy_cmd):
                refused = subprocess.run(importer, capture_output=True, text=True)
                self.assertEqual((refused.returncode, refused.stdout, refused.stderr),
                                 (1, '', f'Short grass import failed: output already exists: {min(files)}\n'))
                self.assertEqual({p.relative_to(output).as_posix(): p.read_bytes()
                                  for p in output.rglob('*') if p.is_file()}, files)
