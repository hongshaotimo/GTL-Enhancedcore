"""Run isolated JEI navigation, registry inventory or preview and world benchmarks."""
import argparse
import json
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
    parser.add_argument('--timeout', type=int, default=540)
    parser.add_argument('--lang', choices=('en_us', 'zh_cn'), default='zh_cn')
    parser.add_argument('--material-audit', action='store_true')
    parser.add_argument('--profile-transitions', action='store_true')
    parser.add_argument('--scenario', choices=('navigation', 'inventory', 'benchmark', 'recipes', 'transitions'), default='navigation')
    parser.add_argument('--audit-root', type=Path, default=ROOT / '_audit/preview-navigation-20261104')
    args = parser.parse_args()
    args.probe = None
    args.structure_inventory = False
    args.audit_profile = {
        'class': 'PreviewNavigationClientChecks', 'helper': 'preview-navigation-audit.jar',
        'property': '-Dgtl.enhancedcore.previewNavigationAudit=true',
        'marker': 'preview-navigation.marker', 'output': 'preview-navigation-checks.json',
        'options': {'lang': args.lang, 'guiScale': '2'},
        'classes': ['PreviewNavigationClientChecks', 'PreviewMaterialRuntimeChecks'],
        'jvm_args': ['-Dgtl.enhancedcore.previewNavigationRoot=' + str(args.audit_root.resolve()),
                     '-Dgtl.enhancedcore.previewMaterialAudit=' + str(args.material_audit).lower()],
    }
    audit_root = args.audit_root.resolve()
    roots = [(ROOT / folder).resolve() for folder in ('_work', '_audit')]
    if not any(audit_root != base and audit_root.is_relative_to(base) for base in roots):
        parser.error('Choose a task directory below _work or _audit')
    if args.material_audit and args.scenario != 'navigation':
        parser.error('--material-audit requires navigation')
    if args.scenario == 'inventory':
        args.audit_profile = {
            'class': 'StructureInventoryClientChecks', 'helper': 'inventory-audit.jar',
            'property': '-Dgtl.enhancedcore.structureInventoryAudit=true', 'heap': '9G',
            'marker': 'structure-inventory.marker', 'output': 'structure-inventory.json',
            'options': {'lang': args.lang, 'guiScale': '2'},
            'jvm_args': ['-Dgtl.enhancedcore.inventoryRoot=' + str(audit_root),
                         '-Dgtl.enhancedcore.inventorySummary=true'],
        }
    elif args.scenario == 'recipes':
        args.audit_profile = {
            'class': 'RecipeLookupClientChecks', 'helper': 'recipe-lookup-audit.jar',
            'classes': ['RecipeLookupClientChecks', 'FactoryRecipeProbe'],
            'property': '-Dgtl.enhancedcore.recipeLookupAudit=true', 'heap': '9G',
            'marker': 'recipe-lookup.marker', 'output': 'recipe-lookup.json',
            'options': {'lang': args.lang, 'guiScale': '2'},
            'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                         '-Dgtl.enhancedcore.previewNavigationRoot=' + str(audit_root)],
        }
    elif args.scenario == 'transitions':
        args.audit_profile = {
            'class': 'StructureTransitionAudit', 'helper': 'transitions-audit.jar',
            'property': '-Dgtl.enhancedcore.transitionAudit=true', 'heap': '9G',
            'marker': 'transitions.marker', 'output': 'transitions.json',
            'options': {'lang': args.lang, 'guiScale': '2', 'maxFps': '144', 'renderDistance': '8'},
            'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                         '-Dgtlcore.worldPatternTimer.enabled=true', '-Dgtlcore.worldPatternTimer.focus=',
                         '-Dgtl.enhancedcore.profileTransitions=' + str(args.profile_transitions).lower(),
                         '-Dgtl.enhancedcore.previewNavigationRoot=' + str(audit_root)],
        }
    elif args.scenario == 'benchmark':
        args.audit_profile = {
            'class': 'EnhancedPreviewAudit', 'helper': 'benchmark-audit.jar',
            'property': '-Dgtl.enhancedcore.previewBenchmark=true', 'heap': '9G',
            'classes': ['EnhancedPreviewAudit', 'WorldFrameAudit', 'PreviewLifecycleChecks',
                        'StructurePerformanceWorldChecks', 'StructurePerformanceChecks'],
            'marker': 'benchmark.marker', 'output': 'benchmark.json',
            'options': {'lang': args.lang, 'guiScale': '2', 'maxFps': '260'},
            'jvm_args': ['-Dgtl.enhancedcore.memoryAuditProductionTicks=true',
                         '-Dgtl.enhancedcore.previewNavigationRoot=' + str(audit_root)],
        }
    target = (audit_root / args.name).resolve()
    if not target.is_relative_to(audit_root) or target == audit_root:
        parser.error('Run directory must stay in the task audit root')
    receipt = prepare(args, target)
    print(json.dumps({'stage': 'prepared', 'target': str(target)}), flush=True)
    return run(args, target, receipt)


if __name__ == '__main__':
    raise SystemExit(main())
