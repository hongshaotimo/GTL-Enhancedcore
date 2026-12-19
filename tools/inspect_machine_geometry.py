"""Read pattern coordinates; FactoryBlockPattern rows run bottom to top."""
import gzip
from pathlib import Path
import numpy as np
from scipy.ndimage import label, find_objects

ROOT = Path(__file__).resolve().parents[1]
PATTERNS = ROOT / 'src/main/resources/data/gtl_enhancedcore/structures'

def read(path):
    lines = gzip.decompress(path.read_bytes()).decode('ascii').splitlines()
    w, h, d = map(int, lines[0].split())
    return np.frombuffer(''.join(lines[1:]).encode(), dtype='S1').reshape(d, h, w).copy()

if __name__ == '__main__':
    for name in ['large_furnace', 'steam_platform', 'ore_plant', 'zzkzgc', 'qdys']:
        a = read(PATTERNS / (name + '.pattern.gz'))
        print(name, 'ZYX', a.shape)
        for c in np.unique(a):
            if c == b' ': continue
            p = np.argwhere(a == c)
            print(c.decode(), len(p), p.min(0).tolist(), p.max(0).tolist())
        if name != 'qdys':
            for y in range(a.shape[1]):
                print('Y', y)
                print('\n'.join(b''.join(row).decode() for row in a[:, y, :]))
        else:
            for c in [b'N', b'O', b'L', b'M']:
                labs, n = label(a == c)
                boxes = find_objects(labs)
                print('clusters', c, [(int((labs[b] == i + 1).sum()), [(s.start,s.stop) for s in b]) for i,b in enumerate(boxes) if (labs[b] == i + 1).sum() > 10 or c == b'N'][:50])
