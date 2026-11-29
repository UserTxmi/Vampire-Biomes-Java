from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import ROOT, make_bedrock

TOOL = ROOT / 'tools/world/audit_dependencies.py'
SOURCE = 'Synthetic BP/structures/bg_vb/'
REPORT = '''{
  "decoded": 8,
  "families": {
    "dead/bones": {
      "custom_blocks": {},
      "decoded": 1,
      "total": 1,
      "undecodable": 0,
      "undecodable_reasons": {}
    },
    "profane/black_roots": {
      "custom_blocks": {
        "bg_vampirebiome:profane_leaves": 2,
        "bg_vampirebiome:scary_profane_leaves": 1
      },
      "decoded": 2,
      "total": 4,
      "undecodable": 2,
      "undecodable_reasons": {
        "truncated NBT": 1,
        "unsupported Bedrock NBT tag 6": 1
      }
    },
    "profane/float_fixtures": {
      "custom_blocks": {
        "bg_vampirebiome:profane_leaves": 2
      },
      "decoded": 2,
      "total": 4,
      "undecodable": 2,
      "undecodable_reasons": {
        "invalid NBT list length": 1,
        "truncated NBT": 1
      }
    },
    "profane/long_fixtures": {
      "custom_blocks": {
        "bg_vampirebiome:profane_leaves": 2
      },
      "decoded": 2,
      "total": 4,
      "undecodable": 2,
      "undecodable_reasons": {
        "invalid NBT list length": 1,
        "truncated NBT": 1
      }
    },
    "profane/ruins": {
      "custom_blocks": {
        "bg_vampirebiome:profane_leaves": 1,
        "bg_vampirebiome:scary_profane_leaves": 1
      },
      "decoded": 1,
      "total": 1,
      "undecodable": 0,
      "undecodable_reasons": {}
    }
  },
  "total": 14,
  "undecodable": 6,
  "undecodable_reasons": {
    "invalid NBT list length": 2,
    "truncated NBT": 3,
    "unsupported Bedrock NBT tag 6": 1
  }
}
'''


class AuditDependencies(unittest.TestCase):
    def test_mixed_archive_reports_dependencies_and_failures_without_writes(self):
        roots = make_bedrock((3, 1, 1), [0, 0, 1], [-1, 2, -1], [
            ('bg_vampirebiome:profane_leaves', {}),
            ('minecraft:blackstone', {}),
            ('bg_vampirebiome:scary_profane_leaves', {}),
            ('bg_vampirebiome:unused', {}),
        ], entities=[1], positions=['0'])
        leaves = make_bedrock((1, 1, 1), [0], [-1], [('bg_vampirebiome:profane_leaves', {})])
        bones = make_bedrock((1, 1, 1), [0], [-1], [('minecraft:bone_block', {})])
        # Tag 6 is a well-formed TAG_Double; it remains unsupported by the audit.
        shorts = roots[:3] + b'\x02\x05\x00short\x00\x80' + roots[3:]
        unsupported = roots[:3] + b'\x06\x06\x00double' + struct.pack('<d', 1.25) + roots[3:]
        scalar = b'\x05\x08\x00positive' + struct.pack('<f', 1.25)
        scalar += b'\x05\x08\x00negative' + struct.pack('<f', -2.75)
        floats = b'\x09\x06\x00floats\x05' + struct.pack('<i2f', 2, 1.25, -2.75)
        family = SOURCE + 'profane/float_fixtures/'
        min_long, max_long = -(2**63), 2**63 - 1
        long_scalar = b'\x04\x03\0min' + struct.pack('<q', min_long)
        longs = b'\x09\x05\0longs\x04' + struct.pack('<i2q', 2, min_long, max_long)
        long_family = SOURCE + 'profane/long_fixtures/'
        entries = [
            (long_family + 'scalar.mcstructure', leaves[:3] + long_scalar + leaves[3:]),
            (long_family + 'list.mcstructure', leaves[:3] + longs + leaves[3:]),
            (long_family + 'truncated_scalar.mcstructure', leaves[:3] + long_scalar[:-1]),
            (long_family + 'truncated_list.mcstructure', leaves[:3] + longs[:-1]),
            (family + 'scalars.mcstructure', leaves[:3] + scalar + leaves[3:]),
            (family + 'list.mcstructure', leaves[:3] + floats + leaves[3:]),
            (family + 'truncated_scalar.mcstructure', leaves[:3] + scalar[:-1]),
            (family + 'truncated_list.mcstructure', leaves[:3] + floats[:-1]),
            (SOURCE + 'profane/ruins/1/rotation_1.mcstructure', shorts),
            (SOURCE + 'profane/black_roots/2/rotation_2.mcstructure', b''),
            (SOURCE + 'profane/black_roots/2/rotation_1.mcstructure', unsupported),
            (SOURCE + 'profane/black_roots/1/rotation_2.mcstructure', leaves),
            (SOURCE + 'profane/black_roots/1/rotation_1.mcstructure', roots),
            (SOURCE + 'dead/bones/1/rotation_1.mcstructure', bones),
            (SOURCE + 'profane/black_roots/note.txt', b'not a template'),
            ('Synthetic RP/structures/bg_vb/dead/bones/unrelated.mcstructure', b''),
        ]
        with tempfile.TemporaryDirectory() as temp:
            work = Path(temp)
            archive = work / 'source.mcaddon'
            sentinel = work / 'existing.nbt'
            sentinel.write_bytes(b'keep this output unchanged')
            for order in (entries, list(reversed(entries))):
                with zipfile.ZipFile(archive, 'w') as source:
                    for name, data in order:
                        source.writestr(name, data)
                before = {path.name: path.read_bytes() for path in work.iterdir()}
                result = subprocess.run([sys.executable, '-B', str(TOOL), str(archive)],
                                        cwd=work, capture_output=True, text=True)
                self.assertEqual(before.keys(), {path.name for path in work.iterdir()})
                self.assertEqual(before, {path.name: path.read_bytes() for path in work.iterdir()})
                self.assertEqual((0, REPORT, ''), (result.returncode, result.stdout, result.stderr))


if __name__ == '__main__':
    unittest.main()
