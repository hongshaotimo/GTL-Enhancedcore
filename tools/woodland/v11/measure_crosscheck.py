"""Verify the V11 reference export. It measured a mixed client; never import it as a current full survey."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
SOURCE = 'cross-checked-6.9.5'
FILE = HERE / 'survey_crosscheck_695.json'
FIELDS = ('bounds', 'facings', 'key', 'name', 'modules', 'tiers', 'model')
EXPORT = '9382339105f3116cf64cf87661e4e7596d6c1d31bc169937aa2ccfeda9f4ba61'
SUBSET = '17fcf9aa21c6be7879c372c7fb1d4ca3ddab07b8bdc53906df2983d001f0c831'
# The export preceded a Mixin failure in enhanced$configureFormedModel.
# A PASS applies only to the survey, not to world loading or formation.
RUN = {
    'minecraft': '1.20.1',
    'forge': '47.4.16',
    'registryCount': 367,
    'exportStatus': 'PASS',
    'clientOutcome': 'post-export Mixin failure',
    'surveySHA256': EXPORT,
    'jarSHA256': {
        'GTL-Enhancedcore-6.9.5-woodland-v11-test.jar': 'e605f885d7f1e77a755d0195b52512bfddc81e33465a5882bc0a9c405b1fb132',
        'gtceu-1.20.1-1.4.4.jar': 'e7b5239e1fedd1096f55e9408cf673b01ddbed14c806f0368f02386137289f12',
        'gtlcore-1.2.3.4-fix1.jar': 'a0e958b4c93cd24c0aed8b41f85e29c1e69220a4a2b365a839371563495f2b97',
        'gtladditions-3.6.12Custom_SubSpace.jar': '859fb6a35afacf1c8ab0b780dccf7ad9d814a16c2b194c9aae914b20790cc889',
        'gt_shanhai-5.0.0.jar': '31c0173a05bf63c775b17892975dd251e0b547d8264f42481ce6b71ee1c2f34a',
        'v11-inspection.jar': 'b547353f946d41d0d5348c9e5d9424b560d33ff0baecea9b8374539c4ae1ed4a',
    },
}


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1 << 20), b''):
            h.update(chunk)
    return h.hexdigest()


def verify(rows):
    expected = {'gtceu': 91, 'gtladditions': 23}
    if Counter(mid.split(':')[0] for mid in rows) != expected:
        raise ValueError('Only the 114 external reference definitions may use the mixed survey')
    payload = json.dumps(rows, sort_keys=True, separators=(',', ':')).encode('utf8')
    if hashlib.sha256(payload).hexdigest() != SUBSET:
        raise ValueError('External reference measurements have changed')


def load():
    doc = json.loads(FILE.read_text('utf8'))
    if doc['environment'] != RUN:
        raise ValueError('Unexpected reference client, measured core or dependency set')
    verify(doc['machines'])
    return doc['machines']


def check_rows(survey, rows):
    for mid, measured in rows.items():
        if mid not in survey or any(survey[mid].get(k) != measured.get(k) for k in FIELDS):
            raise ValueError(f'{mid}: reference client differs from the offline baseline')


def extract(path, survey, evidence):
    """Only the archived run is allowed here. New runs use --compare-runtime or --runtime."""
    if digest(path) != EXPORT:
        raise ValueError('Not the archived 6.9.5 survey')
    game = path.parent
    if json.loads((game / 'survey-input.json').read_text('utf8')) != ['*']:
        raise ValueError('A full-registry request is required')
    checks = json.loads((game / 'survey-checks.json').read_text('utf8'))
    measured = json.loads(path.read_text('utf8'))
    if checks != {'status': 'PASS', 'machines': len(measured), 'failures': {}} or len(measured) != RUN['registryCount']:
        raise ValueError('Incomplete reference survey')
    log = (game / 'logs/latest.log').read_text('utf8', errors='replace')
    completed = {line.split('|')[0].strip() for line in log.splitlines() if '|DONE' in line}
    for jar, sha in RUN['jarSHA256'].items():
        if jar not in completed or digest(game / 'mods' / jar) != sha:
            raise ValueError(f'Unexpected or unloaded reference dependency: {jar}')
    ids = [mid for mid, entry in evidence.items() if not {'grid', 'gtceu', 'subspace'}.intersection(entry)]
    rows = {mid: measured[mid] for mid in ids}
    verify(rows)
    check_rows(survey, rows)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('survey', type=Path, help='Original 6.9.5 reference directory/survey.json')
    parser.add_argument('--check', action='store_true', help='Compare saved evidence without writing')
    args = parser.parse_args()
    from measure import measure
    rows = extract(args.survey, *measure())
    if args.check:
        if rows != load():
            raise ValueError('Reference export differs from the recorded measurements')
    else:
        doc = {'environment': RUN, 'machines': rows}
        FILE.write_text(json.dumps(doc, sort_keys=True, ensure_ascii=False, indent=2) + '\n',
                        encoding='utf8', newline='\n')
    print(f'{SOURCE}: verified {len(rows)} external definitions of {RUN["registryCount"]} surveyed')


if __name__ == '__main__':
    main()
