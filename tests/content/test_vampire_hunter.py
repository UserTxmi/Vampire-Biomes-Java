import hashlib
import json
from pathlib import Path
import sys
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / 'src/gameplay/resources'
ARCHIVE_NAME = 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
ARCHIVE = next((p / ARCHIVE_NAME for p in (ROOT, *ROOT.parents) if (p / ARCHIVE_NAME).is_file()), ROOT / ARCHIVE_NAME)
SKINS = (
    ('default', 'vampire_hunter', '0a9f4c810026262ddc1dff5c143ebf4666077ef4337e78c66499f0be04be94f7'),
    ('green', 'vampire_hunter_green', '7182be7c31a04eb4f84809a298d0fb39960e975cf6d24224b88642707fdbb37a'),
    ('brown', 'vampire_hunter_brown', '5846f87ff95dc5c9b0af39f77b6fbf9dfd8c9d925630f5c65d822a7c33542d88'),
)
LABELS = {'en_us': 'Vampire Hunter', 'es_es': 'Cazador de vampiros', 'es_mx': 'Cazador de vampiros',
          'pt_br': 'Caçador de Vampiros'}
KEY = 'entity.bg_vampirebiome.vampire_hunter'
sys.path.insert(0, str(ROOT / 'tools/content'))


class VampireHunter(unittest.TestCase):
    def test_shipped_skin_bytes_and_names(self):
        for skin_id, (_, name, digest) in enumerate(SKINS):
            with self.subTest(skin_id=skin_id):
                path = RESOURCES / f'assets/bg_vampirebiome/textures/entity/{name}.png'
                self.assertEqual(hashlib.sha256(path.read_bytes()).hexdigest(), digest)
        for locale, label in LABELS.items():
            path = RESOURCES / f'assets/vampirebiomes_hunter/lang/{locale}.json'
            self.assertEqual(json.loads(path.read_text(encoding='utf-8')), {KEY: label})

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive unavailable')
    def test_generator_matches_source_skin_id_order_and_checked_in_outputs(self):
        from generate_vampire_hunter import import_hunter

        with ZipFile(ARCHIVE) as archive:
            generated = import_hunter(archive)
            rp, = {path.split('/')[0] for path in archive.namelist() if path.split('/')[0].endswith(' RP')}
            client = json.loads(archive.read(f'{rp}/entity/bg/vampire_hunter.json'))['minecraft:client_entity']['description']
            controllers = json.loads(archive.read(f'{rp}/render_controllers/vb/vampire_hunter.json'))['render_controllers']
            controller = controllers[client['render_controllers'][0]]
            self.assertEqual(controller['textures'], ['Array.texture[query.skin_id]'])
            self.assertEqual(controller['arrays']['textures']['Array.texture'], [f'Texture.{slot}' for slot, _, _ in SKINS])
            for slot, name, _ in SKINS:
                path = f'assets/bg_vampirebiome/textures/entity/{name}.png'
                self.assertEqual(generated[path], archive.read(f"{rp}/{client['textures'][slot]}.png"))
        self.assertEqual(set(generated), {f'assets/bg_vampirebiome/textures/entity/{name}.png' for _, name, _ in SKINS}
                         | {f'assets/vampirebiomes_hunter/lang/{locale}.json' for locale in LABELS})
        for path, payload in generated.items():
            self.assertEqual((RESOURCES / path).read_bytes(), payload, path)


if __name__ == '__main__':
    unittest.main()
