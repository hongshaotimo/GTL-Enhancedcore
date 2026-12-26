# 自然林湖园区 V11 机器测量

## 证据边界

本次以 `6628fb0` 的 7.3.67 源码快照预排。**目标版客户端的全量注册、现场装配和显示仍待验收。** [SOURCE_SNAPSHOT.md](../SOURCE_SNAPSHOT.md) 记载 7.3.64 基础快照仍缺 327 条原始 Java 源文件路径，后续版本采用增量更新。此次没有取得该记录对应的 7.3.67 运行核心，无法据源码快照确认可从零重现它。

[依赖清单](../gradle/local-dependencies.json) 指定的 GTCEu 1.20.1-1.4.4、[GTLCore 1.2.3.4-fix1](https://github.com/GNSW/GTLCore/releases/tag/version-1.2.3.4-fix1) 和 [GTLAdditions 3.6.12Custom 的 SubSpace 包](https://github.com/Dragonators/GTLAdditions/releases/tag/v3.6.12Custom) 已核对。三者与 Enhancedcore 6.9.5 测试包一起运行过，版本和 SHA-256 见 [A2 交叉记录](../tools/woodland/v11/survey_crosscheck_695.json)。可选替换的生效范围仍取决于实际加载的核心、配置和外部机器工厂。

[逐 ID 依据](../tools/woodland/v11/bounds.json) 共有 300 个定义，含共享、模块及保留注册的旧定义。以 [历史调查](../tools/woodland/survey.json) 的 298 条为起点，加入 `gtl_enhancedcore:me_ore_processing_center` 和 SubSpace 的 HUB、Nexus，移除 `gtladditions:light_hunter_space_station`。四种卫星沿用原 ID，重新测量。与历史调查同 ID 的定义中，67 条主控相对结构边界有变化。按 `structureSource` 分为五类。

|来源|数量|口径|
|---|---:|---|
|`grid`|32|Enhancedcore 注册类的 32 个多方块字段与当前结构资源核对|
|`replacement-candidate`|84|当前源码附带的外部替换网格。是否启用仍受配置、外部机器工厂和谓词影响|
|`stock-bytecode`|64|GTCEu 原始工厂字节码。共提取 67 项，其中 3 项同时有当前替换网格|
|`subspace-grid`|6|目标 SubSpace 包中的 HUB、Nexus 和四种卫星的工厂、网格与模块布局|
|`cross-checked-6.9.5`|114|与 A2 的 91 个 `gtceu` 和 23 个 `gtladditions` 定义交叉核对，仍需在 7.3.67 核心复测|

按 ID 查找 `tierSource` 和 `seatSource` 可单独核对升级与模块证据。部分外部机器沿用历史朝向候选，缺少朝向属性的 14 项按固定北向保守处理。当前机器实际允许的旋转方向应再由完整客户端确认。

## 复查步骤

从仓库根目录执行。常规检查需要 Python 3.10 以上和 NumPy，直接读取随仓库保存的证据，无需 A2 原始目录。Windows 下可用 `-B` 避免生成 Python 字节码缓存。

```sh
python -B tools/woodland/v11/measure.py --check
python -B tools/woodland/v11/measure_test.py -v
```

用 JDK 21 的 `javap` 和 `libs/gtladditions-3.6.12Custom_SubSpace.jar` 可单独复查 SubSpace。深度检查还需要 Python `zstandard`、完整模型资源和 `libs/gtceu-1.20.1-1.4.4.jar`。两个原始 JAR 的 SHA-256 分别由 [SubSpace 锁文件](../gradle/gtladditions-lock.json) 和 [GTCEu 字节码提取记录](../tools/woodland/v11/survey_gtceu.json) 核对。

```sh
python -B tools/woodland/v11/measure_subspace.py --check
python -B tools/woodland/v11/measure.py --deep --check
```

`--check` 只读比对。省略它时，常规测量更新 `bounds.json`，深度测量还重写 `survey_gtceu.json`、[模型测量记录](../tools/woodland/v11/survey_mesh.json) 和 [SubSpace 测量记录](../tools/woodland/v11/survey_subspace.json)。单元测试对导入边界的检查使用合成样本。

### A2 混合客户端交叉检查

隔离客户端 A2 使用 Minecraft 1.20.1、Forge 47.4.16、Enhancedcore 6.9.5 测试包、上述三个目标依赖、gt_shanhai 5.0.0 和审计辅助包。通配请求导出 367 个注册定义，含 217 个 `gtceu`、51 个 `gtladditions`、31 个 `gtl_enhancedcore`、68 个 `gt_shanhai`。导出状态为 `PASS`，失败项为空。**导出后客户端崩溃**，`FormedPreviewSceneMixin` 的 `enhanced$configureFormedModel` 注入检查为 0/1，引发 `InjectionError` 和 `MixinTransformerError`。这次结果只支持注册定义对照，不能证明目标版进入世界、成型或渲染成功。

- 300 个定义与 A2 共有 299 个 ID。A2 没有 ME 矿石处理中心，另有 68 个 `gt_shanhai` 定义。共有 ID 中，63 条结构边界、72 条模型字段（含一方缺失）、3 组升级和 1 组模块有差异。这些字段可能属于同一机器。严格导入会拒绝这份导出。
- 114 项依据逐一比较 `bounds`、`facings`、`key`、`name`、`modules`、`tiers`、`model` 七个字段，全部一致。[校验工具](../tools/woodland/v11/measure_crosscheck.py) 固定原始导出及筛选后数据的摘要，核对通配请求、检查结果、6 个 JAR 的 SHA-256 和加载状态 `DONE`。仓库只保存该子集和环境摘要。
- SubSpace 六个定义的结构边界一致。HUB 和 Nexus 共 156 个座位的模块 ID、主控位置、正面、顶面和边界逐项一致。A2 未给出 Nexus 的独立模型包络，仍按渲染布局扩边。

下面用 `audit/a2` 代指留存的原始运行目录。第一条命令还需要原始 `survey-input.json`、`survey-checks.json`、`mods/` 和 `logs/latest.log`。第二条可用于其他完整导出的只读差异检查，不会替换离线输入。

```sh
python -B tools/woodland/v11/measure_crosscheck.py audit/a2/survey.json --check
python -B tools/woodland/v11/measure.py --compare-runtime audit/a2/survey.json
```

### 目标版全量复测

具备匹配依赖及完整审计客户端时，使用 [NaturalWoodlandSurvey](../src/audit/java/com/gtl/enhancedcore/audit/NaturalWoodlandSurvey.java)。它在客户端主菜单读取游戏目录的 `natural-woodland.marker` 和 `survey-input.json`，全量请求为 `["*"]`。需启用 `-Dgtl.enhancedcore.naturalWoodlandSurvey=true`。保留该目录的导出与同次运行的 `survey-checks.json`，同时记录所加载的模组版本、散列及替换配置。以下命令中的路径仅作示例。

```sh
python tools/woodland/v11/measure.py --runtime audit/target/survey.json
python tools/woodland/v11/generate.py --runtime audit/target/survey.json --output build/woodland-v11/measured
python tools/woodland/v11/generate.py --runtime audit/target/survey.json --output build/woodland-v11/measured --check
```

`load_survey(runtime)` 读取全量结果，要求状态为 `PASS`、数量一致、无失败项。缺失或新增 ID、等级断档、错误模块数、无效朝向和重复模块位置都会中止导入。新 ID 先确定专属、共享、升级或模块归属，再调整清单与分区。运行时数据替换历史测量值，并与当前网格、升级及视觉包络取并集。`measure.py --runtime` 不写离线文件，`generate.py --runtime … --check` 比对全套预制资源。导出本身没有包含模组散列，故成功导入也不能替代版本核验。

## 坐标、升级与模型

空间数组使用相对于主控的闭区间 `[minX,minY,minZ,maxX,maxY,maxZ]`。默认北向、顶面向上、不镜像。网格从控制符反算偏移，普通机型按 LEFT、UP、FRONT 取轴。装配线、超长可重复段、中子活化器和太虚浊化阵等使用各自规则。太虚浊化阵以正面朝下、顶部朝北为起点旋转。地面偏移由最终包络的三个最小坐标取反得到，不能用几何中心代替主控。

|机型|已查等级|末级方块宽 × 高 × 深|依据|
|---|---:|---|---|
|核聚变系列|0–5|39 × 31 × 29|FusionSeriesPattern|
|压缩核聚变系列|0–5|75 × 53 × 66|CompressedFusionSeriesPattern|
|纳米锻炉系列|0–4|81 × 137 × 77|nano_forge_series.stages.gz|
|ME 矿石处理中心|0–5|129 × 69 × 133|OreWorks 和 OreCenterShell|
|宇宙之心|0–3|198 × 234 × 231|A2 核对 0–3 级，7.3.67 待复测|
|异星化工复合体|0–3|87 × 49 × 87|A2 核对 0–3 级，7.3.67 待复测|

102 个候选有独立模型包络。模型来源涵盖 Site、Contacts、Shell 和渲染器中的边界声明，另由 [measure_mesh.py](../tools/woodland/v11/measure_mesh.py) 抽取 64 份 SHM 刚体及形变场和 5 种煅炉模块的模型、接触数据。关键帧采样不覆盖所有帧间插值、着色器位移和粒子。电梯缆绳延伸至相对高度 16,379 和 24,571，保留完整水平投影，机位可建高度按结构与机座计。缆绳在世界高度以外的渲染效果须进客户端检查。

### 模块座位

10 个载体定义共 252 座，含旧 HUB 的 12 座。这里按定义计数，园区实际排位另计。236 座可由源码或目标包复核，13 座标为 `cross-checked-6.9.5`，其余 3 座的 `seatSource` 仍为 `historical-only`。

两代太空电梯的 8 和 56 个接口均用当前网格的 Q 点核对，连接点位于模块主控后方两格、下方两格。二代的 `(±21,0,2)` 应朝南，`(±21,0,4)` 应朝北。伪神之煅炉用 ThronePlan 核对 16 座，五种模块的结构均为 15 × 17 × 15，横向中心距 19，空隙 4 格。SHM 实体与 CTV1 接触掩模在 289 个采样点内没有跨座实体交叠。ThroneShell 视觉包络有 12 对相交，覆盖跨座连线，已归入主机。

`molecular_assembler_matrix` 的 1 座、`biosphere_iii` 的 8 座和 `recursive_reverse_array` 的 4 座已纳入 A2 的 114 项记录。`suprachronal_assembly_line` 的 2 座和 `arcanic_astrograph` 的 1 座沿用历史记录。所有载体仍需在目标版实际装配。

### SubSpace 网格和模型

[提取工具](../tools/woodland/v11/measure_subspace.py) 通过字节码核对 `MultiBlockMachine`、`MultiBlockStructure`、控制器预览、`LegacyMachineCreativeTabEvents` 和 `NewMultiBlockMachineController`。目标包移除了猎光号空间站。HUB 和 Nexus 显示名相同，旧 HUB 仍注册并在创造栏隐藏，保留定义供旧存档识别，不另排机位。新控制器配方对应 Nexus 和四种卫星。

- 从 `assets/gtladditions/structures/multiblock/` 的 GTLASB3 数据还原轴置换和行字典，按工厂的 LEFT、UP、BACK 计算边界。Nexus 的北向方块范围为 `[-134,-22,-34,177,268,286]`，即 312 × 291 × 321。四种卫星的北向范围均为 `[0,-4,0,0,2,2]`，即 1 × 7 × 3。
- `assets/gtladditions/subspace_nexus/structure.json` 以东向给出偏移，转至北向时采用 `(x,y,z) → (z,y,-x)`，同步旋转正面。144 个座位在预览中按 MK-1 至 MK-4 循环，每种 36 座。逐格比对 3,024 格，144 个 A 对应主机 N，288 个 C 对应 G，其余主控和 B 对应空位。各座位均在主机内，座位之间没有方块包围盒交叠。
- `SubspaceNexusLayout.point` 在北向把 `(u,v,w)` 映射到 `(22-u,w-31,131+v)`。按 `NexusBounds` 的六个平台、中心距 134 和半宽 39.6 计入水平投影，X 两侧各扩 18 格至 `[-152,-22,-34,195,268,286]`。合并后为 348 × 291 × 321，转 90° 为 321 × 291 × 348。向上光束和瞬时闪光超出可建结构范围，未作为永久机位高度或占地。粒子、遮挡和运行负荷仍需实机检查。

## 旧版交叉检查

以下仅保留历史差异，不能证明目标版的实际结构。

1. 仓库旧清单 [planned_campus_runtime_inventory.json](../tools/fixtures/planned_campus_runtime_inventory.json) 的 GTLCore 是 1.2.3.2-fix4，GTLAdditions 是 3.3.1Custom。对当前 114 项按 `size` 和 `groundOffset` 还原六个边界，有 102 项相同、7 项不同、5 项缺失。详见 `olderInventory`。
2. 切换 SubSpace 之前按旧清单的 119 项只读检查 GTLCore 1.2.3.4 和 GTLAdditions 3.6.10Custom-fix3 的旧 JAR。GTLCore 的静态 FactoryBlockPattern 字节码和常量池可比对 70 个候选，65 个的三轴尺寸、主控候选处唯一字符吻合。GTLAdditions 的 17 份 GTLASB3 网格对应 23 个候选，按轴排列、行字典和工厂方向还原后 23 个均吻合，包含宇宙之心、异星化工复合体、猎光号空间站及卫星。合计 88 项相符，5 项不同，26 项未取得可比静态结构。这只查了整格范围和标志，不能确认等级转换、模块安装或运行时替换。

第二项的差异包括上游退役定义 `nano_core`、`nano_forge_1` 至 `nano_forge_3`，以及 `dimensionally_transcendent_steam_oven`。后者的旧 GTLCore 静态网格仅 3 × 3 × 3，两份历史导出均为 33 × 24 × 33，A2 导出也为 33 × 24 × 33。保留较大预排并等待目标环境复核。该项旧 JAR 静态检查未加载游戏类，未修改任何实例。
