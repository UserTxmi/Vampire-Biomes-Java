from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile

from test_structures import ROOT, make_bedrock

TOOL = ROOT / 'tools/world/audit_dependencies.py'
SOURCE = 'Synthetic BP/structures/bg_vb/'
REPORT = '''{
  "decoded": 3,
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
        "unsupported Bedrock NBT tag 2": 1
      }
    },
    "profane/ruins": {
      "custom_blocks": {},
      "decoded": 0,
      "total": 1,
      "undecodable": 1,
      "undecodable_reasons": {
        "unsupported Bedrock NBT tag 2": 1
      }
    }
  },
  "total": 6,
  "undecodable": 3,
  "undecodable_reasons": {
    "truncated NBT": 1,
    "unsupported Bedrock NBT tag 2": 2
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
        # Insert a valid TAG_Short at the start of the root compound.
        unsupported = roots[:3] + b'\x02\x05\x00short\x00\x00' + roots[3:]
        entries = [
            (SOURCE + 'profane/ruins/1/rotation_1.mcstructure', unsupported),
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
