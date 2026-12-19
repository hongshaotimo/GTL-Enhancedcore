/* Parse KubeJS before removing owned recipe statements; unrelated syntax and bytes stay intact. */
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const acorn = require(process.env.ACORN_PATH || 'acorn');

const [sourceRoot, outputRoot] = process.argv.slice(2);
if (!sourceRoot || !outputRoot) throw new Error('Usage: node migrate_equipment_kubejs.cjs <server_scripts> <staging-directory>');
if (path.resolve(sourceRoot) === path.resolve(outputRoot)) throw new Error('Stage changes outside the original script directory');
const report = [];
const hash = text => crypto.createHash('sha256').update(text).digest('hex');

function visit(node, callback) {
  if (!node || typeof node !== 'object') return;
  if (typeof node.type === 'string') callback(node);
  for (const value of Object.values(node)) {
    if (Array.isArray(value)) value.forEach(child => visit(child, callback));
    else if (value && typeof value === 'object') visit(value, callback);
  }
}

function targetRecipe(node) {
  let found = false;
  visit(node, child => {
    if (child.type !== 'CallExpression' || child.callee.type !== 'MemberExpression') return;
    if (!['shaped', 'shapeless'].includes(child.callee.property.name)) return;
    visit(child.arguments[0], output => {
      if (output.type === 'Literal' && typeof output.value === 'string' && output.value.startsWith('gtl_enhancedcore:')) found = true;
    });
  });
  return found;
}

function semanticAST(node) {
  if (Array.isArray(node)) return node.map(semanticAST);
  if (node && typeof node === 'object') {
    const result = {};
    for (const [key, value] of Object.entries(node)) {
      if (!['start', 'end', 'loc', 'raw'].includes(key)) result[key] = semanticAST(value);
    }
    return result;
  }
  return node;
}

function cleanTree(node) {
  if (!node || typeof node !== 'object') return;
  for (const key of Object.keys(node)) {
    if (Array.isArray(node[key])) {
      node[key] = node[key].filter(child => !child || !child.__remove);
      node[key].forEach(cleanTree);
    } else if (node[key] && typeof node[key] === 'object') cleanTree(node[key]);
  }
  delete node.__remove;
}

for (const name of fs.readdirSync(sourceRoot).filter(name => name.endsWith('.js'))) {
  const original = fs.readFileSync(path.join(sourceRoot, name), 'utf8');
  const comments = [];
  const ast = acorn.parse(original.replace(/^\uFEFF/, ' '), {ecmaVersion: 'latest', sourceType: 'script', onComment: comments});
  const ranges = [];
  function collectBody(node) {
    if (!node || typeof node !== 'object') return;
    if (node.type === 'ExpressionStatement') {
      const call = node.expression;
      const serverEvent = call.type === 'CallExpression' && call.callee.type === 'MemberExpression'
          && call.callee.object.name === 'ServerEvents';
      const ownedResearchLoop = call.type === 'CallExpression' && call.callee.type === 'MemberExpression'
          && call.callee.object.name === 'RESEARCH_RECIPE_REPLACEMENTS';
      if ((!serverEvent && targetRecipe(node)) || ownedResearchLoop) {
        ranges.push([node.start, node.end]);
        node.__remove = true;
        return;
      }
    }
    if (node.type === 'VariableDeclaration' && node.declarations.every(declaration =>
        ['resonatorTiers', 'RESEARCH_RECIPE_REPLACEMENTS'].includes(declaration.id.name))) {
      ranges.push([node.start, node.end]);
      node.__remove = true;
      return;
    }
    for (const value of Object.values(node)) {
      if (Array.isArray(value)) value.forEach(collectBody);
      else if (value && typeof value === 'object') collectBody(value);
    }
  }
  collectBody(ast);
  if (!ranges.length) continue;
  for (const range of ranges) {
    for (const comment of [...comments].reverse()) {
      if (comment.end <= range[0] && /^\s*$/.test(original.slice(comment.end, range[0]))) range[0] = comment.start;
    }
  }
  const merged = [];
  for (const range of ranges.sort((a, b) => a[0] - b[0])) {
    const last = merged[merged.length - 1];
    if (last && range[0] <= last[1]) last[1] = Math.max(last[1], range[1]);
    else merged.push([...range]);
  }
  let result = original;
  for (const [start, end] of merged.sort((a, b) => b[0] - a[0])) result = result.slice(0, start) + result.slice(end);
  const parsed = acorn.parse(result.replace(/^\uFEFF/, ' '), {ecmaVersion: 'latest', sourceType: 'script'});
  cleanTree(ast);
  if (JSON.stringify(semanticAST(ast)) !== JSON.stringify(semanticAST(parsed))) {
    throw new Error(`Unexpected changes to unrelated JavaScript in ${name}`);
  }
  if (targetRecipe(parsed)) throw new Error(`Owned recipe registration remains in ${name}`);
  fs.mkdirSync(outputRoot, {recursive: true});
  fs.writeFileSync(path.join(outputRoot, name), result, 'utf8');
  report.push({file:name, removedStatements:ranges.length, originalSha256:hash(original), migratedSha256:hash(result)});
}
fs.mkdirSync(outputRoot, {recursive: true});
fs.writeFileSync(path.join(outputRoot, 'migration.json'), JSON.stringify(report, null, 2) + '\n');
console.log(JSON.stringify(report, null, 2));
