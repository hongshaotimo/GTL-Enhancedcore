/** Execute the instance's complete Lens_module recipe block against a read-only recording builder. */
const fs = require('node:fs');
const vm = require('node:vm');

const [, , script, output] = process.argv;
if (!script) throw new Error('Usage: node tools/audit_lens_module.js <instance script> [report.json]');
const source = fs.readFileSync(script, 'utf8');
const begin = source.indexOf('// ================= 透镜模块特殊机器配方');
const end = source.indexOf('// ================= 离心机：重顺磁残留物', begin);
if (begin < 0 || end < 0) throw new Error('Lens_module block boundaries were not found');
const recipes = [];
let assertions = 0;
function check(value, message) {
    assertions++;
    if (!value) throw new Error(message);
}
const tiers = ['ULV', 'LV', 'MV', 'HV', 'EV', 'IV', 'LuV', 'ZPM', 'UV', 'UHV', 'UEV', 'UIV', 'UXV', 'OpV', 'MAX'];
const GTValues = Object.fromEntries(tiers.map((tier, index) => [tier, index]));
GTValues.VA = [7, 30, 120, 480, 1920, 7680, 30720, 122880, 491520, 1966080,
    7864320, 31457280, 125829120, 503316480, 2013265920];
function builder(type, id) {
    const recipe = { type, id, inputs: [], fluids: [], outputs: [], outputFluids: [], catalysts: [], data: {} };
    recipes.push(recipe);
    const methods = {
        circuit: value => { recipe.circuit = value; },
        duration: value => { recipe.duration = value; },
        EUt: value => { recipe.eut = value; },
        itemInputs: (...values) => { recipe.inputs.push(...values.flat()); },
        inputFluids: (...values) => { recipe.fluids.push(...values.flat()); },
        itemOutputs: (...values) => { recipe.outputs.push(...values.flat()); },
        outputFluids: (...values) => { recipe.outputFluids.push(...values.flat()); },
        notConsumable: value => { recipe.catalysts.push(value); },
        addData: (key, value) => { recipe.data[key] = value; },
        cleanroom: value => { recipe.cleanroom = value; },
    };
    const proxy = new Proxy({}, { get: (_target, method) => {
        if (!(method in methods)) throw new Error(`Unknown builder method ${method}`);
        return (...values) => { methods[method](...values); return proxy; };
    }});
    return proxy;
}
vm.runInNewContext(source.slice(begin, end), {
    GTValues, CleanroomType: { CLEANROOM: 'cleanroom' },
    ServerEvents: { recipes: callback => callback({ recipes: { gtceu: new Proxy({}, {
        get: (_target, type) => id => builder(type, id),
    }) } }) },
}, { filename: script, timeout: 1000 });

const ids = new Set();
const groups = {};
for (const recipe of recipes) {
    check(!ids.has(recipe.id), `Duplicate recipe ID ${recipe.id}`);
    ids.add(recipe.id);
    check(recipe.id.startsWith('lens_module:'), `Unexpected namespace ${recipe.id}`);
    check(Number.isInteger(recipe.circuit) && recipe.circuit >= 0 && recipe.circuit <= 32, `Invalid circuit ${recipe.id}`);
    check(Number.isInteger(recipe.duration) && recipe.duration > 0, `Invalid duration ${recipe.id}`);
    check(Number.isSafeInteger(recipe.eut) && recipe.eut > 0, `Invalid power ${recipe.id}`);
    check(recipe.inputs.length > 0 && recipe.outputs.length > 0, `Missing material or product ${recipe.id}`);
    const group = recipe.id.split(':')[1].split('/')[0];
    groups[group] = (groups[group] || 0) + 1;
    for (const item of [...recipe.inputs, ...recipe.outputs, ...recipe.catalysts]) {
        check(typeof item === 'string' && /^(?:[1-9][0-9]*x )?[a-z0-9_.-]+:[a-z0-9_/.-]+$/.test(item),
            `Invalid item ${item} in ${recipe.id}`);
    }
    for (const fluid of [...recipe.fluids, ...recipe.outputFluids]) {
        check(typeof fluid === 'string' && /^[a-z0-9_.-]+:[a-z0-9_/.-]+ [1-9][0-9]*$/.test(fluid),
            `Invalid fluid ${fluid} in ${recipe.id}`);
    }
    check(!recipe.inputs.some(item => item.includes('programmed_circuit')), `Circuit consumed as material ${recipe.id}`);
    if (recipe.type === 'laser_engraver') {
        check(recipe.inputs.length + recipe.catalysts.length + 1 <= 2,
            `Hidden laser input beyond the two visible item slots: ${recipe.id}`);
    }
}
for (const [group, count] of Object.entries({ focus: 12, precision: 6, laser: 16, nano: 5, photon: 5, lens_replace: 7 })) {
    check(groups[group] === count, `Recipe group count changed: ${group}`);
}
for (const [id, circuit, amount] of [['mpic_wafer', 21, 32], ['ilc_wafer', 29, 64]]) {
    const recipe = recipes.find(candidate => candidate.id === `lens_module:laser/${id}`);
    check(recipe !== undefined, `Missing ${id}`);
    check(recipe.circuit === circuit && recipe.eut === 122880 && recipe.duration === 1, `Recipe settings changed: ${id}`);
    check(recipe.inputs.length === 1 && recipe.inputs[0] === 'kubejs:taranium_wafer', `Extra consumed material in ${id}`);
    check(recipe.outputs.length === 1 && recipe.outputs[0] === `${amount}x gtceu:${id}`, `Output changed: ${id}`);
}
const report = { script, assertions, recipes: recipes.length, groups, registeredRecipes: recipes,
    verificationBoundary: 'Executed script builders and checked declarations; no Minecraft registry or machine was started.' };
if (output) fs.writeFileSync(output, JSON.stringify(report, null, 2) + '\n', 'utf8');
console.log(`Lens_module audit passed: ${assertions} checks, ${recipes.length} recipes`);
