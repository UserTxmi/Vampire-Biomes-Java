import json
from pathlib import Path
import unittest
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
ARCHIVE = ROOT / 'Vampire Biomes Add-On 1.0.0 (addon).mcaddon'
DATA = ROOT / 'src/gameplay/resources/data/bg_vampirebiome'
TABLE = DATA / 'loot_table/blocks/profane_leaves.json'
SHEARS = {'type': 'minecraft:match_tool', 'predicate': {'items': 'minecraft:shears'}}
NOT_SHEARS = {'type': 'minecraft:inverted', 'term': SHEARS}


def conditions(node):
    terms = ([node['condition']] if 'condition' in node else []) + node.get('conditions', [])
    return [term for condition in terms
            for term in (condition['terms'] if condition['type'] == 'minecraft:all_of' else [condition])]


class ProfaneLeafLootTest(unittest.TestCase):
    def setUp(self):
        self.table = json.loads(TABLE.read_text(encoding='utf-8'))

    def test_shears_still_drop_one_leaf_block(self):
        self.assertEqual(self.table['type'], 'minecraft:block')
        self.assertEqual(self.table['random_sequence'], 'bg_vampirebiome:blocks/profane_leaves')
        pools = [pool for pool in self.table['pools'] if SHEARS in conditions(pool)]
        self.assertEqual(len(pools), 1)
        self.assertEqual(pools[0]['rolls'], 1)
        self.assertEqual(conditions(pools[0]), [SHEARS])
        self.assertEqual(pools[0]['entries'], [{'type': 'minecraft:item', 'name': 'bg_vampirebiome:profane_leaves'}])

    def test_nonshears_sapling_has_its_own_two_and_a_half_percent_roll(self):
        entries = [{'type': 'minecraft:item', 'name': 'bg_vampirebiome:profane_sapling'}]
        pools = [pool for pool in self.table['pools'] if pool['entries'] == entries]
        self.assertEqual(len(pools), 1, 'expected a separate sapling pool')
        self.assertEqual(pools[0]['rolls'], 1)
        self.assertCountEqual(conditions(pools[0]), [NOT_SHEARS, {'type': 'minecraft:random_chance', 'chance': .025}])

    def test_unreachable_stick_and_apple_sequence_is_not_ported(self):
        entries = [entry for pool in self.table['pools'] for entry in pool['entries']]
        self.assertCountEqual(entries, [
            {'type': 'minecraft:item', 'name': 'bg_vampirebiome:profane_leaves'},
            {'type': 'minecraft:item', 'name': 'bg_vampirebiome:profane_sapling'},
        ])

    @unittest.skipUnless(ARCHIVE.is_file(), 'local Bedrock archive not available')
    def test_source_dispatch_skips_sequence_only_entries_before_resolution(self):
        with ZipFile(ARCHIVE) as archive:
            path, = (path for path in archive.namelist() if path.endswith(' BP/scripts/vb/main.js'))
            source = archive.read(path).decode('utf-8-sig')
        leaves = source.split('var LEAVES_LOOT = {', 1)[1].split('LOOT_TABLES.set(', 1)[0]
        self.assertRegex(leaves, r'(?s)entries:\s*\[\s*\{\s*weight: 1,\s*sequence:\s*\[\s*\{\s*'
                                 r'item: MinecraftItemTypes\.Stick,\s*count: 1,.*?chance: 0\.01\b.*?'
                                 r'item: MinecraftItemTypes\.Apple,\s*count: 1,.*?chance: 0\.05\s*'
                                 r'\}\s*\]\s*\}\s*\]\s*\}\s*\],\s*conditions: \[NOT_SHEAR_CONDITION\]')
        dispatch = source.split('function getLootDrops(', 1)[1].split('function spawnItems(', 1)[0]
        self.assertRegex(dispatch, r'const selected = weightedRandom\(validEntries\.filter\(\(e\) => '
                                   r'"item" in e \|\| "tag" in e\)\);\s*'
                                   r'if \(!selected \|\| "empty" in selected\)\s*continue;\s*'
                                   r'result\.push\(\.\.\.resolveEntry\(selected, context\)\);')
        profane = source.split('LOOT_TABLES.set(ProjectBlockTypes.ProfaneLeaves, {', 1)[1].split('});', 1)[0]
        self.assertRegex(profane, r'(?s)LEAVES_LOOT,.*?chance: 0\.025\b.*?NOT_SHEAR_CONDITION.*?'
                                  r'item: ProjectItemTypes\.ProfaneSapling.*?conditions: \[SHEAR_CONDITION\].*?'
                                  r'item: ProjectBlockTypes\.ProfaneLeaves')
