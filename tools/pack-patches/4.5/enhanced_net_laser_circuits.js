// priority: 40
// GTMAdvancedHatch fix11 的同方向两条路线用料相同。电路 1 选 OpV 最高电流，2 选 MAX 67108864A。
// 只在映射后的成对配方仍冲突时区分。保留物料、流体、时长、能耗和产物。
ServerEvents.recipes(event => {
    // MAX 原料最初为 GTMThings 无线仓，生成最终配方时才会映射为同一电网仓。
    // 复用核心的实际替换规则，仅比较映射结果，不提前改写原物料。
    const GridRecipes = Java.loadClass('com.gtl.enhancedcore.common.recipe.GridEnergyHatchRecipes')
    const prefix = 'gtmadvancedhatch:assembler/net_laser_'
    function load(direction, side, suffix) {
        let matched = null
        const id = prefix + direction + '_hatch_' + suffix
        const output = 'gtmadvancedhatch:' + suffix + '_net_laser_' + side + '_hatch'
        const base = 'gtmadvancedhatch:opv_67108864a_net_laser_' + side + '_hatch'
        event.forEachRecipe({ type: 'gtceu:assembler', id: id }, recipe => {
            if (recipe.removed) return
            const resolved = GridRecipes.rewrite(recipe.getOrCreateId(), recipe.json)
            if (!resolved) return
            const json = JSON.parse(String(resolved))
            const items = json.inputs && json.inputs.item
            const outputs = json.outputs && json.outputs.item
            if (!Array.isArray(items) || items.length !== 4 || !Array.isArray(outputs) || outputs.length !== 1) return
            const result = outputs[0].content
            if (!result || !result.ingredient || result.ingredient.item !== output || result.count !== 1) return
            if (!items.every(i => i.content && i.content.type === 'gtceu:sized' && i.chance === i.maxChance)) return
            if (!items.some(i => i.content.count === 16 && i.content.ingredient && i.content.ingredient.item === base)) return
            matched = { recipe: recipe, inputs: resolved.getAsJsonObject('inputs') }
        })
        return matched
    }
    function separate(direction, side) {
        const opv = load(direction, side, 'opv_2147483647a')
        const max = load(direction, side, 'max_67108864a')
        if (!opv || !max || !opv.inputs.equals(max.inputs)) return
        ;[opv, max].forEach((entry, i) => {
            const inputs = JSON.parse(String(entry.recipe.json)).inputs
            inputs.item.push({
                content: { type: 'gtceu:circuit', configuration: i + 1 },
                chance: 0, maxChance: 10000, tierChanceBoost: 0
            })
            entry.recipe.merge({ inputs: inputs })
        })
    }
    separate('input', 'target')
    separate('output', 'source')
})
