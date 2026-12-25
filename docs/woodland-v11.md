# 自然林湖园区 V11

此版替换清单里的 V10，保留自由地皮选项。创建时生成地面、景观、中央传送器和虚拟标记，玩家自行建造机器。原 V9、V10 数据留作研究输入，不迁移旧存档。**目标核心的完整实机验收尚未完成**。当前数据已结合 7.3.67 源码、目标依赖及 6.9.5 测试核心的实机调查。完整名单及复测规则见[机器测量](woodland-v11-measurement.md)。

## 空间与坐标

V9 用 2,816 格边长容纳 217 个机位，前庭和街路形成连续的生产区。V10 增至 4,352 格，新增两个机位，大量空间由林地与湖面填充。V11 用四条轴线把中央广场、生产街区和巨构庭院串联起来。边长 2,688 格，面积较 V10 减少 61.85%，较 V9 减少 8.88%。以街段为单位递归切分，按完整投影确定庭院宽度、入口长度及建筑尺度。各组保留工艺邻接，局部短街贯通两侧道路。

|方向|街区主题|轴线终点|专用机位|
|---|---|---|---:|
|北|蒸汽、能源与航天|星璇号空间站|54|
|东|精密制造与计算|进阶质量发生器|52|
|南|生物与化工|因果重构终端|55|
|西|矿物处理与冶金|恒星终极物质锻造工厂|59|

- 北为 −Z，东为 +X。地面矩形为闭区间，范围 −1344 至 1343。布局的 Y 相对地表，默认世界地表 Y = −53。主控的世界高度等于地表加 controller[1]，独立机位的预留底面从 elevation + 1 开始。最高辅助框相对高度 332，默认世界 Y = 279。
- AE 地面 X/Z 均为 −80 至 79，中心传送器位于 (0, −52, 0)，到达点在 (0, −52, 3)。地下相对 −8 至 −1 设底板、支撑与照明，内部六层共 145,896 格空气。四座工坊共接收 99 个小型机种的检索请求，工坊内由玩家自行排布。
- 220 个独立机位分为前期 69、中期 62、后期 89。12 处架高位置以环形基座、水池与栈桥组织地面。另有 240 个模块标记。每个模块沿宿主坐标系旋转，前向和顶向分开存储。方向固定的主机使用北向，太虚浊化阵朝下、顶向朝北。
- 北翼按 GTLAdditions 3.6.12Custom_SubSpace 的结构布置一座亚空间航道枢纽工业集群，替代旧猎光号的两处预留。主控朝东，主方块世界坐标为 (−397, −2, −1127)。144 个卫星工厂座已随主控旋转。旧 ID 和隐藏的 HUB 仅供检索。
- CSV 的目标序号从 1 开始，仅用于人工查阅。网络传送索引从 0 开始，由服务端按预设身份查表。模块沿用宿主前庭。末列在主控行表示检索关联 ID，包含旧名与下属模块，在模块行才表示同座替换选项。共享行只列工坊边界与到达点。图上浮空编号是独立的方位索引。

## 维护入口

|职责|文件和约束|
|---|---|
|证据|[measure.py](../tools/woodland/v11/measure.py) 和 [bounds.json](../tools/woodland/v11/bounds.json) 维护主控局部坐标、结构、模型、等级与槽位来源。变更结构后先处理测量差异。|
|选址|[districts.json](../tools/woodland/v11/districts.json) 维护四翼六组，键顺序决定旋转。[districts.py](../tools/woodland/v11/districts.py) 读取旧清单中的数量、主题与阶段，另加入 ME 矿石处理中心和超维蒸汽烤箱。共用 [plan.py](../tools/woodland/plan.py) 的几何运算。新增机种需显式判断是否作为主控、模块、别名或共享设备。共享尺寸超限会中止生成。|
|地面与建筑|[grounds.py](../tools/woodland/v11/grounds.py) 生成路网、岛屿、水面和地下室。[architecture.py](../tools/woodland/v11/architecture.py) 与 [furniture.py](../tools/woodland/v11/furniture.py) 处理庭院、铺装、门架、塔楼、灯具及树列。常驻装饰使用普通方块。|
|入口与存档|[清单](../src/main/resources/data/gtl_enhancedcore/worldgen/campus_presets.json) 指向四份 V11 数据。FileCampus 和 CampusPlanAccess 负责对应机位、模块、检索及到达点。PersonalPlotWorlds 按同一入口进入。资源及几何指纹用于预设隔离。|
|区块与地图|CampusGroundMap 按列读取 WLG1 地面表，按区块索引框架。CampusScene 按 16 × 16 范围索引建筑并延迟计算顶面颜色。PlotPreviewRaster 和 CampusMapImage 共用投影。PlotPreviewRenderer 的 CPU 缓存可回收，动态纹理由界面管理。CampusPlanScreen 在规划底图上绘制已探索区域，搜索依赖 CampusPlotSearch，拼音需要 PinIn 词典。|

## 生成和回归

从项目根目录执行，避免 Python 优化模式。验证环境为 Python 3.12.10、NumPy 2.4.5、SciPy 1.17.1、Pillow 12.2.0、zstandard 0.25.0、zlib 1.3.1 及 JDK 21。地面文件固定 gzip 时间戳，若压缩库版本引起字节差异应同时核对解压数据。请勿把 Git 换行转换应用到二进制地图。离线测量使用已有 SHM 与 GTCEu 记录，可在不启动客户端的情况下复验。

```sh
python -B tools/woodland/v11/measure.py --check
python -B tools/woodland/v11/measure_test.py -v
python -B tools/woodland/v11/generate.py --check
python -B tools/woodland/v11/preview/check.py
python -B tools/woodland/v11/export.py
python -B tools/woodland/v11/verify_runtime.py --persistence
```

- 删除生成指令中的 `--check` 可重建四份资源。建议先用 `--output build/woodland-v11/check` 生成临时文件，再用预览和 CSV 脚本的 `--worldgen build/woodland-v11/check` 复核。生成器在写出前会阻止重叠、道路断开、机位越界、无净空的入口和无法抵达的前庭。默认 CSV 写入 `build/woodland-v11/positions.csv`。
- 深度复测和完整客户端数据导入见[测量说明](woodland-v11-measurement.md)。生成、比对和导表应使用同一份 `--runtime` 输入，测量状态不同会触发资源差异。在目标环境验收前不得将历史暂估改为实测。确认新增或退役 ID 后同步更新清单、分区、相关回归常量和中英文翻译。
- Java 脚本使用 JAVA_HOME 或 PATH 和本地 Gradle 依赖缓存。默认输出 `build/reports/woodland-v11/`，包含逐格图和汇总。脚本不代替 Gradle 全套测试。具备[锁定依赖](../gradle/local-dependencies.json)和完整源码后，运行 `./gradlew --offline --no-daemon verifyLocalDependencies build`。构建的 check 包含 regressionTest、campusMaterialRegistryTest 和 shellFootprintTest。先阅读[快照说明](../SOURCE_SNAPSHOT.md)。
- 复现 12 个离线视角见[预览说明](../tools/woodland/v11/preview/README.md)。预览光照、反射和雾为模拟，不能证明机器成型或光影性能。

## 独立游戏验收

仅使用匹配目标构建的核心、审计辅助包和授权的隔离测试目录。保留加载版本证据。每次启动前检查副本 options.txt，主音量必须只有一行 `soundCategory_master:0.0`，缺失、重复或非零均停止。下列入口均应使用新的测试目录名，避免复用玩家存档。

1. `tools/natural_woodland_client.py` 的 `--survey` 在标题界面导出全量定义。默认检查 12 个园区视角及地图。按需用 `--sample 'gtceu:electric_blast_furnace#1'` 在新建的审计世界中试装。主控序号和模块序号均从 1 开始。若需同时试装模块，加上宿主并另传相应的 `--sample 工作机ID#1/slot-1`。放置前校验 `woodland-markers.json` 中的位置、ID、槽号、方向和尺寸。原生预览有时放置多余维护仓或遗漏输入输出仓，审计器只在独立试装世界按该位置的原生候选更换，变更以 `WOODLAND REPAIR` 记录。研究站在示例装配中采用 GTCEu 注册的独立计算仓、能源仓与维护仓。每个样本须核对 `woodland-samples-result.json` 中的 formed 值，模块成型后还需单独检查主机连接。审计样本与玩家新建园区分离。
2. `tools/campus_search_client.py` 检查三种分辨率的创建器与地图检索。另需真实服务器核对权限、冷却、跨维传送、定位光束、便携绑定、重进和区块重载。
3. `tools/woodland_save.py` 用于专门的装配审计世界。依次复核升级、替换模块、竖向和朝向固定的结构、动态外沿、普通及光影环境。不得将审计存档作为玩家预设发布。
