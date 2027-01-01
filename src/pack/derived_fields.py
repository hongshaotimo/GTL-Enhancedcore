"""Omit only authoring fields with an independently pinned runtime representation."""
import hashlib

MODELS = 'assets/gtl_enhancedcore/models/formed/'
PACKAGE = 'com/gtl/enhancedcore/'
# Authoring file, animation manifest and the actual runtime contract are a reviewed set.
FIELDS = (
    ('mineral_liberation_flotation_complex',
     'df115ffa56970367747745178d6b24bbbe13708d030dabf0fee9587154146042',
     '613431686cb2f01f37e6ce24fd86194b422f7afa6949bb090fba3669d6395480',
     'mineral_liberation_flotation_complex.compact.gz',
     'c5ea8a9b659bfc64bd61eb07437050fe78a1638b13a277231ef854c36a5ca1af',
     'common/mlf/Mlf1Site$Shape.class', b'.compact.gz', 'client/renderer/Mlf1Mesh.class'),
    ('void_constrained_mining_field',
     '9abcadbf5fbdf855f4c46d34eb81df3278103ddf80041d2404f95966ffee46ce',
     '2f32cc2cc3c0404b731a7046984310e737df1221c83a8f2f7ea99cd9e75b8cf8',
     'vcm1.banks.gz',
     'a37b4e1761098dde9c3f3f919105e607b0ebc76b296c30f7d23805686cb206c9',
     'common/vcm/Vcm1Site$Shape.class', b'vcm1.banks.gz', 'client/renderer/Vcm1Mesh.class'),
)


def authoring_fields(jar, overlay=None, *, authored=None):
    """An earlier release or a modified model must keep its source field intact."""
    overlay = overlay or {}
    for name, source, timeline, runtime, packed, site, marker, renderer in FIELDS:
        parent = MODELS + name
        field = parent + '.field.gz'
        inputs = {parent + '.timeline.json': timeline, MODELS + runtime: packed}
        if authored is None:
            inputs[field] = source
        elif hashlib.sha256((authored / field).read_bytes()).hexdigest() != source:
            continue
        if not all(k in jar.NameToInfo and hashlib.sha256(jar.read(k)).hexdigest() == v
                   for k, v in inputs.items()):
            continue
        if not all(PACKAGE + k in jar.NameToInfo for k in (site, renderer)):
            continue
        state = overlay.get(PACKAGE + site) or jar.read(PACKAGE + site)
        loader = overlay.get(PACKAGE + renderer) or jar.read(PACKAGE + renderer)
        if marker in state and b'.field.gz' not in state and marker in loader:
            yield field
