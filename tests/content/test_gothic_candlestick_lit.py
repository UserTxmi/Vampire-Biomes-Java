"""Check lit floor variants and the deliberately limited native material mapping."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ASSETS = Path('assets/bg_vampirebiome')
MODELS = ASSETS / 'models/block'
STATE = ASSETS / 'blockstates/gothic_candlestick.json'
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
EXPORT = ROOT / '.local/toolkit-v074/specialized/v074/export-models/geometry.bg_vampirebiome_gothic_candlestick_floor.json'
GENERATOR = ROOT / 'tools/content/generate_gothic_candlestick_lit.py'
FLOOR_GENERATOR = ROOT / 'tools/content/generate_gothic_candlestick_floor.py'
GROUND = RESOURCES / MODELS / 'gothic_candlestick_ground_0.json'
LIT = [MODELS / f'gothic_candlestick_lit_{n}.json' for n in range(4)]
UNLIT = [MODELS / 'gothic_candlestick_floor_single.json',
         *(MODELS / f'gothic_candlestick_floor_stack_{n}.json' for n in range(1, 4))]


def load(path):
    return json.loads(path.read_bytes())


class GothicCandlestickLit(unittest.TestCase):
    def test_lit_and_unlit_variants_preserve_facing(self):
        variants = load(RESOURCES / STATE)['variants']
        self.assertEqual(len(variants), 32)
        for amount in range(4):
            for facing, angle in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                prefix = f'amount={amount},facing={facing},is_lit='
                for lit, model in [('true', LIT[amount]), ('false', UNLIT[amount])]:
                    self.assertEqual(variants[prefix + lit], {
                        'model': f'bg_vampirebiome:block/{model.stem}', **({'y': angle} if angle else {})})

    def test_only_candle_elements_change_directional_shade(self):
        for amount, (lit, unlit) in enumerate(zip(LIT, UNLIT, strict=True)):
            with self.subTest(amount=amount):
                original, derivative = load(RESOURCES / unlit), load(RESOURCES / lit)
                count = 0
                faces = 0
                for before, after in zip(original['elements'], derivative['elements'], strict=True):
                    faces += len(before['faces'])
                    materials = {face['texture'] for face in before['faces'].values()}
                    if materials == {'#candle'}:
                        self.assertEqual(after.pop('shade_direction_override'), 'up')
                        count += 1
                    else:
                        self.assertEqual(materials, {'#pedestal'})
                        self.assertNotIn('shade_direction_override', after)
                self.assertEqual((count, faces), (2 * (amount + 1), (32, 44, 58, 76)[amount]))
                self.assertEqual(derivative, original)

    @unittest.skipUnless(ARCHIVE.is_file() and EXPORT.is_file(), 'local archive or Toolkit export unavailable')
    def test_regeneration_and_rejection(self):
        with tempfile.TemporaryDirectory() as directory:
            scratch = Path(directory)
            output = scratch / 'output'

            def invoke(command, *args):
                result = subprocess.run([sys.executable, '-B', str(command), *map(str, args)], capture_output=True, text=True)
                return result.returncode, result.stdout, result.stderr

            self.assertEqual(invoke(FLOOR_GENERATOR, ARCHIVE, GROUND, output),
                             (0, 'Imported 9 Gothic Candlestick floor resources.\n', ''))
            self.assertEqual(invoke(FLOOR_GENERATOR, ARCHIVE, GROUND, output, '--stacks'),
                             (0, 'Imported 4 Gothic Candlestick floor resources.\n', ''))
            staged = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(invoke(GENERATOR, ARCHIVE, EXPORT, output, output),
                             (0, 'Imported 5 Gothic Candlestick lit floor resources.\n', ''))
            expected = {**staged, **{p: (RESOURCES / p).read_bytes() for p in [STATE, *LIT]}}
            snapshots = {p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}
            self.assertEqual(snapshots, expected)
            self.assertEqual(invoke(GENERATOR, ARCHIVE, EXPORT, output, output),
                             (0, 'Imported 5 Gothic Candlestick lit floor resources.\n', ''))
            self.assertEqual({p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}, snapshots)
            edited = load(EXPORT)
            edited['data']['bones'][0]['cubes'][0]['source_material_instances']['north'] = 'candle'
            invalid = scratch / 'invalid.json'
            invalid.write_text(json.dumps(edited), encoding='utf-8')
            self.assertEqual(invoke(GENERATOR, ARCHIVE, invalid, output, output), (
                1, '', 'Gothic Candlestick lit import failed: Toolkit export does not match original floor geometry\n'))
            self.assertEqual({p.relative_to(output): p.read_bytes() for p in output.rglob('*') if p.is_file()}, snapshots)
