"""Contract for reusable Java campfire and empty flower-pot fragments."""
from array import array
from itertools import product
import struct
import unittest

import test_profane_camp_barrels as barrels
import test_profane_camp_spawners as spawners
from test_profane_camp_spawners import MEMBERS, decode, name_tag
from tools.world.camp_block_entities import convert_barrels
from tools.world.convert_structures import convert

FIRE = 'minecraft:campfire'
POT = 'minecraft:flower_pot'
DIRT = 'bg_vampirebiome:profane_dirt'
TIMERS = {f'ItemTime{i}': (3, 0) for i in range(1, 5)}
FIRES = [((2, 1, 2), 'west'), ((2, 1, 4), 'south'), ((4, 1, 4), 'east'), ((4, 1, 2), 'north'),
         ((4, 1, 3), 'south'), ((3, 1, 2), 'east'), ((2, 1, 3), 'north'), ((3, 1, 4), 'west'),
         None, None, None, None]
POTS = [((1, 1, 5), (5, 2, 4)), ((4, 2, 1), (5, 1, 5)), ((1, 2, 2), (5, 1, 1)),
        ((1, 1, 1), (2, 2, 5)), ((1, 2, 1),), ((1, 2, 5),), ((5, 2, 5),), ((5, 2, 1),),
        (), (), (), ()]


def hearth_converter():
    from tools.world.camp_block_entities import convert_hearths
    return convert_hearths


class ProfaneCampHearths(unittest.TestCase):
    def sources(self):
        return spawners.ProfaneCampSpawners().source_members()

    def test_source_positions_state_and_empty_metadata(self):
        sources = self.sources()
        for member, fire, pots in zip(MEMBERS, FIRES, POTS, strict=True):
            with self.subTest(member=member):
                # Read the saved palette and both layers, not the converter's cell mapping.
                root = decode(sources[member], '<')
                structure = root['structure'][1]
                palette = structure['palette'][1]['default'][1]
                primary, secondary = ([index for _, index in layer] for _, layer in structure['block_indices'][1])
                blocks = [entry for _, entry in palette['block_palette'][1]]
                positions = palette['block_position_data'][1]
                size = [value for _, value in root['size'][1]]
                origin = [value for _, value in root['structure_world_origin'][1]]
                cells = dict(zip(product(*(range(n) for n in size)), range(len(primary)), strict=True))
                expected = {pos: POT for pos in pots}
                if fire:
                    expected[fire[0]] = FIRE
                self.assertEqual(expected, {pos: blocks[primary[i]]['name'][1] for pos, i in cells.items()
                                            if primary[i] >= 0 and blocks[primary[i]]['name'][1] in (POT, FIRE)})
                self.assertEqual({str(cells[pos]) for pos in expected},
                                 {i for i, (_, wrapper) in positions.items()
                                  if wrapper.get('block_entity_data', (0, {}))[1].get('id')
                                  in ((8, 'Campfire'), (8, 'FlowerPot'))})
                for pos, name in expected.items():
                    i = cells[pos]
                    self.assertEqual(secondary[i], -1)
                    if name == FIRE:
                        under = cells[(pos[0], pos[1] - 1, pos[2])]
                        self.assertGreaterEqual(primary[under], 0)
                        self.assertEqual(blocks[primary[under]]['name'], (8, DIRT))
                        state = {'extinguished': (1, 0), 'minecraft:cardinal_direction': (8, fire[1])}
                        entity = {'id': (8, 'Campfire'), **TIMERS}
                    else:
                        state = {'update_bit': (1, 0)}
                        entity = {'id': (8, 'FlowerPot')}
                    self.assertEqual(blocks[primary[i]]['states'], (10, state))
                    entity.update(isMovable=(1, 1), **{axis: (3, start + local)
                                  for axis, start, local in zip('xyz', origin, pos, strict=True)})
                    self.assertEqual(positions[str(i)], (10, {'block_entity_data': (10, entity)}))

    def test_native_fragments_for_all_saved_rotations(self):
        sources = self.sources()
        convert_hearths = hearth_converter()
        for member, fire, pots in zip(MEMBERS, FIRES, POTS, strict=True):
            with self.subTest(member=member):
                expected = [{'pos': list(pos), 'state': {'id': POT}} for pos in pots]
                if fire:
                    pos, facing = fire
                    expected.append({'pos': list(pos), 'state': {'id': FIRE, 'properties': {
                        'facing': facing, 'lit': 'true', 'signal_fire': 'false', 'waterlogged': 'false'}},
                        'nbt': {'id': FIRE, 'Items': [], 'CookingTimes': array('i', [0] * 4),
                                'CookingTotalTimes': array('i', [0] * 4)}})
                self.assertEqual(convert_hearths(sources[member]), sorted(expected, key=lambda block: block['pos']))

    def test_unsupported_contents_tags_and_context_fail_closed(self):
        source = self.sources()[MEMBERS[0]]
        decoded = decode(source, '<')
        primary, secondary = ([index for _, index in layer] for _, layer in decoded['structure'][1]['block_indices'][1])
        pack = lambda layer: struct.pack('<Bi', 3, len(layer)) + struct.pack(f'<{len(layer)}i', *layer)
        layer_bytes = pack(primary) + pack(secondary)
        with_secondary_block = list(secondary)
        with_secondary_block[51] = primary[51]  # No secondary payload at a hearth is supported in this slice.
        with_wrong_support = list(primary)
        with_wrong_support[44] = -1  # Fire offset 51 minus depth 7.
        timer = name_tag(3, 'ItemTime1') + struct.pack('<i', 0)
        pot = name_tag(8, 'id') + b'\x09\x00FlowerPot'
        extinguished = name_tag(1, 'extinguished') + b'\0'
        mutations = [
            ('nonzero cooking timer', timer, name_tag(3, 'ItemTime1') + struct.pack('<i', 1)),
            ('timer not an int', timer, name_tag(2, 'ItemTime1') + b'\0\0'),
            ('fire has contents', timer, timer + name_tag(9, 'Items') + b'\x0a\x01\0\0\0\0'),
            ('pot has plant data', pot, pot + name_tag(10, 'PlantBlock') + b'\0'),
            ('extinguished not a byte', extinguished, name_tag(3, 'extinguished') + b'\0' * 4),
            ('unsupported secondary block', layer_bytes, pack(primary) + pack(with_secondary_block)),
            ('unresolved signal support', layer_bytes, pack(with_wrong_support) + pack(secondary)),
        ]
        convert_hearths = hearth_converter()
        for label, before, after in mutations:
            with self.subTest(case=label):
                self.assertGreater(source.count(before), 0)
                changed = source.replace(before, after, 1)
                decode(changed, '<')
                with self.assertRaises(ValueError):
                    convert_hearths(changed)

    def test_whole_camps_remain_rejected_and_barrel_fragments_are_unchanged(self):
        sources = self.sources()
        for member, expected in zip(MEMBERS, barrels.EXPECTED, strict=True):
            data = sources[member]
            with self.subTest(member=member):
                self.assertEqual(convert_barrels(data), [
                    {'pos': list(pos), 'state': {'id': 'minecraft:barrel', 'properties': {
                        'facing': facing, 'open': 'false'}}, 'nbt': {'id': 'minecraft:barrel', 'Items': []}}
                    for pos, facing in expected])
                with self.assertRaises(ValueError):
                    convert(data, 'dead')


if __name__ == '__main__':
    unittest.main()
