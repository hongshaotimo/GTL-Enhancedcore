"""Regenerate the atlas from this checkout: python tools/generate_builder_forms.py (JDK 17+, Pillow)."""
import math
from pathlib import Path
import subprocess

from PIL import Image, ImageColor, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
WORK = ROOT / '_work/builder-gallery-20261209'
MOTION = ROOT / 'src/main/java/com/gtl/enhancedcore/common/builder/BuilderMotion.java'
ATLAS = ROOT / 'src/main/resources/assets/gtl_enhancedcore/textures/gui/builder_forms.png'
# Yaw, elevation, actual slot count, colors indexed by seed.w (not by screen region).
VIEWS = {
    'RUNE': (0, 78, 124, '9de8de e8bf82'),
    'LATTICE': (12, 13, 168, 'c4d5fa 9e92bd 78bfca'),
    'TOWER': (67, 15, 148, 'f2ca89 8e99ab aae0ce'),
    'CLOUD': (9, 61, 160, '91dcea aa9acb e9cf9d'),
    'ALTAR': (0, 53, 172, 'ecc78c 969ea8 c7e3b6'),
    'GATE': (7, 12, 118, 'aed8f6 cba477'),
    'HEXAGRAM': (0, 87, 144, 'f1d396 9cbacb'),
    'ASTROLABE': (56, 19, 152, 'afdeec f0c889 ae9fc5'),
    'LOTUS': (0, 70, 196, 'e6b6cd 9fb3df '*3),
    'ECLIPSE': (0, 5, 176, 'f0cc88 c6a29a 949ebf'),
    'MANDALA': (0, 83, 206, 'a9dcd4 b79bc8 edcc9d'),
    'KNOT': (0, 5, 88, 'b4d9e8'),
}


def seeds():
    # Only dependency types are stubbed. All slot positions and group assignments come from Field.
    sources = {
        'Mth': 'package net.minecraft.util; public class Mth { public static double clamp(double x,double a,double b){return Math.max(a,Math.min(b,x));} }',
        'Vector4f': 'package org.joml; public class Vector4f { public float x,y,z,w; public void set(float a,float b,float c,float d){x=a;y=b;z=c;w=d;} }',
        'SeedGallery': '''import com.gtl.enhancedcore.common.builder.BuilderMotion.*;
import org.joml.Vector4f;
public class SeedGallery {
    public static void main(String[] args) {
        for (Form f : Form.values()) {
            String[] spec = args[f.ordinal()].split(":");
            if (!f.name().equals(spec[0])) throw new AssertionError("Form order changed: " + f);
            int n = Integer.parseInt(spec[1]);
            Field field = new Field(f,n,0,0,0); Vector4f p = new Vector4f();
            for (int i=0;i<n;i++) {
                field.seed(i,p); System.out.println(f+" "+p.x+" "+p.y+" "+p.z+" "+(int)p.w);
            }
        }
    }
}''',
    }
    WORK.mkdir(exist_ok=True, parents=True)
    for name, text in sources.items():
        (WORK / (name + '.java')).write_text(text, encoding='utf-8')
    subprocess.run(['javac', '-proc:none', '-cp', str(WORK), '-d', str(WORK), str(MOTION),
                    *(name+'.java' for name in sources)], cwd=WORK, check=True)
    rows = subprocess.check_output(['java', '-cp', str(WORK), 'SeedGallery',
                                    *(f'{f}:{v[2]}' for f, v in VIEWS.items())], text=True)
    result = {f: [] for f in VIEWS}
    for row in rows.splitlines():
        f, x, y, z, group = row.split()
        result[f].append((float(x), float(y), float(z), int(group)))
    return result


def tile(points, yaw, elevation, palette):
    colors = [ImageColor.getrgb('#'+c) for c in palette.split()]
    a, b = map(math.radians, (yaw, elevation))
    ca, sa, cb, sb = math.cos(a), math.sin(a), math.cos(b), math.sin(b)

    def project(x, y, z):
        h = x*sa + z*ca
        return x*ca-z*sa, h*sb-y*cb, h*cb+y*sb

    # Draw the three visible cube faces, back to front. Box filtering keeps empty gaps transparent.
    pts = sorted([(*project(x, y, z), g) for x, y, z, g in points], key=lambda p: p[2])
    xs, ys, ds, _ = zip(*pts)
    far, depth_range = min(ds), max(1e-6, max(ds)-min(ds))
    cx, cy = (min(xs)+max(xs))/2, (min(ys)+max(ys))/2
    scale = min(58/(max(xs)-min(xs)), 42/(max(ys)-min(ys)))
    half = max(.41*scale, 1.04)  # a subpixel cube otherwise vanishes at GUI scale
    corners = [project(x*half, y*half, z*half)[:2] for x in (-1,1) for y in (-1,1) for z in (-1,1)]
    aa = 8
    img = Image.new('RGBA', (64*aa, 48*aa)); draw = ImageDraw.Draw(img)
    for x, y, depth, group in pts:
        px, py = 32+(x-cx)*scale, 24+(y-cy)*scale
        verts = [((px+u)*aa, (py+v)*aa) for u, v in corners]
        near = (depth-far)/depth_range
        for face, light in [((4,5,7,6), .72), ((1,5,7,3), .89), ((2,3,7,6), 1.0)]:
            rgb = tuple(round(c*light*(.84+.16*near)) for c in colors[group])
            draw.polygon([verts[i] for i in face], fill=(*rgb, round(205+50*near)))
    return img.resize((64, 48), Image.Resampling.BOX)


if __name__ == '__main__':
    data = seeds()
    atlas = Image.new('RGBA', (192, 192))
    for i, (f, (yaw, pitch, count, colors)) in enumerate(VIEWS.items()):
        assert len(data[f]) == count
        atlas.paste(tile(data[f], yaw, pitch, colors), (64*(i%3), 48*(i//3)))
    ATLAS.parent.mkdir(exist_ok=True, parents=True)
    atlas.save(ATLAS)
    preview = Image.new('RGB', atlas.size, '#233140'); preview.paste(atlas, mask=atlas.getchannel('A'))
    preview.resize((96, 96), Image.Resampling.NEAREST).save(WORK / 'preview-32x24.png')
