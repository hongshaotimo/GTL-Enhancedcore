"""Check handoff budgets and keep the scoped completion rule in execution rules."""
from pathlib import Path
import json
import os
import re
import sys
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[1]
COMPLETION_RULE = '收尾规则：仅影响游戏产物或实例行为的有效改动才递增版本、做最小必要构建验证并替换开发实例；纯阅读、无实际差异及仅规则/文档维护不触发，由助手自行判断。'
MAINTAINED_DOC_ROOTS = ('docs', 'SchemTool', 'standalone', 'tools', '.workbuddy/memory')
EXCLUDED_DOC_DIRS = {'build', 'dist', '.gradle', '.gradle-user', 'node_modules', 'libs', 'input',
                     '.git', 'instance', 'run', '_work', '_audit', '.codex-backups'}


def maintained_documents():
    """Author-maintained docs only; never packaged products, third-party guides or receipts."""
    documents = set(ROOT.glob('*.md'))
    for folder in MAINTAINED_DOC_ROOTS:
        for current, directories, files in os.walk(ROOT/folder):
            directories[:] = [name for name in directories if name not in EXCLUDED_DOC_DIRS]
            documents.update(Path(current)/name for name in files if name.lower().endswith('.md'))
    return sorted(documents)


BUDGETS = {
    'AGENTS.md': 35, 'README.md': 70, '执行规则.md': 100,
    '启动上下文.md': 100, 'API标准.md': 100, '功能与需求.md': 150,
    '已知问题.md': 100, '工作日志.md': 160, '变更历史.md': 100,
    '打包.md': 150, 'docs/TIPS规范.md': 100, 'docs/GUI设计标准.md': 100,
    'docs/archive/README.md': 60, 'SchemTool/README.md': 60,
    'tools/README.md': 60,
}
errors = []
texts = {}
maintained = maintained_documents()
completion_rule_documents = 0
for document in maintained:
    name = document.relative_to(ROOT).as_posix()
    text = document.read_text(encoding='utf-8')
    rule_count = text.count(COMPLETION_RULE)
    completion_rule_documents += bool(rule_count)
    expected_count = int(name == '执行规则.md')
    if rule_count != expected_count:
        errors.append(f'Fixed completion rule count: {name} ({rule_count}!={expected_count})')
for name in list(BUDGETS) + [p.relative_to(ROOT).as_posix() for p in (ROOT/'docs/api').glob('*.md')]:
    p = ROOT/name
    if not p.is_file():
        errors.append(f'Missing document: {name}')
        continue
    data = p.read_bytes()
    if data.startswith(b'\xef\xbb\xbf'):
        errors.append(f'Unexpected BOM: {name}')
    text = data.decode('utf-8')
    texts[name] = text
    budget = BUDGETS.get(name, 160)
    # The execution rule is boilerplate, not topic content. Startup
    # totals below still include every real line and byte from both files.
    topic_lines = len(text.splitlines()) - text.splitlines().count(COMPLETION_RULE)
    if topic_lines > budget:
        errors.append(f'Line budget exceeded: {name} ({topic_lines}>{budget} topic lines)')
    for link in re.findall(r'\[[^\]\n]*\]\(([^)\n]+)\)', text):
        if re.match(r'[a-zA-Z][a-zA-Z0-9+.-]*:', link) or link.startswith('#'):
            continue
        target = unquote(link.split('#', 1)[0].strip('<>'))
        if target and not (p.parent/target).exists():
            errors.append(f'Broken link in {name}: {link}')

startup = [ROOT/'执行规则.md', ROOT/'启动上下文.md']
startup_bytes = sum(p.stat().st_size for p in startup if p.exists())
startup_lines = sum(len(texts.get(p.name, '').splitlines()) for p in startup)
if startup_bytes > 16 * 1024 or startup_lines > 200:
    errors.append(f'Startup budget exceeded: {startup_lines} lines / {startup_bytes} bytes')
version = re.search(r'^modVersion=(.+)$', (ROOT/'gradle.properties').read_text(), re.M).group(1).strip()
if f'modVersion={version}' not in texts.get('启动上下文.md', ''):
    errors.append(f'Startup version is not current: {version}')
entries = re.split(r'^## ', texts.get('工作日志.md', ''), flags=re.M)[1:]
if len(entries) > 20:
    errors.append(f'Archive older worklog entries: {len(entries)}>20')
for entry in entries:
    lines = [s for s in entry.splitlines()[1:] if s.strip()]
    if len(lines) > 5 or sum(len(s) for s in lines) > 300:
        errors.append(f'Worklog entry too long: {entry.splitlines()[0]}')
if '## 本轮与下一步' not in texts.get('启动上下文.md', ''):
    errors.append('Missing current task handoff section')
report = {'documents': len(texts), 'completion_rule_documents': completion_rule_documents, 'startup_lines': startup_lines,
          'startup_bytes': startup_bytes, 'version': version, 'errors': errors}
print(json.dumps(report, ensure_ascii=False, indent=2))
sys.exit(bool(errors))
