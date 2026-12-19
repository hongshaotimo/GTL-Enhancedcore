"""Run actual AE extraction and ADD wide stock checks in a disposable title-screen client."""
import argparse
from pathlib import Path
from frame_pacing_client import prepare, run
from memory_client import DEFAULT_JAVA, ROOT

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--name', required=True)
    parser.add_argument('--source', type=Path, default=Path('C:/Minecraft/.minecraft/versions/GregTech Leisure-Enhanced'))
    parser.add_argument('--core', type=Path, required=True)
    parser.add_argument('--helper', type=Path, required=True)
    parser.add_argument('--java', type=Path, default=DEFAULT_JAVA)
    parser.add_argument('--baseline', action='store_true')
    parser.add_argument('--native', action='store_true')
    parser.add_argument('--visual', action='store_true', help='Render actual native wide-batch menu and shared Jade presentation at three sizes')
    parser.add_argument('--timeout', type=int, default=420)
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {'class': 'ProcessingDispatchChecks', 'classes': ['ProcessingDispatchChecks', 'SuperBufferWideStockChecks',
        'NativeWideBatchChecks', 'StellarIvGuiChecks', 'ProcessingCpuHookChecks', 'ProcessingInitialInputsChecks'],
        'helper': 'processing-dispatch-audit.jar', 'property': '-Dgtl.processingDispatch.audit=true',
        'jvm_args': (['-Dgtl.processingDispatch.baseline=true', '-Dgtl.enhancedcore.nativeWideBaseline=true'] if args.baseline else [])
                    + (['-Dgtl.processingDispatch.native=true'] if args.native else []),
        'marker': 'processing-dispatch.marker', 'output': 'processing-dispatch.json'}
    if args.visual:
        if args.baseline:
            parser.error('Visual scenarios require the candidate shared-budget implementation')
        args.audit_profile = {'class': 'NativeWideBatchVisualChecks',
            'classes': ['NativeWideBatchVisualChecks', 'NativeWideBatchChecks', 'StellarIvGuiChecks'],
            'helper': 'native-wide-visual-audit.jar', 'property': '-Dgtl.nativeWideVisual.audit=true',
            'marker': 'native-wide-visual.marker', 'output': 'native-wide-visual.json',
            'options': {'lang': 'zh_cn'}}
    root = (ROOT / '_audit/super-buffer-overflow-20261107').resolve()
    target = (root / args.name).resolve()
    if target.parent != root:
        parser.error('Fixture name must stay inside the task audit directory')
    receipt = prepare(args, target)
    return run(args, target, receipt)

if __name__ == '__main__':
    raise SystemExit(main())
