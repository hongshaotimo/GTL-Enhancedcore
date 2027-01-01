
# 4.4 → 4.5 整合包配方最小增量

核心源码仓不跟踪 `pack-config`。本目录包含两份通过 4.5 本机验收的配方增量，不包含完整整合包脚本及玩家配置。

- 保留原有 2,141 条金属零件及 289 条原生导线/管道回炉规则；移除 8 条错误收录的非金属路线（玻璃、蜂巢块、PVB、蜡）。
- 新增 `enhanced_net_laser_circuits.js`，仅在实际映射后输入完全相同的四个 OpV/MAX 电网激光靶仓与源仓配方中增加非消耗电路（OpV 1、MAX 2）。原料、时间、耗能与产物不变；相关旧 AE 样板需要补对应电路。

用原始 4.4 的 `kubejs/server_scripts/enhanced_rule_edits.js` 在独立空目录生成两份脚本：

```powershell
python tools/pack-patches/4.5/apply.py <4.4的enhanced_rule_edits.js> <新的输出目录>
```

脚本严格校验原 SHA-256 和成品 SHA-256。不改实例、不覆盖已有目录。生成文件可另行备份后放入目标实例的 `kubejs/server_scripts`；只替换旧的已匹配文件及新增激光脚本。已有自定义脚本不符合摘要时拒绝自动变更，先人工合流。不要覆盖其余 41 份脚本或任务配置。

