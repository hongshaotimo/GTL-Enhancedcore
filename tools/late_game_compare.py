"""比较两轮晚期工厂压测，或从验收归档复核每轮收支与合并后的刻耗时。"""
import argparse
import hashlib
from itertools import pairwise
import json
from pathlib import Path
from zipfile import ZipFile


def require(ok, message):
    if not ok:
        raise ValueError(message)


def phases(data, series):
    bounds = series['bounds']
    ticks = dict(zip(series['names'], series['values'], strict=True))
    require(len(bounds) == 5 and all(len(row) == bounds[-1] for row in ticks.values()), '缺少样本')
    windows = [(bounds[0], bounds[-1]), *pairwise(bounds)]
    summary = {}
    names = ['total', 'steady', 'refusing', 'restoring', 'resumed']
    for name, (start, end) in zip(names, windows, strict=True):
        sample, count = data[name], end - start
        require(0 <= start < end and count == sample['ticks'], '分段刻数不符 ' + name)
        for key, row in ticks.items():
            values = sorted(row[start:end])
            calculated = dict(mean=sum(values) // count, p50=values[(count - 1) // 2],
                              p95=values[(95 * count - 1) // 100], p99=values[(99 * count - 1) // 100],
                              max=values[-1])
            require(calculated == sample[key], '汇总与逐刻记录不符 ' + name + '/' + key)
        slow = sum(value > 50_000_000 for value in ticks['wallNs'][start:end])
        require(slow == sample['over50ms'], '慢刻数量不符 ' + name)
        # The start-to-start interval also includes sleep, scheduling and work outside the Forge events.
        # Count gaps spanning two 20-TPS ticks separately from exceeding the processing budget.
        gaps = sum(value >= 100_000_000 for value in ticks['intervalNs'][start:end])
        summary[name] = dict(ticks=count, over50ms=slow, gaps100ms=gaps,
                             intervalP95Ms=round(sample['intervalNs']['p95'] / 1e6, 3),
                             intervalP99Ms=round(sample['intervalNs']['p99'] / 1e6, 3),
                             intervalMaxMs=round(sample['intervalNs']['max'] / 1e6, 3),
                             threadMs=round(sample['threadNs']['mean'] / 1e6, 3),
                             allocMiB=round(sample['allocBytes']['mean'] / 2**20, 3),
                             **{key + 'Ms': round(ns / 1e6, 3) for key, ns in sample['wallNs'].items()})
    return summary


def check_ledger(report):
    require(report['status'] == 'PASS' and report['passed'] and not report['errors'], '运行未通过')
    data = report['results']
    factory, final, backlog, repair = (data[k] for k in ('factory', 'receipts', 'backlog', 'repair'))
    count = factory['orders']
    hosts = data['network']['productionHosts']
    require(factory['formed'] == factory['online'] == factory['machinesWithDelivery'] == hosts
            and count == factory['delivered'] == factory['longRodsReceived'] > 0 and factory['pending'] == 0
            and factory['rodsConsumed'] == 2 * count and factory['hatchDebitEU'] == 6400 * count
            and factory['paidMachineTicks'] == 20 * count, '机器订单、原料或用电出现差额')
    require(final['pendingEntries'] == final['fluidPendingMb'] == final['coreItemPending'] == final['addItemPending'] == 0
            and backlog['fluidPendingMb'] == final['fluidReceiptsMb'] > 0 and data['fluidDrainTicks'] > 0,
            '输出仍有积压或流体收支不平')
    offered = {key: backlog[key + 'Receipts'] + backlog[key + 'Pending'] for key in ('coreItem', 'addItem')}
    require(all(0 < value <= final[key + 'Receipts'] for key, value in offered.items()), '拒收期物品收支不平')
    require(repair['automatic'] and repair['unaffected'] == hosts - 1 and repair['formed'] == repair['online'] == hosts
            and factory['indexBefore'] == repair['indexAfter'], '结构修复前后不一致')
    return offered


def read(root):
    from frame_pacing_client import runtime_failure_signals

    report, inputs, series = (json.loads((root / file).read_bytes())
                              for file in ('late-results.json', 'inputs.json', 'late-series.json'))
    data = report['results']
    server = 'dedicated' in data
    require(inputs['exit'] == 0 and inputs['worldOpened'] and not inputs['sourceWorldRead']
            and inputs['endVolume'] == ['soundCategory_master:0.0'], f'运行未通过 {root}')
    require(not runtime_failure_signals(root / ('server.log' if server else 'client.log')), f'运行日志异常 {root}')
    offered = check_ledger(report)
    factory, final, backlog = (data[k] for k in ('factory', 'receipts', 'backlog'))
    digest = hashlib.sha256(json.dumps(sorted(row['sha256'] for row in inputs['inputs'])).encode()).hexdigest()
    return dict(version=data['version'], core=inputs['coreSha256'], helper=inputs['helperSha256'], dependencies=digest,
                dedicated=server, bounds=series['bounds'], network=data['network'], receipts=final, orders=factory['orders'],
                offeredAtRefusalEnd=offered, machine=factory['machine'], recipe=factory['recipe'],
                refusalEndItems=backlog['coreItemPending'] + backlog['addItemPending'],
                fluidDrainTicks=data['fluidDrainTicks'], phases=phases(data, series))


def compare(before, after):
    old, new = read(before), read(after)
    for key in ('dedicated', 'bounds', 'network', 'helper', 'dependencies', 'machine', 'recipe',
                'offeredAtRefusalEnd', 'receipts'):
        require(old[key] == new[key], '两轮条件或收支不同，不能直接比较 ' + key)
    return old, new


def pooled_timings(series):
    """拼接同一阶段的原始样本，不对各轮的分位数取平均。"""
    bounds = series[0]['bounds']
    require(all(s['bounds'] == bounds for s in series), '分段不一致')
    ticks = [dict(zip(s['names'], s['values'], strict=True)) for s in series]
    result = {}
    names = ('total', 'steady', 'refusing', 'restoring', 'resumed')
    for phase, (start, end) in zip(names, [(bounds[0], bounds[-1]), *pairwise(bounds)], strict=True):
        count = (end - start) * len(ticks)
        row = dict(ticks=count)
        for key, metric in [('wallNs', 'meanMs'), ('threadNs', 'threadMs'), ('lookupsNs', 'lookupMs'),
                            ('restNs', 'restMs'), ('driverNs', 'driverMs'), ('allocBytes', 'allocMiB')]:
            total = sum(sum(t[key][start:end]) for t in ticks)
            row[metric] = round(total / (2**20 if key == 'allocBytes' else 1e6) / count, 3)
        for key, prefix in [('wallNs', ''), ('intervalNs', 'interval')]:
            samples = sorted(value for t in ticks for value in t[key][start:end])
            require(len(samples) == count > 0, '缺少逐刻数据')
            for position, field in [(50, 'p50'), (95, 'p95'), (99, 'p99'), (100, 'max')]:
                name = prefix + field.capitalize() if prefix else field
                row[name + 'Ms'] = round(samples[(count * position - 1) // 100] / 1e6, 3)
            if key == 'wallNs':
                row['over50ms'] = sum(value > 50_000_000 for value in samples)
            else:
                row['gaps100ms'] = sum(value >= 100_000_000 for value in samples)
        result[phase] = row
    return result


def verify_archive(root):
    book = json.loads((root / 'verification.json').read_bytes())
    require(book['runs'] and set(book['pooled']) == {'dedicated', 'integrated'}, '缺少专服或单机结果')
    output = {}
    with ZipFile(root / 'measurements.zip') as archive:
        for env, pair in book['pooled'].items():
            require(set(pair) == {'before', 'after'}, '版本未配对 ' + env)
            reference = None
            output[env] = {}
            for side, totals in pair.items():
                series = []
                expected_core = book['deployment']['previousSha256' if side == 'before' else 'sha256']
                for label, group in book['runs'].items():
                    folder = f'{label}/{env}/{side}/'
                    record = group[env][side]
                    measures = archive.read(folder + 'late-series.json')
                    summary = archive.read(folder + 'late-results.json')
                    require(hashlib.sha256(measures).hexdigest() == record['tickDataHash']
                            and hashlib.sha256(summary).hexdigest() == record['resultsHash'], '原始记录已变化 ' + folder)
                    sample, report = json.loads(measures), json.loads(summary)
                    offered = check_ledger(report)
                    data = report['results']
                    load = (sample['bounds'], data['network'], data['factory']['machine'], data['factory']['recipe'],
                            offered, data['receipts'], record['dependenciesSha256'], record['helperSha256'])
                    if reference is None:
                        reference = load
                    require(load == reference and ('dedicated' in data) == (env == 'dedicated'), '负载不符 ' + folder)
                    require(data['version'] == record['version'] == totals['version'] and record['coreSha256'] == expected_core
                            and data['receipts'] == record['receipts'] and data['factory'] == record['factory']
                            and data['fluidDrainTicks'] == record['fluidDrainTicks']
                            and data['backlog']['coreItemPending'] + data['backlog']['addItemPending'] == record['refusalEndItems'],
                            '版本或收支不符 ' + folder)
                    for phase, metrics in phases(report['results'], sample).items():
                        require(all(record['phases'][phase][k] == v for k, v in metrics.items()), '分段统计不符 ' + folder)
                    series.append(sample)
                result = pooled_timings(series)
                require(result == totals['phases'], '合并统计不符 ' + env + '/' + side)
                output[env][totals['version']] = result['total']
    return output


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--archive', type=Path, help='含 verification.json 和 measurements.zip 的验收目录')
    parser.add_argument('before', nargs='?', type=Path, help='基线 client 或 measurement 目录')
    parser.add_argument('after', nargs='?', type=Path, help='候选 client 或 measurement 目录')
    args = parser.parse_args()
    if args.archive and not args.before and not args.after:
        result = verify_archive(args.archive)
    elif not args.archive and args.before and args.after:
        baseline, candidate = compare(args.before, args.after)
        result = dict(before=baseline, after=candidate)
    else:
        parser.error('请指定基线与候选目录，或使用 --archive 指定验收目录')
    print(json.dumps(result, indent=2))
