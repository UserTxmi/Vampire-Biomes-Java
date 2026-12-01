import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
ITEM_ID = 'bg_vampirebiome:skull_with_candle'
NAME_KEY = 'item.bg_vampirebiome.skull_with_candle'
MODEL = 'bg_vampirebiome:item/skull_with_candle'
ASSETS = 'assets/bg_vampirebiome'
ITEM_PATH = f'{ASSETS}/items/skull_with_candle.json'
MODEL_PATH = f'{ASSETS}/models/item/skull_with_candle.json'
TEXTURE_PATH = f'{ASSETS}/textures/item/skull_with_candle.png'
LANG = 'assets/vampirebiomes_skull_candle_item/lang'
ICON = 'bg_vampirebiome:skull_candles'
SPRITE = 'textures/wypnt/vb/items/skull_candles'
DIGEST = '274b57c6e4b07b01a2ef518f6a10d7c2955bb4af3e3a949ea581e74e50a1745e'
LABELS = {
    'en_US': 'Skull with a Candle',
    'es_ES': 'Calavera con vela',
    'es_MX': 'Calavera con vela',
    'pt_BR': 'Crânio com Vela',
}


class SkullCandleItem(unittest.TestCase):
    def test_native_flat_item_model(self):
        self.assertEqual(json.loads((RESOURCES / ITEM_PATH).read_bytes()), {
            'model': {'type': 'minecraft:model', 'model': MODEL},
        })
        self.assertEqual(json.loads((RESOURCES / MODEL_PATH).read_bytes()), {
            'parent': 'minecraft:item/generated', 'textures': {'layer0': MODEL},
        })

    def test_exact_native_icon_and_item_names(self):
        self.assertEqual(hashlib.sha256((RESOURCES / TEXTURE_PATH).read_bytes()).hexdigest(), DIGEST)
        for locale, label in LABELS.items():
            with self.subTest(locale=locale):
                path = RESOURCES / LANG / f'{locale.lower()}.json'
                self.assertEqual(json.loads(path.read_bytes()), {NAME_KEY: label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_native_icon_and_names_match_bedrock_item(self):
        with ZipFile(ARCHIVE) as archive:
            roots = {member.split('/', 1)[0] for member in archive.namelist()}
            bp, = (root for root in roots if root.endswith(' BP'))
            rp, = (root for root in roots if root.endswith(' RP'))
            item = json.loads(archive.read(f'{bp}/items/bg/construction/skull_with_candle.json'))['minecraft:item']
            self.assertEqual(item['description']['identifier'], ITEM_ID)
            components = item['components']
            self.assertEqual(components['minecraft:block_placer'], {'block': ITEM_ID, 'replace_block_item': True})
            icon = components['minecraft:icon']['textures']['default']
            self.assertEqual(icon, ICON)
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            self.assertEqual(atlas[icon]['textures'], SPRITE)
            self.assertEqual((RESOURCES / TEXTURE_PATH).read_bytes(), archive.read(f'{rp}/{SPRITE}.png'))
            for locale in LABELS:
                with self.subTest(locale=locale):
                    lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                    prefix = f'item.{ITEM_ID}='
                    native = json.loads((RESOURCES / LANG / f'{locale.lower()}.json').read_bytes())
                    self.assertEqual([line[len(prefix):] for line in lines if line.startswith(prefix)], [native[NAME_KEY]])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_cli_regenerates_only_item_assets_and_preserves_block_assets(self):
        block_paths = (
            f'{ASSETS}/blockstates/skull_with_candle.json',
            f'{ASSETS}/models/block/skull_with_candle.json',
            f'{ASSETS}/textures/block/skull_with_candle.png',
        )
        item_paths = (ITEM_PATH, MODEL_PATH, TEXTURE_PATH, *(f'{LANG}/{locale.lower()}.json' for locale in LABELS))
        command = [sys.executable, '-B', str(ROOT / 'tools/content/generate_skull_candle_item.py'), str(ARCHIVE)]
        with tempfile.TemporaryDirectory() as tmp:
            output = Path(tmp)
            for path in block_paths:
                dest = output / path
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes((RESOURCES / path).read_bytes())
            block_times = [(output / path).stat().st_mtime_ns for path in block_paths]
            for _ in range(2):
                result = subprocess.run([*command, str(output)], capture_output=True, text=True)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (0, 'Imported 7 inventory resources for Skull with Candle.\n', ''))
                self.assertEqual({p.relative_to(output).as_posix(): p.read_bytes()
                                  for p in output.rglob('*') if p.is_file()},
                                 {p: (RESOURCES / p).read_bytes() for p in (*item_paths, *block_paths)})
                self.assertEqual([(output / path).stat().st_mtime_ns for path in block_paths], block_times)
