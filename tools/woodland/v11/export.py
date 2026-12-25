"""Export the same destinations and rotated markers consumed by FileCampus. No game or spreadsheet dependency."""

import argparse
import csv
import re
from pathlib import Path

from districts import PRESET, WORLDGEN
from measure import ROOT, audit, measure, read

DIRECTION = dict(zip(('north', 'east', 'south', 'west', 'up', 'down'), '北东南西上下'))
WING = {'bio': '南 · 生物化工', 'ore': '西 · 矿物冶金', 'steam': '北 · 蒸汽能源', 'labs': '东 · 精密制造'}
STAGE = {'early': '前期', 'mid': '中期', 'late': '后期'}
ORIGIN = {
    'grid': '本体网格',
    'replacement-candidate': '替换网格候选',
    'stock-bytecode': 'GTCEu 字节码',
    'subspace-grid': 'SubSpace 网格',
    'cross-checked-6.9.5': '6.9.5 核心与目标依赖实测核对',
    'historical-only': '历史暂估',
    'runtime-union': '运行时并集',
    'runtime': '运行时',
    'source': '源码',
    'source-checked': '源码核对',
}
COLUMNS = [
    '目标序号',
    '类别',
    '分区',
    '街区',
    '阶段',
    '名称',
    '机器 ID',
    '宿主实例',
    '槽号',
    '正面',
    '顶部',
    '标记 X',
    '标记 Y',
    '标记 Z',
    '相对地表 Y',
    '落点 X',
    '落点 Y',
    '落点 Z',
    '西北角 X',
    '底面 Y',
    '西北角 Z',
    '预留宽 X',
    '预留高 Y',
    '预留深 Z',
    '结构依据',
    '接口依据',
    '升级依据',
    '检索关联或替换 ID',
]


def rows(worldgen=WORLDGEN, runtime=None):
    plan = read(worldgen / f'{PRESET}_layout.json')
    machines = read(worldgen / f'{PRESET}_machines.json')
    survey, proof = measure(runtime)
    status = audit(survey, proof, runtime)
    if not machines['surveyStatus'].startswith(status['registry']):
        raise ValueError('Use the same --runtime survey as the generator')
    config = read(WORLDGEN / 'campus_presets.json')
    y = next(p for p in config['presets'] if p['id'] == PRESET)['terrain']['dimensions']['defaultSurfaceY']
    catalog = {p['id']: p for p in machines['reservations']}

    def title(mid):
        return re.sub('§.', '', survey[mid]['name']).strip()

    def source(mid, field='structureSource'):
        return ORIGIN.get(proof[mid].get(field), '')

    def arrival(p):
        return [p[0], y + 1, p[1]]

    for idx, p in enumerate(plan['plots'], 1):
        host = p['id']
        key = host + '#' + str(p['slotIndex'] + 1)
        area = p['district']
        for point in [p, *p.get('controllerMarkers', [])]:
            mid = point['id']
            attached = point is not p
            if attached:
                slot = point['slot']
                spec = catalog[host]['modules'][slot]
                if spec['id'] != mid or point['host'] != key:
                    raise ValueError(f'Conflicting module in {key} slot {slot}')
                alt = spec['alternatives']
                corner = point['bounds'][:3]
            else:
                alt = catalog[host].get('memberIds', [])
                corner = [p['x'], p['elevation'] + 1, p['z']]
            x, h, z = point['controller']
            yield [
                idx,
                '模块' if attached else '主控',
                WING[area.split('.')[0]],
                area,
                STAGE[p['stage']],
                title(mid),
                mid,
                key,
                point['slot'] + 1 if attached else '',
                DIRECTION[point['frontFacing']],
                DIRECTION[point['upwardsFacing']],
                x,
                h + y,
                z,
                h,
                *arrival(p['forecourt']),
                corner[0],
                corner[1] + y,
                corner[2],
                *point['size'],
                source(mid),
                source(host, 'seatSource'),
                source(mid, 'tierSource'),
                ' | '.join(alt),
            ]
    center = len(plan['plots']) + 1
    x, z, X, Z = plan['aeBounds']
    yield [
        center,
        '中央',
        '中心',
        'AE',
        '',
        '中央传送器',
        '',
        '',
        '',
        '',
        '',
        0,
        y + 1,
        0,
        1,
        *arrival(plan['aeForecourt']),
        x,
        y + 1,
        z,
        X - x + 1,
        '',
        Z - z + 1,
        '',
        '',
        '',
        '',
    ]
    for i, pad in enumerate(plan['workshops'], 1):
        for mid in pad['machineIds']:
            yield [
                center + i,
                '共享',
                '工坊 ' + str(i),
                'workshop.' + str(i),
                STAGE[pad['stage']],
                title(mid),
                mid,
                *([''] * 8),
                *arrival(pad['forecourt']),
                pad['x'],
                y + 1,
                pad['z'],
                pad['width'],
                '',
                pad['depth'],
                source(mid),
                '',
                '',
                '',
            ]


def write(path, records):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('w', encoding='utf-8-sig', newline='') as out:
        writer = csv.writer(out)
        writer.writerow(COLUMNS)
        for record in records:
            if len(record) != len(COLUMNS):
                raise ValueError(f'Malformed record for {record[6]}')
            writer.writerow(
                [
                    "'" + v if isinstance(v, str) and v.lstrip().startswith(('=', '+', '-', '@')) else v
                    for v in record
                ]
            )


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--runtime', type=Path)
    parser.add_argument('--worldgen', type=Path, default=WORLDGEN)
    parser.add_argument('--output', type=Path, default=ROOT / 'build/woodland-v11/positions.csv')
    args = parser.parse_args()
    records = list(rows(args.worldgen, args.runtime))
    write(args.output, records)
    print(f'{len(records)} records, {len(set(r[0] for r in records))} destinations')
