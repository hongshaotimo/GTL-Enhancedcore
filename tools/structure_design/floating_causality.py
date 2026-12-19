"""Compact upright Taiji assembly with a continuous chassis and no ground support.

U/V are world X/Y in the reference orientation; N is frontward depth (world Z).
The effect generator imports this frame so the field cannot tilt away from the hull.
"""
import math
import numpy as np
from scipy.ndimage import label
from generate import blank, box, panel
from megastructure_revision import beam

CX, CY, CZ = 90, 90, 36
SIZE = (181, 181, 81)
FACE_RADIUS = 60
EYE_OFFSET = 30
CORE_DEPTH = 17
CONTROLLER = (90, 17, 48)


def local_point(u, v, n=0):
    return np.array([u, v, n], dtype=float)


def point(u, v, n=0):
    return local_point(u, v, n) + [CX, CY, CZ]


def stroke(a, p, q, radius, material):
    beam(a, point(*p), point(*q), radius, material)


def polar(radius, theta, n=0):
    return (radius * math.cos(theta), radius * math.sin(theta), n)


def phase(u, v):
    white = u >= 0
    if u*u + (v-EYE_OFFSET)**2 < EYE_OFFSET**2:
        white = True
    if u*u + (v+EYE_OFFSET)**2 < EYE_OFFSET**2:
        white = False
    return white


def boundary(v):
    return -math.copysign(math.sqrt(max(0, EYE_OFFSET**2 - (abs(v)-EYE_OFFSET)**2)), v)


def build():
    a = blank(*SIZE)
    v, u = np.ogrid[-CY:SIZE[1]-CY, -CX:SIZE[0]-CX]
    r = np.hypot(u, v)
    white = ((u >= 0) | (u*u + (v-EYE_OFFSET)**2 < EYE_OFFSET**2))
    white &= ~(u*u + (v+EYE_OFFSET)**2 < EYE_OFFSET**2)
    split = -np.sign(v) * np.sqrt(np.maximum(0, EYE_OFFSET**2 - (np.abs(v)-EYE_OFFSET)**2))
    face = (r <= FACE_RADIUS) & (r >= 14) & (np.abs(u-split) >= 3)
    eye_distance = np.hypot(u, v-np.where(white, EYE_OFFSET, -EYE_OFFSET))
    terrace = 4 + np.clip(((48-eye_distance)//9), 0, 4)

    # A deep chamfered bearing carries the two shells. Material transitions
    # occur at real seams and coil trenches instead of scattered decoration.
    for n in range(-12, 13):
        chamfer = max(0, abs(n)-7)
        mask = (r >= 65+chamfer*.4) & (r <= 79-chamfer*.6)
        a[CZ+n][mask] = 'H'
        a[CZ+n][mask & (r < 67)] = 'F'
        if -5 <= n <= 1:
            a[CZ+n][mask & (r >= 76)] = 'J'
        if n in [-9, 9]:
            a[CZ+n][mask & (r >= 69) & (r <= 75)] = 'K'
    for n in range(-9, 10):
        skin = face & (n <= terrace)
        a[CZ+n][skin] = 'H' if n < -3 else 'K'
        if n >= -3:
            a[CZ+n][skin & white] = 'W'
        groove = skin & (n == terrace) & (eye_distance > 21)
        groove &= (eye_distance.astype(int) % 12 == 0)
        a[CZ+n][groove] = 'H'

    # Rear chassis and twelve broad double-rooted couplings. No automatic
    # nearest-neighbor repair: each joint is part of the authored geometry.
    for n in range(-19, -11):
        mask = (r >= 20) & (r <= 54) & ((r <= 26) | (r >= 48))
        a[CZ+n][mask] = 'F' if n == -16 else 'H'
    for t in np.linspace(0, math.tau, 12, endpoint=False):
        stroke(a, polar(23, t, -15), polar(69, t, -5), 3, 'H')
        stroke(a, polar(28, t, -19), polar(54, t, -12), 1, 'J')
        for radial in [29, 38, 47, 57]:
            p = np.asarray(polar(radial, t, -13))
            tangent = np.array([-math.sin(t), math.cos(t), 0])
            stroke(a, p-tangent*4, p+tangent*4, 1, 'F')

    # Raised iris housings, eight vanes and a recessed opposite-color eye.
    for side in [-1, 1]:
        er = np.hypot(u, v-side*EYE_OFFSET)
        skin_material = 'W' if side > 0 else 'K'
        pupil_material = 'K' if side > 0 else 'W'
        for n in range(-9, 18):
            radius = 19-max(0, n-5)*.35
            disk = er <= radius
            a[CZ+n][disk] = skin_material if n >= 0 else 'H'
            a[CZ+n][disk & (er <= 11)] = 'H'
            if n <= 7:
                a[CZ+n][er <= 7] = pupil_material
                a[CZ+n][er <= 3] = 'S'
            elif n <= 11:
                a[CZ+n][er <= 7] = ' '
            else:
                a[CZ+n][er <= 10] = ' '
            if n in [10, 11]:
                a[CZ+n][(er >= 8) & (er <= 11)] = 'J'
        for t in np.linspace(0, math.tau, 8, endpoint=False):
            stroke(a, (12*math.cos(t), side*EYE_OFFSET+12*math.sin(t), 17),
                   (19*math.cos(t+.16), side*EYE_OFFSET+19*math.sin(t+.16), 7), 1, 'H')

    # The S-channel edge rails provide physical plumbing for the energy flow.
    for side in [-1, 1]:
        path = []
        for vv in np.linspace(-58, 58, 400):
            uu = boundary(vv)+side*4
            path.append(None if math.hypot(uu, vv) < 16 else (uu, vv, 4))
        for p, q in zip(path, path[1:]):
            if p is not None and q is not None:
                stroke(a, p, q, 1, 'H')

    # Thirty-two face sectors, with identical small parts opposite one another.
    for index, t in enumerate(np.linspace(0, math.tau, 32, endpoint=False)):
        radial = np.array([math.cos(t), math.sin(t), 0])
        tangent = np.array([-math.sin(t), math.cos(t), 0])
        for offset in [-2, 2]:
            p = radial*71 + tangent*offset + [0, 0, 12]
            stroke(a, p, p+radial*4, 0, 'L')
        for depth in [-6, -3, 0, 3, 6]:
            p = radial*79 + [0, 0, depth]
            stroke(a, p-tangent*2, p+tangent*2, 0, 'H')
        if index % 4 == 2:
            for rr in range(65, 88):
                width = max(1, 5-abs(rr-74)//4)
                p = radial*rr + [0, 0, 5-max(0, rr-76)*.5]
                stroke(a, p-tangent*width, p+tangent*width, 2, 'H')
                if 69 <= rr <= 83:
                    stroke(a, p+[0, 0, 3], p+[0, 0, 3], 1, 'F')

    # Matched heat-exchanger banks follow the fish curves. Feed and return
    # pipes and all fins are seated into the shells, not free-floating boxes.
    for sign in [-1, 1]:
        for uu, vv in [(37, 5), (41, 26), (20, 47)]:
            mat = 'W' if phase(sign*uu, sign*vv) else 'K'
            for j in [-6, -3, 0, 3, 6]:
                for k in range(-4, 5):
                    stroke(a, (sign*(uu+k), sign*(vv+j), 3),
                           (sign*(uu+k), sign*(vv+j), 6+(k+4)//2), 0, mat)
            for lateral in [-5, 5]:
                stroke(a, (sign*(uu+lateral), sign*(vv-7), 5),
                       (sign*(uu+lateral), sign*(vv+7), 7), 1, 'H')
            stroke(a, (sign*(uu-5), sign*(vv-7), 5),
                   (sign*(uu+5), sign*(vv-7), 5), 1, 'J')

    # Four swept rear manifolds join both the chassis and outer bearing.
    for t in [math.pi/4+k*math.pi/2 for k in range(4)]:
        path = [polar(31+43*s, t+.18*math.sin(math.pi*s), -16-13*math.sin(math.pi*s))
                for s in np.linspace(0, 1, 70)]
        for p, q in zip(path, path[1:]):
            stroke(a, p, q, 3, 'H')
        for i in [15, 25, 35, 45, 55]:
            p = np.asarray(path[i])
            stroke(a, p+[0, 0, -2], p+[0, 0, 5], 1, 'J')
        stroke(a, polar(31, t, -16), polar(32, t, -9), 3, 'H')
        stroke(a, polar(74, t, -16), polar(74, t, -8), 3, 'H')

    # Quantize one half and rotate it exactly, so voxel rounding cannot leave
    # mismatched fins. Only the fish armor swaps black and white materials.
    counterpart = a[:, ::-1, ::-1].copy()
    white_blocks, black_blocks = counterpart == b'W', counterpart == b'K'
    fish = r <= FACE_RADIUS+1
    counterpart[:, fish] = np.where(white_blocks[:, fish], b'K',
                                   np.where(black_blocks[:, fish], b'W', counterpart[:, fish]))
    lower = (v < 0) | ((v == 0) & (u < 0))
    a[:, lower] = counterpart[:, lower]

    # The interface is flush with the front bearing and backed by the chassis.
    x, y, z = CONTROLLER
    box(a, x-6, x+6, y-4, y+4, CZ-4, z, 'H')
    panel(a, x, y, z, shell='H', size=5)
    assert label(a != b' ')[1] == 1, 'Every physical assembly must have a designed joint'
    return a
