"""Export authored campus machine positions without opening or changing a world."""
from __future__ import annotations

import argparse
from collections import Counter
from datetime import date
import gzip
import hashlib
import json
from pathlib import Path
import re
import zipfile

ROOT = Path(__file__).resolve().parents[1]
WORLDGEN = ROOT / 'src/main/resources/data/gtl_enhancedcore/worldgen'
LANG = ROOT / 'src/main/resources/assets/gtl_enhancedcore/lang/zh_cn.json'
TIERS = ('ULV', 'LV', 'MV', 'HV', 'EV', 'IV', 'LuV', 'ZPM', 'UV',
         'UHV', 'UEV', 'UIV', 'UXV', 'OpV', 'MAX')
FROZEN = (
    ('CAMPUS_WOODLAND', '自然林湖园区', 'PlannedCampus', True),
    ('CAMPUS', '巨构工业园·初版', 'LegacyPlannedCampus', False),
    ('CAMPUS_PARK', '巨构工业园·园林版', 'ParkPlannedCampus', False),
    ('CAMPUS_COMPACT', '巨构工业园·紧凑版', 'CompactPlannedCampus', False),
    ('CAMPUS_DENSE', '林水园区（4.5.3）', 'DensePlannedCampus', False),
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path)
    parser.add_argument('--receipt', type=Path)
    parser.add_argument('--as-of', default=date.today().isoformat(), help='Inventory date, YYYY-MM-DD')
    args = parser.parse_args()
    version = re.search(r'^modVersion=(.+)$', (ROOT / 'gradle.properties').read_text(), re.M)[1].strip()
    output = args.output or ROOT / '导出' / f'预制维度多方块机器清单-{version}'
    sources = {}

    def read(path):
        data = path.read_bytes()
        sources[path.relative_to(ROOT).as_posix()] = hashlib.sha256(data).hexdigest()
        return json.loads(gzip.decompress(data) if path.suffix == '.gz' else data)

    # Match in-game block names: installed dependency translations, then this mod.
    translations = {}
    dependencies = read(ROOT / 'gradle/local-dependencies.json')
    for name in dict.fromkeys(dependencies['implementation']):
        path = ROOT / 'libs' / name
        with zipfile.ZipFile(path) as jar:
            for entry in jar.namelist():
                if re.fullmatch(r'assets/[^/]+/lang/zh_cn\.json', entry):
                    translations.update(json.loads(jar.read(entry)))
    translations.update(read(LANG))
    canonical = read(WORLDGEN / 'planned_campus_machines.json')
    facts = {row['id']: row for row in canonical['machines']}
    row_metadata = {}

    def describe(machine_id, reservation=None, size=None):
        members = tuple((reservation or {}).get('memberIds', [machine_id]))
        dimensions = tuple(size or (reservation or facts[machine_id])['size'])
        key = members, dimensions
        tiers = tuple(facts[member]['planningTier'] for member in members)
        voltage = '/'.join(dict.fromkeys(TIERS[tier] for tier in tiers)) + '（规划）'
        display_key = (reservation or {}).get('displayNameKey')
        if display_key:
            name = translations[display_key]
        else:
            namespace, block = machine_id.split(':')
            name = translations[f'block.{namespace}.{block}']
        name = re.sub(r'§[0-9a-fk-or]', '', name, flags=re.I)
        row_metadata[key] = {'name': name, 'voltage': voltage, 'tiers': tiers,
                             'members': members, 'size': dimensions}
        return key

    presets = []

    def add_preset(identity, name, current, catalog_path, layout_path, frozen):
        catalog, layout = read(catalog_path), read(layout_path)
        actual_hash = hashlib.sha256(catalog_path.read_bytes()).hexdigest()
        if layout['catalogSha256'] != actual_hash:
            raise ValueError(f'Layout catalog hash mismatch: {identity}')
        plan = layout['plan'] if frozen else layout
        definitions = {row['id']: row for row in catalog['machines']}
        reservations = {row['id']: row for row in catalog.get('reservations', [])}
        counts = Counter()
        seen = set()
        for plot in plan['plots']:
            machine_id = plot['id']
            if machine_id not in definitions:
                raise ValueError(f'Unknown plot machine: {identity}/{machine_id}')
            slot_key = machine_id, plot['slotIndex']
            if slot_key in seen:
                raise ValueError(f'Duplicate machine position: {identity}/{slot_key}')
            seen.add(slot_key)
            size = ([plot['width'], plot['height'], plot['depth']] if frozen
                    else reservations[machine_id]['size'])
            counts[describe(machine_id, reservations.get(machine_id), size)] += 1
        if current:
            expected = Counter({describe(row['id'], row): row['copies']
                                for row in reservations.values()})
            if expected != counts:
                raise ValueError(f'Actual layout and declared reservations differ: {identity}')
        shared = catalog.get('effectiveSharedIds',
                             [row['id'] for row in catalog['machines'] if row.get('allocation') == 'shared'])
        presets.append({'id': identity, 'name': name, 'current': current, 'counts': counts,
                        'shared': shared, 'catalog': catalog_path.name, 'layout': layout_path.name})

    java_root = ROOT / 'src/main/java/com/gtl/enhancedcore/common/world/plot'
    for identity, name, java_class, current in FROZEN:
        java_path = java_root / f'{java_class}.java'
        source = java_path.read_text(encoding='utf-8')
        sources[java_path.relative_to(ROOT).as_posix()] = hashlib.sha256(java_path.read_bytes()).hexdigest()
        catalog_name = re.search(r'CATALOG = "/data/gtl_enhancedcore/worldgen/([^"]+)"', source)[1]
        layout_name = re.search(r'FrozenCampusLayouts\.load\("([^"]+)"', source)[1]
        add_preset(identity, name, current, WORLDGEN / catalog_name, WORLDGEN / layout_name, True)
    for definition in read(WORLDGEN / 'campus_presets.json')['presets']:
        add_preset(definition['id'], translations[definition['nameKey']], True,
                   ROOT / 'src/main/resources' / definition['catalogResource'].lstrip('/'),
                   ROOT / 'src/main/resources' / definition['layoutResource'].lstrip('/'), False)

    current = [preset for preset in presets if preset['current']]
    current_total = sum((preset['counts'] for preset in current), Counter())
    all_total = sum((preset['counts'] for preset in presets), Counter())
    same_current = all(preset['counts'] == current[0]['counts'] for preset in current)
    exported = []

    def write_rows(filename, counts):
        path = output / filename
        path.parent.mkdir(parents=True, exist_ok=True)
        keys = sorted(counts, key=lambda key: (min(row_metadata[key]['tiers']), row_metadata[key]['name'], key))
        lines = ['机器名字\t电压\t当前数量\t尺寸（宽×高×深，格）\t占地（宽×深，格）']
        for key in keys:
            row = row_metadata[key]
            width, height, depth = row['size']
            lines.append(f"{row['name']}\t{row['voltage']}\t{counts[key]}\t"
                         f"{width}×{height}×{depth}\t{width}×{depth}")
        path.write_text('\n'.join(lines) + '\n', encoding='utf-8')
        exported.append({'file': path.relative_to(output).as_posix(), 'rows': len(keys),
                         'positions': sum(counts.values()),
                         'sha256': hashlib.sha256(path.read_bytes()).hexdigest()})

    if same_current:
        write_rows('01_机器清单_当前单个预设.txt', current[0]['counts'])
    write_rows('02_当前可选预设合计.txt', current_total)
    write_rows('03_全部七套布局合计_含历史.txt', all_total)
    for preset in presets:
        folder = '当前可选预设' if preset['current'] else '历史冻结预设'
        write_rows(f"{folder}/{preset['name']}.txt", preset['counts'])
    shared_ids = sorted({machine_id for preset in current for machine_id in preset['shared']})
    write_rows('04_共享区机器_独立预留位置为0.txt',
               {describe(machine_id): 0 for machine_id in shared_ids})

    summary = ['预制维度多方块机器清单', f'源码版本：{version}；统计日期：{args.as_of}。', '',
               '格式：机器名字<TAB>电压<TAB>当前数量<TAB>尺寸（宽×高×深，格）<TAB>占地（宽×深，格）；UTF-8无BOM。',
               '当前数量＝该模板布局中实际存在的固定预留位置数，不是机器已建数量，也不是建议copies。',
               '未读取玩家世界；同一预设可创建多个世界，本清单每种模板只统计一份。', '',
               '推荐先看01：当前三个可选预设的预留机器种类与数量相同，单个预设基准适合规划下一版。'
               if same_current else '当前可选预设的机位不同，请分别查看。',
               '02把当前创建页可选模板相加；03额外包含四套历史冻结模板。',
               'CAMPUS_FACTORY是石英工业城旧别名，不重复算第八套；已撤回预设不计。', '',
               '电压口径：所有“（规划）”均取现有目录planningTier（ULV～MAX），用于建造阶段规划。',
               '此字段来自控制器建造配方/组件门槛，不等于机器实际输入或输出电压，也不是EU/t。',
               'placementTier仅用于布局排序，本导出不使用。锅炉、原始/蒸汽机器、发电机也保留规划等级。',
               '例：工业蒸汽集成平台标ULV（规划），实际蒸汽供能、无需能源仓。', '',
               '共位口径：装配线/进阶装配线共1个位置，纳米锻炉1/2/3共1个位置，不展开重复加数量。',
               '共位组电压按各成员规划等级以/连接；历史单机与当前共位组在03分别统计。',
               '尺寸与占地采用该预设实际预留的机器包络，宽/深为水平轴、高为垂直轴，单位为方块。',
               '已包含目录规定的宿主满模块包络；升级共位采用整组预留包络（装配线65×4×3、纳米锻炉29×38×13）。',
               '占地不包含道路、厂房、外扩地面圈和操作间距；共享机器取目录结构包络，但独立预留位置仍为0。',
               '可变结构按该预设目录的最大重复段包络；共享清单的尺寸只作机器本体参考。',
               '当前分子操纵者预留49×41×49、递归反演阵列67×15×67；历史分别为37×19×37、63×15×63。',
               '共享区机器没有独立坐标机位，04单列为0；建议并行数量不计为预留位置。',
               '当前目录的附属模块已包含在宿主包络，不另加独立机位；空白扩建区域不折算数量。', '',
               '各模板统计（机器条目包含升级共位组）：']
    for preset in presets:
        summary.append(f"{'当前' if preset['current'] else '历史'}：{preset['name']} [{preset['id']}] "
                       f"{len(preset['counts'])}条 / {sum(preset['counts'].values())}个固定位置")
    summary += ['', f'当前可选模板合计：{sum(current_total.values())}个固定位置。',
                f'全部七套合计：{sum(all_total.values())}个固定位置，{len(all_total)}条机器/共位组及尺寸变体。',
                '全部汇总按机器/共位组及尺寸分别计行；两组升级共位、两种宿主的历史尺寸独立成行，总位置不重复。',
                '数据以实际layout.plots / 冻结plan.plots为准，已核对各布局与目录SHA-256。',
                '部分旧文档写226，当前三个模板实际均225；冻结目录保留历史事实，不是本轮运行期扫描。', '',
                '复现：python tools/export_campus_machine_positions.py',
                f"数量、尺寸与来源校验回执：{args.receipt if args.receipt else '未指定；可传入--receipt写出'}。"]
    (output / '00_先读说明.txt').write_text('\n'.join(summary) + '\n', encoding='utf-8')
    receipt = {'version': version, 'output': str(output.resolve()), 'sources': sources,
               'presets': [{key: value for key, value in preset.items() if key != 'counts'} |
                           {'rows': len(preset['counts']), 'positions': sum(preset['counts'].values())}
                           for preset in presets],
               'currentPositions': sum(current_total.values()), 'allPositions': sum(all_total.values()),
               'allRows': len(all_total), 'files': exported}
    if args.receipt:
        args.receipt.parent.mkdir(parents=True, exist_ok=True)
        args.receipt.write_text(json.dumps(receipt, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print(json.dumps({key: receipt[key] for key in ('version', 'output', 'currentPositions', 'allPositions', 'allRows')},
                     ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
