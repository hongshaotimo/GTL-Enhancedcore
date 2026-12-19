"""Deterministic migration of player-facing status literals to language keys."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PREFIX = "gtl_enhancedcore.diagnostic."
MESSAGES = {
    "paused": ("机器已暂停", "Machine paused"),
    "power": ("供电不足，请检查能源仓的电压、安培和剩余电量", "Insufficient power: check hatch voltage, amperage and stored energy"),
    "voltage": ("能源仓电压等级不足，无法运行此配方", "Energy hatch voltage is too low for this recipe"),
    "input": ("原料不足，请检查物品、流体和催化剂", "Missing inputs: check items, fluids and catalysts"),
    "output": ("输出空间不足，请清理输出仓或检查 ME 网络", "Output blocked: clear output hatches or check the ME network"),
    "no_recipe": ("未找到可运行的配方，请检查模式、原料和电路", "No runnable recipe: check mode, inputs and circuit"),
    "conditions": ("配方条件未满足，请检查洁净室、温度等要求", "Recipe conditions not met: check cleanroom, temperature and other requirements"),
    "waiting": ("配方正在等待条件恢复", "Recipe waiting for conditions to recover"),
    "amount_overflow": ("配方数量或耗时超出安全范围，本次未扣除原料", "Recipe amount or duration is out of range; no inputs consumed"),
    "modifier_rejected": ("当前仓室或配方设置不支持启动此配方", "Current hatch or recipe settings cannot start this recipe"),
    "start_rejected": ("机器启动条件未满足，请检查仓室状态", "Machine cannot start: check hatch status"),
    "mapping": ("请先在样板编辑器中设置输入和输出", "Set an input and output in the pattern editor first"),
    "sample": ("等待样本与鱼大，请检查输入仓", "Waiting for a sample and Fishbig in the input hatch"),
    "iv_failure": ("任务已暂停，原料和进度已保留；详情见 iv-tasks.jsonl", "Task paused with materials and progress retained; see iv-tasks.jsonl"),
    "iv_legacy": ("有旧版未完成批次，请备份存档并在升级前完成", "An older-version batch is unfinished; back up the world and complete it before upgrading"),
    "iv_retime": ("当前供电下耗时过长，已保留进度，等待供电调整", "Remaining duration is too long at current power; progress retained until supply changes"),
    "iv_lock": ("机器锁定了其他配方，请检查配方锁定开关", "Machine is locked to a different recipe"),
    "iv_catalyst": ("等待本订单的原料或催化剂，请检查样板和共享库存", "Waiting for this order's inputs or catalysts; check the pattern and shared inventory"),
    "iv_parallel": ("现有任务需要更高并行，请恢复原并行仓或电压", "Restore the parallel hatch or voltage required by the active batch"),
    "iv_ae": ("产物已保留，等待 ME 网络连接并供电", "Products retained; waiting for a connected, powered ME network"),
    "iv_exclusive": ("专用样板总成只能连接一台机器，不能绑定代理", "Dedicated buffer must connect to one machine without proxies"),
    "iv_foa": ("请关闭专用样板总成的 FOA 模式", "Turn off FOA mode on the dedicated buffer"),
    "iv_owner": ("总成还有原机器的任务，请先完成或取消退料", "This buffer still has tasks from its original machine; finish or cancel and refund them first"),
    "iv_stock": ("总成中还有旧版库存，请先退回原料", "Return the buffer's older-version stock before enabling dedicated processing"),
    "iv_old_output": ("等待旧版产物回存 ME 网络", "Waiting for older-version products to return to ME"),
    "iv_route": ("样板已更新，请取消并重新提交旧合成计划", "Pattern updated; cancel and resubmit the old crafting plan"),
    "iv_match": ("样板没有匹配配方，请检查配方类型、电路、产物和催化剂", "No matching recipe: check pattern recipe type, circuit, outputs and catalysts"),
    "iv_ambiguous": ("样板匹配了多个配方，请补齐电路或产物；详情已记录到日志", "Pattern matches multiple recipes; add the circuit or outputs. See logs for candidates"),
    "iv_receive": ("本次投料未接收，原料留在 AE；请查看任务日志", "Inputs not accepted and remain in AE; see the task log"),
    "iv_unreadable": ("任务数据暂不可读取，已原样保留；请备份存档并查看日志", "Task data unreadable and preserved unchanged; back up the world and check logs"),
    "iv_queue": ("订单队列已满，等待已有订单完成", "Order queue full; waiting for existing orders"),
    "iv_off": ("新订单已关闭，已有订单继续处理", "New orders disabled; existing orders continue"),
    "iv_changed": ("样板或总成已变化，请重新提交合成计划", "Pattern or buffer changed; resubmit the crafting plan"),
    "iv_pattern_snapshot": ("样板已更换，已接收的订单仍按原配方加工", "Pattern changed; accepted orders still use their original recipes"),
    "iv_cut": ("总成中还有订单，请先完成或取消退料，再剪切", "Finish or cancel and refund this buffer's orders before cutting it"),
    "iv_paste": ("专用总成不能粘贴共享库存或代理绑定", "Dedicated buffers cannot paste shared inventory or proxy bindings"),
    "wireless_owner": ("未绑定无线电网，请由所有者重新放置机器", "No wireless owner; have the owner place the machine again"),
    "wireless_power": ("无线电网电量不足，请检查所属队伍的储能", "Wireless power is insufficient; check your team's stored energy"),
}
REPLACE = {
    "检测到旧版在途批次；请保留存档并在升级前完成该批次": "iv_legacy",
    "重新成型后的剩余耗时超出范围，保留原进度并等待供电调整": "iv_retime",
    "机器已锁定其他配方": "iv_lock",
    "任务配方电压超过当前机器等级": "voltage",
    "任务配方条件未满足": "conditions",
    "等待本单原料或催化剂：请检查样板催化剂和共享物品／流体库": "iv_catalyst",
    "机器启动条件未满足": "start_rejected",
    "当前并行预算低于已启动任务，等待恢复并行仓或电压": "iv_parallel",
    "机器运行条件未满足": "conditions",
    "运行中配方条件或电压未满足": "conditions",
    "等待能源：未扣款，进度未推进": "power",
    "产物保留中：AE 网络未连接或未供电": "iv_ae",
    "专用总成必须独占连接，且不能绑定代理": "iv_exclusive",
    "四件套专用总成请关闭 FOA 模式": "iv_foa",
    "总成仍归属原控制器，请先完成原任务": "iv_owner",
    "请先退回总成中的旧版库存，再启用专用加工": "iv_stock",
    "请等待总成旧产物回存 AE": "iv_old_output",
    "样板路由已更新，请重新提交旧合成计划": "iv_route",
    "样板未匹配本机允许的配方（检查类型、电路、产物和催化剂）": "iv_match",
    "样板匹配多个配方，请补齐产物或电路以消除歧义；候选已记录到日志": "iv_ambiguous",
    "NO_EXCLUSIVE_FORMED_CONTROLLER": "iv_exclusive",
    "BUFFER_ADMISSION_PAUSED": "iv_off",
    "AE_NODE_INACTIVE": "iv_ae",
    "DISPATCH_QUEUE_FULL": "iv_queue",
    "WRONG_BUFFER_OR_SLOT": "iv_changed",
    "PATTERN_CHANGED": "iv_changed",
    "PUBLISHED_PATTERN_MISMATCH": "iv_changed",
}
for name in ("IvRecipeLogic.java", "IvBuffers.java", "IvBufferState.java"):
    path = ROOT / "src/main/java/com/gtl/enhancedcore/common/recipe/iv" / name
    text = path.read_text(encoding="utf-8")
    for old, key in REPLACE.items():
        text = text.replace('"' + old + '"', '"' + PREFIX + key + '"')
    for old, key in {
        "专用任务系统已暂停，请查看 iv-tasks.jsonl：": "iv_failure",
        "任务暂停：": "iv_failure",
        "投料未接收：": "iv_receive",
        "任务数据暂不可读取，已原样保留：": "iv_unreadable",
    }.items():
        text = text.replace('"' + old + '" + failure.getMessage()', '"' + PREFIX + key + '"')
    path.write_text(text, encoding="utf-8")
for locale, index in (("zh_cn", 0), ("en_us", 1)):
    path = ROOT / f"src/main/resources/assets/gtl_enhancedcore/lang/{locale}.json"
    data = json.loads(path.read_text(encoding="utf-8"))
    data.update({PREFIX + key: value[index] for key, value in MESSAGES.items()})
    data["config.jade.plugin_gtl_enhancedcore.machine_diagnostic"] = (
        "机器停机原因" if index == 0 else "Machine failure reason")
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
