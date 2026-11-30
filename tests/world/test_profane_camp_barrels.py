"""Reusable barrel fragments only; no whole camp may be emitted by this slice."""
from itertools import product
import struct
import unittest

import test_profane_camp_spawners as spawners
from test_profane_camp_spawners import MEMBERS, decode, name_tag
from test_structures import BedrockNBT
from tools.world.convert_structures import convert

SOURCE_STATES = {'north': 2, 'south': 3, 'west': 4, 'east': 5}
EXPECTED = [(), (), (), (),
            (((1, 1, 1), 'east'),), (((1, 1, 5), 'north'),),
            (((5, 1, 5), 'west'),), (((5, 1, 1), 'south'),),
            (((3, 1, 5), 'north'), ((4, 1, 5), 'north')),
            (((5, 1, 2), 'west'), ((5, 1, 3), 'west')),
            (((2, 1, 1), 'south'), ((3, 1, 1), 'south')),
            (((1, 1, 3), 'east'), ((1, 1, 4), 'east'))]


def barrel_converter():
    # Import inside the test so a missing implementation does not hide the source/preservation checks.
    from tools.world.camp_block_entities import convert_barrels
    return convert_barrels


class ProfaneCampBarrels(unittest.TestCase):
    def sources(self):
        return spawners.ProfaneCampSpawners().source_members()

    def test_source_barrel_inventory_states_and_coordinates(self):
        sources = self.sources()
        for member, expected in zip(MEMBERS, EXPECTED, strict=True):
            with self.subTest(member=member):
                root = decode(sources[member], '<')
                structure = root['structure'][1]
                palette = structure['palette'][1]['default'][1]
                layers = structure['block_indices'][1]
                primary, secondary = (layer[1] for layer in layers)
                positions = palette['block_position_data'][1]
                blocks = palette['block_palette'][1]
                cells = list(product(*(range(n) for _, n in root['size'][1])))
                origin = [value for _, value in root['structure_world_origin'][1]]
                barrel_cells = [i for i, (_, index) in enumerate(primary)
                                if index >= 0 and blocks[index][1]['name'] == (8, 'minecraft:barrel')]
                barrel_metadata = {int(i) for i, (_, wrapper) in positions.items()
                                   if wrapper.get('block_entity_data', (0, {}))[1].get('id') == (8, 'Barrel')}
                self.assertEqual(set(barrel_cells), barrel_metadata)
                self.assertEqual([cells[i] for i in barrel_cells], [pos for pos, _ in expected])
                for i, (pos, facing) in zip(barrel_cells, expected, strict=True):
                    self.assertEqual(secondary[i], (3, -1))
                    self.assertEqual(blocks[primary[i][1]][1]['states'], (10, {
                        'facing_direction': (3, SOURCE_STATES[facing]), 'open_bit': (1, 0)}))
                    self.assertEqual(positions[str(i)], (10, {'block_entity_data': (10, {
                        'id': (8, 'Barrel'), 'Findable': (1, 0), 'isMovable': (1, 1), 'Items': (9, []),
                        **{axis: (3, start + local) for axis, start, local in zip('xyz', origin, pos, strict=True)},
                    })}))

    def test_converts_only_present_barrels_to_local_native_fragments(self):
        sources = self.sources()
        convert_barrels = barrel_converter()
        for member, expected in zip(MEMBERS, EXPECTED, strict=True):
            with self.subTest(member=member):
                self.assertEqual(convert_barrels(sources[member]), [
                    {'pos': list(pos),
                     'state': {'id': 'minecraft:barrel', 'properties': {'facing': facing, 'open': 'false'}},
                     'nbt': {'id': 'minecraft:barrel', 'Items': []}}
                    for pos, facing in expected])

    def test_rejects_unsupported_barrel_data_instead_of_inventing_items_or_state(self):
        source = self.sources()[MEMBERS[4]]  # Design 2 rotation 1 has exactly one barrel.
        findable = name_tag(1, 'Findable') + b'\0'
        items = name_tag(9, 'Items') + b'\0\0\0\0\0'
        coordinates = b''.join(name_tag(3, axis) + struct.pack('<i', n)
                               for axis, n in zip('xyz', (-550, -60, -229), strict=True))
        facing_open = name_tag(3, 'facing_direction') + struct.pack('<i', 5) + name_tag(1, 'open_bit') + b'\0'
        for token in (findable, items, coordinates, facing_open):
            self.assertEqual(source.count(token), 1, token)
        movable = name_tag(1, 'isMovable') + b'\x01' + coordinates
        self.assertEqual(source.count(movable), 1)
        cases = {
            'unknown metadata': source.replace(findable, findable + name_tag(1, 'Unsupported') + b'\0'),
            'nonempty inventory': source.replace(items, name_tag(9, 'Items') + b'\x0a\x01\0\0\0\0'),
            'missing inventory': source.replace(items, b''),
            'Findable true': source.replace(findable, name_tag(1, 'Findable') + b'\x01'),
            'Findable int instead of byte': source.replace(findable, name_tag(3, 'Findable') + b'\0\0\0\0'),
            'wrong coordinate': source.replace(coordinates, coordinates.replace(struct.pack('<i', -550),
                                                                                  struct.pack('<i', -549))),
            'isMovable false': source.replace(movable, name_tag(1, 'isMovable') + b'\0' + coordinates),
            'unsupported orientation': source.replace(facing_open, facing_open[:len(name_tag(3, 'facing_direction'))]
                                                     + struct.pack('<i', 6) + name_tag(1, 'open_bit') + b'\0'),
        }
        convert_barrels = barrel_converter()
        for label, malformed in cases.items():
            with self.subTest(case=label):
                self.assertNotEqual(source, malformed)
                BedrockNBT(malformed).root()  # Keep rejection about the barrel contract, not a broken NBT stream.
                with self.assertRaises(ValueError):
                    convert_barrels(malformed)

    def test_strict_converter_does_not_accept_incomplete_camps(self):
        for member, data in self.sources().items():
            with self.subTest(member=member), self.assertRaises(ValueError):
                convert(data, 'dead')


if __name__ == '__main__':
    unittest.main()
