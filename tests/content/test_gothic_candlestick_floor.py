"""Check Batch 19 floor derivatives and original inventory assets."""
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
ICON = ASSETS / f'textures/item/{NAME}.png'
ITEM = ASSETS / f'items/{NAME}.json'
ITEM_MODEL = ASSETS / f'models/item/{NAME}.json'
LOCALES = ('en_US', 'es_ES', 'es_MX', 'pt_BR')
LANG = {locale: Path(f'assets/vampirebiomes_{NAME}/lang/{locale.lower()}.json') for locale in LOCALES}


class GothicCandlestickFloor(unittest.TestCase):
    def test_facing_and_translated_geometry(self):
        state = json.loads((RESOURCES / STATE).read_bytes())
        self.assertEqual(state, {'variants': {
            'facing=' + face: {'model': f'bg_vampirebiome:block/{NAME}_floor_single', **({'y': y} if y else {})}
            for face, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270))
        }})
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
            result = subprocess.run([sys.executable, '-B', str(ROOT / 'tools/content/generate_gothic_candlestick_floor.py'),
                                     str(ARCHIVE), str(RESOURCES / LOCAL), str(output)], capture_output=True, text=True)
            self.assertEqual((result.returncode, result.stdout, result.stderr), (0, 'Imported 9 Gothic Candlestick floor resources.\n', ''))
            expected = {STATE, MODEL, ICON, ITEM, ITEM_MODEL, *LANG.values()}
            self.assertEqual({p.relative_to(output) for p in output.rglob('*') if p.is_file()}, expected)
            for path in expected:
                self.assertEqual((output / path).read_bytes(), (RESOURCES / path).read_bytes(), path)


if __name__ == '__main__':
    unittest.main()
