import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ASSETS = ROOT / 'src/main/resources/assets'
NS = 'bg_vampirebiome'
PLASMATIC_NAMES = ('plasmatic_log', 'stripped_plasmatic_log', 'plasmatic_wood', 'stripped_plasmatic_wood')
PLASMATIC_WOOD = {name for name in PLASMATIC_NAMES if name.endswith('_wood')}


class PlasmaticLogSourceTest(unittest.TestCase):
    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_plasmatic_sprites_match_the_source_atlas(self):
        with ZipFile(ARCHIVE) as archive:
            atlas_path, = (name for name in archive.namelist() if name.endswith(' RP/textures/terrain_texture.json'))
            rp = atlas_path.split('/', 1)[0]
            atlas = json.loads(archive.read(atlas_path).decode('utf-8-sig'))['texture_data']
            for java, source in (('plasmatic_log', 'plasmatic_log'),
                                 ('stripped_plasmatic_log', 'plasmatic_stripped_log')):
                for face in ('side', 'top'):
                    with self.subTest(name=java, face=face):
                        sprite = atlas[f'{NS}:{source}_{face}']['textures']
                        output = ASSETS / NS / f'textures/block/{java}_{face}.png'
                        self.assertEqual(output.read_bytes(), archive.read(f'{rp}/{sprite}.png'))

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_plasmatic_names_match_the_source_in_all_four_locales(self):
        with ZipFile(ARCHIVE) as archive:
            for locale in ('en_US', 'es_ES', 'es_MX', 'pt_BR'):
                source, = (name for name in archive.namelist() if name.endswith(f' RP/texts/{locale}.lang'))
                names = dict(line.split('=', 1) for line in archive.read(source).decode('utf-8-sig').splitlines()
                             if line and not line.startswith('#') and '=' in line)
                output = ASSETS / f'vampirebiomes_logs/lang/{locale.lower()}.json'
                translated = json.loads(output.read_text(encoding='utf-8'))
                for name in PLASMATIC_NAMES:
                    with self.subTest(locale=locale, name=name):
                        self.assertEqual(translated[f'block.vampirebiomes_logs.{name}'],
                                         names[f'tile.{NS}:{name}.name'])
