"""Archive-backed tests for the canonical closed-bottom trapdoor slice."""

import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
SCRIPT = ROOT / 'tools/content/generate_trapdoor_visuals.py'
RESOURCES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
FAMILIES = ('dead', 'profane', 'plasmatic')


def run(output, archive=ARCHIVE):
    p = subprocess.run([sys.executable, '-B', str(SCRIPT), str(archive), str(output)],
                       cwd=ROOT, capture_output=True, text=True)
    return p.returncode, p.stdout, p.stderr


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


@unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive required')
class TrapdoorVisuals(unittest.TestCase):
    def test_canonical_models_and_sprites_are_deterministic(self):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as archive:
            a, b = (Path(directory) / name for name in ('a', 'b'))
            for out in (a, b):
                self.assertEqual(run(out), (0, 'Generated 6 static trapdoor resources.\n', ''))
            generated = snapshot(a)
            self.assertEqual(generated, snapshot(b))
            bp, = {n.split('/')[0] for n in archive.namelist() if ' BP/' in n}
            rp, = {n.split('/')[0] for n in archive.namelist() if ' RP/' in n}
            atlas = json.loads(archive.read(f'{rp}/textures/terrain_texture.json'))['texture_data']
            condition = ("q.block_state('minecraft:vertical_half') == 'bottom' && "
                         "q.block_state('minecraft:cardinal_direction') == 'north' && "
                         "!q.block_state('bg_vampirebiome:open')")
            expected = set()
            for family in FAMILIES:
                with self.subTest(family=family):
                    name = f'{family}_trapdoor'
                    block = json.loads(archive.read(f'{bp}/blocks/vb/{family}/trapdoor.json'))['minecraft:block']
                    active, = [p['components'] for p in block['permutations'] if p['condition'] == condition]
                    self.assertEqual(active['minecraft:transformation'], {'rotation': [0, 0, 0]})
                    comps = block['components']
                    geom, = json.loads(archive.read(f'{rp}/models/blocks/bg/trapdoor.json'))['minecraft:geometry']
                    self.assertEqual(comps['minecraft:geometry'], geom['description']['identifier'])
                    cube, = geom['bones'][0]['cubes']
                    self.assertEqual((cube['origin'], cube['size']), ([-8, 0, -8], [16, 3, 16]))
                    faces = {}
                    for side, face in cube['uv'].items():
                        u, v = face['uv']
                        du, dv = face['uv_size']
                        faces[side] = {'texture': '#trapdoor', 'uv': [u, v, u + du, v + dv]}
                    model = ASSETS / f'models/block/{name}_bottom.json'
                    png = ASSETS / f'textures/block/{name}.png'
                    self.assertEqual(json.loads(generated[model]), {
                        'textures': {'trapdoor': f'{NS}:block/{name}', 'particle': '#trapdoor'},
                        'elements': [{'from': [0, 0, 0], 'to': [16, 3, 16], 'faces': faces}],
                    })
                    sprite = atlas[comps['minecraft:material_instances']['*']['texture']]['textures']
                    self.assertEqual(generated[png], archive.read(f'{rp}/{sprite}.png'))
                    for path in (model, png):
                        self.assertEqual(generated[path], (RESOURCES / path).read_bytes())
                        expected.add(path)
            self.assertEqual(set(generated), expected)

    def test_existing_target_rejects_entire_batch(self):
        with TemporaryDirectory() as directory:
            output = Path(directory)
            relative = ASSETS / 'textures/block/profane_trapdoor.png'
            target = output / relative
            target.parent.mkdir(parents=True)
            target.write_bytes(b'keep')
            self.assertEqual(run(output), (1, '', f'Trapdoor import failed: output already exists: {relative.as_posix()}\n'))
            self.assertEqual(snapshot(output), {relative: b'keep'})

    def test_changed_canonical_transform_rejected_without_outputs(self):
        with TemporaryDirectory() as directory, ZipFile(ARCHIVE) as original:
            root = Path(directory)
            archive = root / 'changed.mcaddon'
            target, = [p for p in original.namelist() if p.endswith('/blocks/vb/profane/trapdoor.json')]
            with ZipFile(archive, 'x') as copy:
                for member in original.namelist():
                    raw = original.read(member)
                    if member == target:
                        block = json.loads(raw)
                        for perm in block['minecraft:block']['permutations']:
                            transform = perm['components']['minecraft:transformation']
                            if transform == {'rotation': [0, 0, 0]}:
                                transform['rotation'][1] = 90
                        raw = json.dumps(block).encode()
                    copy.writestr(member, raw)
            out = root / 'out'
            self.assertEqual(run(out, archive), (1, '', 'Trapdoor import failed: unexpected profane closed-bottom north visual\n'))
            self.assertFalse(out.exists())
