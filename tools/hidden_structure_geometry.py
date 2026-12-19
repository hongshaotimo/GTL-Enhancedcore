"""Conservative geometric visibility for ASCII multiblock patterns.

The grid uses resource order ``[z, y, x]`` and uint8 character codes.  A code
belongs to ``opaque_codes`` only when every allowed block for that code is a
full, opaque cube.  Everything else conducts possible sight, including glass,
frames, air, lamps and unknown block models.

``hidden_mask`` returns geometrically hidden *positions*.  It cannot distinguish
air from transparent blocks: callers must intersect its result with their own
eligible solid-block mask.  Preserve controllers and externally used connector
positions.  A caller removing stateful or globally counted predicates must also
adapt those predicates so the remaining structure can still form.  For example::

    remove = hidden_mask(grid, opaque_codes) & np.isin(grid, removable_codes)

Do not repeatedly peel the result.  Evaluate once against the original grid.
This module never reads or modifies production resources.
"""

from __future__ import annotations

from collections.abc import Iterable

import numpy as np
from scipy import ndimage


_NEIGHBORS_26 = np.ones((3, 3, 3), dtype=bool)


def hidden_mask(grid: np.ndarray, opaque_codes: Iterable[int]) -> np.ndarray:
    """Return positions isolated from every possible exterior viewing cell.

    Exterior sight travels through nonopaque cells using 26-connectivity.  A
    one-cell exterior padding provides correct treatment of all six boundaries,
    edges and corners, even when an input axis has length one.  Every position
    touching that sight region in its 26-neighborhood is protected.  Consequently
    a closed wall one block thick survives, and diagonal gaps conservatively
    expose an interior even if a player cannot physically walk through them.

    This is an overestimate of visibility, not a ray tracer.  It intentionally
    keeps blocks visible around bends or through small gaps.  The returned bool
    array has the same shape as ``grid`` and neither input is modified.
    """
    if not isinstance(grid, np.ndarray) or grid.dtype != np.uint8:
        raise TypeError("grid must be a uint8 numpy array")
    if grid.ndim != 3 or any(length == 0 for length in grid.shape):
        raise ValueError("grid must be a nonempty [z, y, x] array")
    codes = list(opaque_codes)
    if any(not isinstance(code, (int, np.integer)) or not 0 <= code <= 255 for code in codes):
        raise ValueError("opaque_codes must contain integer byte values")
    lookup = np.zeros(256, dtype=bool)
    lookup[codes] = True
    opaque = np.pad(lookup[grid], 1, constant_values=False)
    seed = np.zeros_like(opaque)
    seed[0, 0, 0] = True
    exterior = ndimage.binary_propagation(seed, structure=_NEIGHBORS_26, mask=~opaque)
    protected = ndimage.binary_dilation(exterior, structure=_NEIGHBORS_26)
    return ~protected[1:-1, 1:-1, 1:-1]


def _self_test() -> None:
    # 0 = air, 1 = opaque full cube, 2 = glass.
    cube = np.ones((3, 3, 3), dtype=np.uint8)
    original = cube.copy()
    result = hidden_mask(cube, [1])
    assert result.sum() == 1 and result[1, 1, 1], "Only the center of a solid 3-cube is hidden"
    assert np.array_equal(cube, original), "Visibility analysis must not change its input"

    shell = np.ones((7, 7, 7), dtype=np.uint8)
    shell[1:-1, 1:-1, 1:-1] = 0
    assert not (hidden_mask(shell, [1]) & (shell == 1)).any(), "All thin shell blocks face outside"

    interior = shell.copy()
    interior[3, 3, 3] = 1
    assert hidden_mask(interior, [1])[3, 3, 3], "An opaque shell hides an internal solid"
    interior[0, 3, 3] = 2
    assert not hidden_mask(interior, [1]).any(), "A glass window protects all connected internal decor"

    diagonal = shell.copy()
    diagonal[3, 3, 3] = 1
    diagonal[0, 0, 0] = 0
    assert not hidden_mask(diagonal, [1])[3, 3, 3], "Corner contact must conduct possible sight"

    for shape in ((1, 1, 1), (1, 5, 5), (5, 1, 5), (5, 5, 1)):
        assert not hidden_mask(np.ones(shape, dtype=np.uint8), [1]).any(), "Boundary cells stay visible"
    assert not hidden_mask(cube, []).any(), "Without certified occluders no cells are hidden"
    print("hidden_structure_geometry: self-test passed (solid cube, shell, cavity, glass, corner, boundaries)")


if __name__ == "__main__":
    _self_test()
