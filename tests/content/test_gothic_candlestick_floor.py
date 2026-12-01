"""Check single and stacked floor derivatives and original inventory assets."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
RESOURCES = ROOT / 'src/gameplay/resources'
NAME = 'gothic_candlestick'
ASSETS = Path('assets/bg_vampirebiome')
STATE = ASSETS / f'blockstates/{NAME}.json'
MODEL = ASSETS / f'models/block/{NAME}_floor_single.json'
LOCAL = ASSETS / f'models/block/{NAME}_ground_0.json'
STACKS = {n: ASSETS / f'models/block/{NAME}_floor_stack_{n}.json' for n in range(1, 4)}
FACINGS = (('north', 0), ('east', 90), ('south', 180), ('west', 270))
SINGLE_VARIANTS = {
    f'facing={face}': {'model': f'bg_vampirebiome:block/{NAME}_floor_single', **({'y': y} if y else {})}
    for face, y in FACINGS
}


def unlit_variants():
    state = json.loads((RESOURCES / STATE).read_bytes())['variants']
    return {key.removesuffix(',is_lit=false'): variant for key, variant in state.items()
            if key.endswith(',is_lit=false')}


def invoke(output, *args):
    result = subprocess.run([sys.executable, '-B', str(ROOT / 'tools/content/generate_gothic_candlestick_floor.py'),
                             str(ARCHIVE), str(RESOURCES / LOCAL), str(output), *args], capture_output=True, text=True)
    return result.returncode, result.stdout, result.stderr
ICON = ASSETS / f'textures/item/{NAME}.png'
ITEM = ASSETS / f'items/{NAME}.json'
ITEM_MODEL = ASSETS / f'models/item/{NAME}.json'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
LANG = {locale: Path(f'assets/vampirebiomes_{NAME}/lang/{locale.lower()}.json') for locale in LOCALES}


class GothicCandlestickFloor(unittest.TestCase):
    def test_facing_and_translated_geometry(self):
        self.assertEqual(unlit_variants(), {
            f'amount={amount},facing={face}': {**variant, 'model': variant['model'] if amount == 0
                                              else f'bg_vampirebiome:block/{STACKS[amount].stem}'}
            for amount in range(4) for face, _ in FACINGS for variant in [SINGLE_VARIANTS[f'facing={face}']]
        })
        expected = json.loads((RESOURCES / LOCAL).read_bytes())
        for element in expected['elements']:
            for point in ('from', 'to'):
                element[point][2] -= 0.13 * 16
        self.assertEqual(json.loads((RESOURCES / MODEL).read_bytes()), expected)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_regenerates_with_original_icon_and_labels(self):
        with ZipFile(ARCHIVE) as archive:
            rp = 'Vampire Biomes Add-On 1.0.0 RP'
            self.assertEqual((RESOURCES / ICON).read_bytes(), archive.read(f'{rp}/textures/wypnt/vb/items/candlestick.png'))
            for locale, path in LANG.items():
                lines = dict(line.split('=', 1) for line in archive.read(f'{rp}/texts/{locale}.lang')
                             .decode('utf-8-sig').splitlines() if '=' in line)
                self.assertEqual(json.loads((RESOURCES / path).read_bytes()), {
                    f'block.bg_vampirebiome.{NAME}': lines[f'tile.bg_vampirebiome:{NAME}.name'],
                    f'item.bg_vampirebiome.{NAME}': lines[f'item.bg_vampirebiome:{NAME}'],
                })
        target = f'bg_vampirebiome:item/{NAME}'
        self.assertEqual(json.loads((RESOURCES / ITEM).read_bytes()), {'model': {'type': 'minecraft:model', 'model': target}})
        self.assertEqual(json.loads((RESOURCES / ITEM_MODEL).read_bytes()),
                         {'parent': 'minecraft:item/generated', 'textures': {'layer0': target}})
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            self.assertEqual(invoke(output), (0, 'Imported 9 Gothic Candlestick floor resources.\n', ''))
            expected = {STATE, MODEL, ICON, ITEM, ITEM_MODEL, *LANG.values()}
            self.assertEqual({p.relative_to(output) for p in output.rglob('*') if p.is_file()}, expected)
            self.assertEqual(json.loads((output / STATE).read_bytes()), {'variants': SINGLE_VARIANTS})
            for path in expected - {STATE}:
                self.assertEqual((output / path).read_bytes(), (RESOURCES / path).read_bytes(), path)

    def test_stack_translation_moves_element_pivots_with_their_bounds(self):
        for amount, path in STACKS.items():
            with self.subTest(amount=amount):
                source = LOCAL.with_name(f'{NAME}_ground_{amount}.json')
                expected = json.loads((RESOURCES / source).read_bytes())
                for element in expected['elements']:
                    for point in ('from', 'to'):
                        element[point][2] -= 0.13 * 16
                    if 'rotation' in element:
                        element['rotation']['origin'][2] -= 0.13 * 16
                model = json.loads((RESOURCES / path).read_bytes())
                self.assertEqual(model, expected)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_stack_mode_regenerates_only_variants_and_stack_models(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            self.assertEqual(invoke(output, '--stacks'), (0, 'Imported 4 Gothic Candlestick floor resources.\n', ''))
            expected = {STATE, *STACKS.values()}
            self.assertEqual({p.relative_to(output) for p in output.rglob('*') if p.is_file()}, expected)
            self.assertEqual(json.loads((output / STATE).read_bytes()), {'variants': unlit_variants()})
            for path in STACKS.values():
                self.assertEqual((output / path).read_bytes(), (RESOURCES / path).read_bytes(), path)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_floor_modes_refuse_to_overwrite_lit_mapping(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            state = output / STATE
            state.parent.mkdir(parents=True)
            original = (RESOURCES / STATE).read_bytes()
            state.write_bytes(original)
            for args in ((), ('--stacks',)):
                with self.subTest(args=args):
                    self.assertEqual(invoke(output, *args), (
                        1, '', 'Gothic Candlestick floor import failed: output already has lit variants; '
                        'stage floor assets in a separate resource root\n'))
                    self.assertEqual({p.relative_to(output): p.read_bytes()
                                      for p in output.rglob('*') if p.is_file()}, {STATE: original})


if __name__ == '__main__':
    unittest.main()
