"""在新建静音平坦世界压测 GTL 机器和 AE2。保留逐刻数据、分阶段统计、收支核对和 JFR。"""
import argparse
from datetime import date
import json
from pathlib import Path
import re

from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT


def profile(large=False):
    return {
        'class': 'LateGameLoad',
        'classes': ['LateGameLoad', 'LateGameFactory', 'LateGameGrid',
                    'LateGameRecipeCheck', 'LateGameRefundCheck', 'LateGameContracts'],
        'helper': 'lategame-audit.jar', 'property': '-Dgtl.lategame=true',
        'marker': 'lategame.marker', 'output': 'late-results.json', 'run_output': 'result.json',
        'client_log': 'client.log', 'heap': '9G', 'username': 'LateLoad',
        'options': {'lang': 'zh_cn', 'maxFps': '16', 'soundCategory_music': '0.0',
                    'guiScale': '2', 'renderDistance': '3', 'simulationDistance': '6',
                    'entityShadows': 'false', 'particles': '2'},
        'jvm_args': ['-XX:ActiveProcessorCount=7', '-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                     '-XX:FlightRecorderOptions=stackdepth=96', '-Dgtl.lategame.large=' + str(large).lower()],
    }


def configure(target):
    if target.resolve() != target or target.parents[1] != ROOT / '_work' or not (target / 'lategame.marker').is_file():
        raise ValueError('仅允许使用新建的隔离压测目录')
    config = target / 'config'
    if json.loads((config / 'ae2/common.json').read_text('utf-8'))['general']['channels'] != 'infinite':
        raise ValueError('本压测使用增强版无限频道设置，当前实例与测试条件不符')
    (config / 'oculus.properties').write_text('enableShaders=false\n', encoding='ascii')
    schedule = config / 'ftbbackups2.json'
    if schedule.is_file():
        settings = schedule.read_text('utf-8')
        text, n = re.subn(r'("enabled"\s*:\s*)(?:true|false)', r'\g<1>false', settings, count=1)
        if not n:
            raise ValueError('未识别测试实例的备份设置')
        schedule.write_text(text, encoding='utf-8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True, help='本次测试的独立名称')
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--core', type=Path, required=True, help='待测 GTL-Enhancedcore JAR')
    parser.add_argument('--helper', type=Path, required=True, help='包含六个 LateGame 检查类的重映射审计 JAR')
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--large', action='store_true', help='144 台主机及 1024 个输出端，实测 3200 刻')
    args = parser.parse_args()
    if not re.fullmatch(r'[A-Za-z0-9_-]{1,60}', args.name):
        parser.error('名称限 1 到 60 个字母、数字、连字符或下划线')
    args.core = args.core.resolve(strict=True)
    args.helper = args.helper.resolve(strict=True)
    args.java = args.java.resolve(strict=True)
    args.probe = args.timeout = None
    args.structure_inventory = False
    args.audit_profile = profile(args.large)
    root = ROOT / '_work' / (date.today().strftime('%Y%m%d') + '-lategame-' + args.name)
    if root.resolve() != root or root.exists():
        parser.error('请为每次运行指定一个未使用的测试名称')
    target = root / 'client'
    receipt = prepare(args, target)
    configure(target)
    result = run(args, target, receipt)
    master = [s for s in (target / 'options.txt').read_text('utf-8').splitlines()
              if s.startswith('soundCategory_master:')]
    if master != ['soundCategory_master:0.0']:
        raise RuntimeError('测试实例静音状态发生变化')
    summary = json.loads((target / 'result.json').read_bytes())
    receipt.update(exit=summary['exitCode'], large=args.large, endVolume=master,
                   worldOpened=any((target / 'saves').glob('load-*/level.dat')))
    (target / 'inputs.json').write_text(json.dumps(receipt, indent=2), 'utf-8')
    return result


if __name__ == '__main__':
    raise SystemExit(main())
