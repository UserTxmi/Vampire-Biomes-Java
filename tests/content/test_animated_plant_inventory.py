"""Verify Eye and Soul inventory presentation against the original Bedrock pack."""

import hashlib
import json
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
GENERATOR = ROOT / 'tools/content/generate_animated_plant_inventory.py'
RESOURCES = ROOT / 'src/gameplay/resources'
NS = 'bg_vampirebiome'
ASSETS = Path('assets') / NS
LANG = Path('assets/vampirebiomes_animated_plant_inventory/lang')
PLANTS = {
    'eye_tall_plant': ('eye_plant_top', 'blocks/eye_plant_top', 'block/batch_tall_plant_eye_tall_plant_upper',
                       '1c0724137ac8182057c00c7eec98d6e032944d04c9339b7df4dc1af5d91fec5e'),
    'soul_plant': ('soul_plant', 'items/soul_plant', 'item/soul_plant',
                   '6743a7a69a4dfe7da2a989f97126966ac30625eb5e568427cc0441e7efbcbdb8'),
}
LABELS = {
    'en_US': ('Eye Tall Plant', 'Soul Plant'),
    'es_ES': ('Planta alta de ojos', 'Planta del alma'),
    'es_MX': ('Planta alta de ojos', 'Planta del alma'),
    'pt_BR': ('Planta Olho alta', 'Planta da Alma'),
}
EYE = ASSETS / f'textures/{PLANTS["eye_tall_plant"][2]}.png'
EYE_META = EYE.with_suffix('.png.mcmeta')
EYE_ANIMATION = {'animation': {'frames': list(range(7)), 'frametime': 4, 'height': 16, 'width': 16}}


def read_json(path):
    return json.loads(path.read_bytes())


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob('*') if p.is_file()}


def run_generator(output):
    return subprocess.run([sys.executable, '-B', str(GENERATOR), str(ARCHIVE), str(output)],
                          cwd=ROOT, capture_output=True, text=True)


class AnimatedPlantInventory(unittest.TestCase):
    def test_flat_inventory_models_bind_exact_source_sprites(self):
        for name, (_, _, texture, digest) in PLANTS.items():
            with self.subTest(plant=name):
                self.assertEqual(read_json(RESOURCES / ASSETS / f'items/{name}.json'), {
                    'model': {'type': 'minecraft:model', 'model': f'{NS}:item/{name}'},
                })
                self.assertEqual(read_json(RESOURCES / ASSETS / f'models/item/{name}.json'), {
                    'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:{texture}'},
                })
                png = RESOURCES / ASSETS / f'textures/{texture}.png'
                self.assertEqual(hashlib.sha256(png.read_bytes()).hexdigest(), digest)
        self.assertEqual(read_json(RESOURCES / EYE_META), EYE_ANIMATION)
        self.assertFalse((RESOURCES / ASSETS / 'textures/item/eye_tall_plant.png').exists())
        self.assertFalse((RESOURCES / ASSETS / 'textures/item/soul_plant.png.mcmeta').exists())

    def test_distinct_item_and_block_translation_keys(self):
        for locale, labels in LABELS.items():
            filename = f'{locale.lower()}.json'
            with self.subTest(locale=locale):
                expected = {f'{kind}.{NS}.{name}': value for name, value in zip(PLANTS, labels, strict=True)
                            for kind in ('item', 'block')}
                self.assertEqual(read_json(RESOURCES / LANG / filename), expected)
                for root in (ROOT / 'src/main/resources', RESOURCES):
                    for path in (root / 'assets').glob(f'*/lang/{filename}'):
                        if path != RESOURCES / LANG / filename:
                            self.assertFalse(expected.keys() & read_json(path).keys(), path)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_actual_archive_item_atlas_bindings_and_locale_entries(self):
        with ZipFile(ARCHIVE) as archive:
            bp = 'Vampire Biomes Add-On 1.0.0 BP'
            rp = 'Vampire Biomes Add-On 1.0.0 RP'
            atlas = json.loads(archive.read(f'{rp}/textures/item_texture.json'))['texture_data']
            flipbooks = json.loads(archive.read(f'{rp}/textures/flipbook_textures.json'))
            for name, (icon, sprite, texture, _) in PLANTS.items():
                with self.subTest(plant=name):
                    identifier = f'{NS}:{name}'
                    item = json.loads(archive.read(f'{bp}/items/bg/nature/{name}.json'))['minecraft:item']
                    self.assertEqual(item['description']['identifier'], identifier)
                    components = item['components']
                    placer = components['minecraft:block_placer']
                    self.assertEqual((placer['block'], placer['replace_block_item']), (identifier, True))
                    self.assertEqual(components['minecraft:icon']['textures']['default'], f'{NS}:{icon}')
                    source = f'textures/wypnt/vb/{sprite}'
                    self.assertEqual(atlas[f'{NS}:{icon}']['textures'], source)
                    self.assertEqual((RESOURCES / ASSETS / f'textures/{texture}.png').read_bytes(),
                                     archive.read(f'{rp}/{source}.png'))
                    entries = [entry for entry in flipbooks if entry['atlas_tile'] == f'{NS}:{icon}'
                               or entry['flipbook_texture'] == source]
                    self.assertEqual(entries, [{'atlas_tile': f'{NS}:{icon}', 'flipbook_texture': source,
                                                'ticks_per_frame': 4}] if name == 'eye_tall_plant' else [])
                    for locale in LABELS:
                        lines = archive.read(f'{rp}/texts/{locale}.lang').decode('utf-8-sig').splitlines()
                        names = read_json(RESOURCES / LANG / f'{locale.lower()}.json')
                        for kind, key in (('item', f'item.{identifier}'), ('block', f'tile.{identifier}.name')):
                            self.assertEqual([line.split('=', 1)[1] for line in lines if line.startswith(key + '=')],
                                             [names[f'{kind}.{NS}.{name}']])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_generator_reproduces_only_owned_outputs_and_preserves_shared_eye_art(self):
        expected = {ASSETS / directory / f'{name}.json' for name in PLANTS for directory in ('items', 'models/item')}
        expected.add(ASSETS / 'textures/item/soul_plant.png')
        expected.update(LANG / f'{locale.lower()}.json' for locale in LABELS)
        with TemporaryDirectory() as directory:
            output = Path(directory)
            for relative in (EYE, EYE_META):
                target = output / relative
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes((RESOURCES / relative).read_bytes())
            times = {p: (output / p).stat().st_mtime_ns for p in (EYE, EYE_META)}
            result = run_generator(output)
            self.assertEqual((result.returncode, result.stdout, result.stderr),
                             (0, 'Imported 9 animated plant inventory resources.\n', ''))
            self.assertEqual(snapshot(output), {p: (RESOURCES / p).read_bytes() for p in expected | {EYE, EYE_META}})
            self.assertEqual({p: (output / p).stat().st_mtime_ns for p in times}, times)

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_generator_refuses_invalid_shared_eye_art_before_writing(self):
        for relative in (EYE, EYE_META):
            with self.subTest(resource=relative), TemporaryDirectory() as directory:
                output = Path(directory)
                for path in (EYE, EYE_META):
                    target = output / path
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(b'{}' if path == relative else (RESOURCES / path).read_bytes())
                before = snapshot(output)
                result = run_generator(output)
                self.assertEqual((result.returncode, result.stdout, result.stderr),
                                 (1, '', f'Animated plant inventory import failed: shared Eye texture disagrees with source: {relative.as_posix()}\n'))
                self.assertEqual(snapshot(output), before)


if __name__ == '__main__':
    unittest.main()
