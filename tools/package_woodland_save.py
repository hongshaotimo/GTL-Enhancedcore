"""Package a closed generated woodland world with its actual formation report."""
import argparse
from collections import Counter
from functools import cache
import gzip
import io
import json
from pathlib import Path
import zipfile
import zlib

import nbtlib


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('instance', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--version', required=True)
    args = parser.parse_args()
    root = args.instance.resolve(strict=True)
    world = root/'saves/Natural-Woodland-Machines'
    report = json.loads((root/'woodland-save.json').read_text(encoding='utf-8'))
    sites = report['sites']
    assert len(sites) == len({s['at'] for s in sites})

    @cache
    def entities(cx, cz):
        with (world/'region'/f'r.{cx>>5}.{cz>>5}.mca').open('rb') as f:
            f.seek(4*((cx&31)+32*(cz&31)))
            sector = int.from_bytes(f.read(3), 'big')
            assert sector > 0, (cx, cz)
            f.seek(sector*4096)
            length = int.from_bytes(f.read(4), 'big')
            compression = f.read(1)[0]
            raw = {1: gzip.decompress, 2: zlib.decompress, 3: lambda data: data}[compression](f.read(length-1))
        return {(int(e['x']), int(e['y']), int(e['z'])): str(e['id'])
                for e in nbtlib.File.parse(io.BytesIO(raw))['block_entities']}

    for site in sites:
        xyz = tuple(map(int, site['at'].split(',')))
        assert entities(xyz[0]>>4, xyz[2]>>4).get(xyz) == site['id'], site
    counts = Counter((s['module'], s['formed']) for s in sites)
    main_count = sum(not s['module'] for s in sites)
    module_count = sum(s['module'] for s in sites)
    failed = [s for s in sites if not s['formed']]
    nbt = nbtlib.load(world/'level.dat')
    assert nbt['Data']['confirmedExperimentalSettings'] == 1
    nbt['Data']['LevelName'] = nbtlib.String(f'自然林湖园区 · {args.version} 精修机院')
    nbt['fml']['LoadingModList'][:] = [e for e in nbt['fml']['LoadingModList'] if e['ModId'] != 'enhancedcore_audit']
    buf = io.BytesIO()
    nbt.write(buf)
    assert b'enhancedcore_audit' not in buf.getvalue()
    save_name = f'Natural-Woodland-Machines-{args.version}'
    readme = ['自然林湖园区 · 机器展示',
        f'将 {save_name} 文件夹放入使用 GTL-Enhancedcore {args.version} 的增强版实例 saves 目录。无需安装生成工具。',
        '满机器展示档请分配至少 10GB Java 内存；6GB 的重开检查发生过内存不足。',
        f'实际重开检查：主机成型 {counts[False,True]}/{main_count}，附属模块成型 {counts[True,True]}/{module_count}。',
        '保留 2816×2816 原布局和水平机位；分子操纵者只安装一套兼容的无尽合成模块。',
        '精修矿厂和生态圈庭院，步道与公路灯具一起调整；宇宙之心小平台补落地支撑，伪神之煅炉悬浮 52 格。']
    if failed:
        readme += ['', '尚未成型的机位（机器 ID / XYZ）：']
        readme += [f"{s['id']} / {s['at']}" for s in failed]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.output, 'w', zipfile.ZIP_DEFLATED, compresslevel=3) as archive:
        for path in sorted(world.rglob('*')):
            if path.is_file() and path.name not in {'level.dat', 'session.lock', 'level.dat_old'}:
                archive.write(path, save_name+'/'+path.relative_to(world).as_posix())
        archive.writestr(save_name+'/level.dat', gzip.compress(buf.getvalue(), mtime=0))
        archive.writestr('导入说明.txt', '\n'.join(readme)+'\n')
    with zipfile.ZipFile(args.output) as archive:
        assert archive.testzip() is None
    print(args.output, args.output.stat().st_size, dict(counts))


if __name__ == '__main__':
    main()
