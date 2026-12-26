"""In-game cameras, expressed relative to the surface of the campus."""

from pathlib import Path

WORLDGEN = Path(__file__).resolve().parents[3] / 'src/main/resources/data/gtl_enhancedcore/worldgen'
PRESET = 'natural_woodland_v13'
# Spectator feet, look direction target and day time. Both Y coordinates
# are relative to the top paving block. Keep the eye height adjustment in-game.
VIEWS = {
    'plaza': ((89, 73, -77), (-21, -10, 39), 4200),
    'gate': ((9, 2, 48), (-3, 11, 98), 4200),
    'walkway': ((-5, 15, 91), (7, 14.7, 132), 4200),
    'boulevard': ((5, 2, 147), (0, -1, 265), 4200),
    'park': ((-365, 28, 378), (-325, 1, 305), 4200),
    'workshop': ((211, 10, -61), (295, 4, -59), 4200),
    'lake': ((252, 1, -54), (288, 3, -62), 4200),
    'willow': ((-279, 7, 83), (-308, 3, 59), 4200),
    'assembler': ((1211, 13, 316), (1255, 17, 396), 4200),
    'turbid': ((922, 6, 2311), (938, 8, 2346), 4200),
    'nano': ((470, 32, 1174), (522, 73, 1300), 4200),
    'etchdreamer': ((1737, 45, 2263), (1895, 109, 2223), 4200),
    'bridge': ((2161, 22, 111), (2331, 3, 111), 4200),
    'dusk': ((2326, 11, 136), (2374, 4, 95), 12800),
    'evening': ((14, 11, 37), (-7, 2, 94), 13200),
}
