"""Guard pack-only Radium/ModernFix ownership before launch and verify an integrated-server log."""
from pathlib import Path
from zipfile import ZipFile
import argparse
import re

if __package__:
    from .audit_runtime_mixins import Reader
else:
    from audit_runtime_mixins import Reader

# Radium option, ModernFix option, simple mixin name, shared method selector.
PAIR = (
    ('world.temperature_cache', 'perf.remove_biome_temperature_cache',
     'BiomeMixin', 'm_47505_(Lnet/minecraft/core/BlockPos;)F'),
    ('world.chunk_tickets', 'bugfix.paper_chunk_patches',
     'SortedArraySetMixin', 'removeIf(Ljava/util/function/Predicate;)Z'),
)


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def options(raw):
    result = {}
    for line in raw.splitlines():
        line = line.strip()
        if not line or line.startswith(('#', '!')):
            continue
        match = re.fullmatch(r'(mixin\.[\w.]+)(?:\s*[=:]\s*|\s+)(true|false)', line, re.IGNORECASE)
        require(match, 'Unrecognized property; review manually: ' + line)
        key, value = match.groups()
        require(key not in result, 'Duplicate override: ' + key)
        result[key] = value.lower() == 'true'
    return result


def enabled(overrides, key):
    parts = ('mixin.' + key).split('.')
    return all(overrides.get('.'.join(parts[:n]), True) for n in range(2, len(parts) + 1))


def load_class(archive, owner, option, simple, single):
    prefix = owner + option.replace('.', '/') + '/'
    expected = prefix + simple + '.class'
    if single:
        entries = [p for p in archive.namelist() if p.startswith(prefix)
                   and p.endswith('.class') and not p.endswith('/package-info.class')]
        require(entries == [expected], 'New Radium classes share ' + option + '; reevaluate before disabling')
    reader = Reader(archive.read(expected))
    targets = [row['value'] for row in reader.ann if row['@'] == 'Mixin']
    require(len(targets) == 1 and len(targets[0]) == 1, 'Review targets in ' + expected)
    methods = {name + desc for _, name, desc, ann in reader.methods
               if name != '<init>' and not any(a['@'] == 'Shadow' for a in ann)}
    return targets[0][0], methods


def verify(mods, config, log=None):
    def single(glob):
        found = list(mods.glob(glob))
        require(len(found) == 1, 'Need one provider of ' + glob)
        return found[0]
    radium = options((config / 'lithium.properties').read_text(encoding='utf8'))
    mf = config / 'modernfix-mixins.properties'
    modern = options(mf.read_text(encoding='utf8')) if mf.is_file() else {}
    require(enabled(radium, 'util.block_tracking'), 'Do not remove Radium section tracking')
    with ZipFile(single('radium-*.jar')) as r, ZipFile(single('modernfix-*.jar')) as m:
        defaults = options(r.read('assets/lithium/lithium-mixin-config-default.properties').decode('utf8'))
        for a, b, simple, signature in PAIR:
            require(defaults.get('mixin.' + a) is True and radium.get('mixin.' + a) is False,
                    'Review Radium default or missing explicit override: ' + a)
            require(enabled(modern, b), 'ModernFix implementation disabled: ' + b)
            rt, rm = load_class(r, 'me/jellysquid/mods/lithium/mixin/', a, simple, True)
            mt, mm = load_class(m, 'org/embeddedt/modernfix/common/mixin/', b, simple, False)
            require(rt == mt and rm == {signature} and signature in mm,
                    'Changed upstream ownership: ' + signature)
            print(f'{rt} {signature} -> ModernFix ({b})')
    if log:
        lines = log.read_text(encoding='utf8', errors='replace').splitlines()
        require(any('[Server thread/' in s for s in lines), 'No integrated/dedicated server evidence')
        for a, b, simple, signature in PAIR:
            require(not any('overwrite conflict' in s.lower() and
                            (a in s or b in s or signature.partition('(')[0] in s) for s in lines),
                    'Runtime overwrite conflict still present: ' + signature)
            require(not any('disabl' in s.lower() and b in s for s in lines),
                    'ModernFix owner disabled at runtime: ' + b)
        print('No duplicate overwrite for the two selected hooks in ' + str(log))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mods', type=Path, required=True)
    parser.add_argument('--config', type=Path, required=True)
    parser.add_argument('--log', type=Path, help='Pass the actual server-started Forge log for runtime review')
    args = parser.parse_args()
    verify(args.mods, args.config, args.log)
