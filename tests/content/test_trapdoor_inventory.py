"""Verify the archive-backed trapdoor inventory binding without baking a client."""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
GENERATOR = ROOT / 'tools/content/generate_trapdoor_inventory.py'
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
LANG = Path('assets/vampirebiomes_trapdoor_inventory/lang')
FAMILIES = ('dead', 'profane', 'plasmatic')
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')


def item_model(family):
    return ASSETS / f'models/item/{family}_trapdoor.json'


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


def run(output, archive=ARCHIVE):
    return subprocess.run([sys.executable, '-B', str(GENERATOR), str(archive), str(output)],
                          cwd=ROOT, capture_output=True, text=True, check=False)


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
class TrapdoorInventory(unittest.TestCase):
    def test_regeneration_matches_source_geometry_bindings_and_labels(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            root = Path(directory)
            first, second = root / 'first', root / 'second'
            for output in (first, second):
                result = run(output)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Generated 10 trapdoor inventory resources.\n', ''))
            actual = snapshot(first)
            self.assertEqual(actual, snapshot(second))
            bp, = {n.split('/')[0] for n in archive.namelist() if ' BP/' in n}
            rp, = {n.split('/')[0] for n in archive.namelist() if ' RP/' in n}
            geometry, = json.loads(archive.read(f'{rp}/models/blocks/bg/trapdoor.json'))['minecraft:geometry']
            gui = geometry['item_display_transforms']['gui']
            self.assertEqual(gui, {'translation': [0, -0.35, 0], 'fit_to_frame': False})
            cube, = geometry['bones'][0]['cubes']
            expected = {}
            for family in FAMILIES:
                name = f'{family}_trapdoor'
                source_item = json.loads(archive.read(f'{bp}/items/bg/{family}/trapdoor.json'))['minecraft:item']
                self.assertNotIn('minecraft:icon', source_item['components'])
                self.assertEqual(source_item['components']['minecraft:block_placer'], {
                    'block': f'bg_vampirebiome:{name}', 'replace_block_item': True,
                })
                parent = json.loads((RESOURCES / ASSETS / f'models/block/{name}_bottom.json').read_bytes())
                element, = parent['elements']
                self.assertEqual(element['from'], [p + shift for p, shift in zip(cube['origin'], (8, 0, 8))])
                self.assertEqual([hi - lo for lo, hi in zip(element['from'], element['to'])], cube['size'])
                for side, face in cube['uv'].items():
                    u, v = face['uv']
                    du, dv = face['uv_size']
                    self.assertEqual(element['faces'][side]['uv'], [u, v, u + du, v + dv])
                self.assertEqual(parent['textures']['trapdoor'], f'bg_vampirebiome:block/{name}')
                expected[ASSETS / f'items/{name}.json'] = {
                    'model': {'type': 'minecraft:model', 'model': f'bg_vampirebiome:item/{name}'},
                }
                expected[item_model(family)] = {
                    'parent': f'bg_vampirebiome:block/{name}_bottom',
                    'display': {'gui': {'translation': gui['translation']}},
                }
            for locale in LOCALES:
                lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                source = dict(line.split('=', 1) for line in lines if '=' in line)
                labels = {}
                for family in FAMILIES:
                    name = f'{family}_trapdoor'
                    labels[f'item.bg_vampirebiome.{name}'] = source[f'item.bg_vampirebiome:{name}']
                    labels[f'block.bg_vampirebiome.{name}'] = source[f'tile.bg_vampirebiome:{name}.name']
                expected[LANG / f'{locale.lower()}.json'] = labels
            self.assertEqual(set(actual), set(expected))
            for path, document in expected.items():
                self.assertEqual(json.loads(actual[path]), document, str(path))
                self.assertEqual(actual[path], (RESOURCES / path).read_bytes(), str(path))

    def test_changed_gui_source_is_rejected_before_any_write(self):
        with tempfile.TemporaryDirectory() as directory, ZipFile(ARCHIVE) as source:
            root = Path(directory)
            changed = root / 'changed.mcaddon'
            with ZipFile(changed, 'w') as archive:
                for member in source.namelist():
                    if '/textures/' in member and not member.endswith('/item_texture.json'):
                        continue
                    if '/models/' in member and not member.endswith('/bg/trapdoor.json'):
                        continue
                    if not member.endswith(('/trapdoor.json', '/item_texture.json', '.lang')):
                        continue
                    data = source.read(member)
                    if member.endswith('/models/blocks/bg/trapdoor.json'):
                        geometry = json.loads(data)
                        geometry['minecraft:geometry'][0]['item_display_transforms']['gui']['fit_to_frame'] = True
                        data = json.dumps(geometry).encode()
                    archive.writestr(member, data)
            output = root / 'output'
            result = run(output, changed)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (1, '', 'Trapdoor inventory import failed: unexpected source trapdoor geometry\n'))
            self.assertFalse(output.exists())

    def test_existing_inventory_target_is_rejected_without_touching_prior_art(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            relative = item_model('profane')
            prior = ASSETS / 'models/block/dead_trapdoor_bottom.json'
            for path, payload in ((relative, b'keep existing item model'), (prior, (RESOURCES / prior).read_bytes())):
                target = output / path
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes(payload)
            before = snapshot(output)
            result = run(output)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (
                1, '', f'Trapdoor inventory import failed: output already exists: {relative.as_posix()}\n',
            ))
            self.assertEqual(snapshot(output), before)


if __name__ == '__main__':
    unittest.main()
