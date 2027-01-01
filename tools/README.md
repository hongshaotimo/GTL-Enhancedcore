# 工具索引

本目录是维护源码，不是整目录可删除的临时产物。工具输出统一落入 `_audit/<主题>-<日期>/` 或 `_work/<主题>-<日期>/`，收尾清理实例副本。

| 用途 | 入口 |
|---|---|
| 构建与部署 | 普通构建不部署。仅显式指定 `--deploy` 才会在检查通过后替换目标实例中的核心。两种用法见[构建说明](../README.md)。 |
| 修改模组版本 | 根 version.bat → set-version.ps1 |
| 成品/依赖/Mixin/语言/注册审计 | `audit_artifacts.py` 默认全量检查。`--namespace-only` 检查类归属、园区、结构加载和特殊几何，`--resources-only` 再核对语言和打包资源等。 |
| 文件预设材质/创建构造 | Gradle `campusMaterialRegistryTest`（完整build自动执行）；真实注册表逐材质解析及`PlotChunkGenerator`构造，无客户端/世界 |
| 文档与交接检查 | 在仓库根运行 `python -B -X utf8 tools/check_docs.py`。检查也要求内部规则、日志和交接文档，公开快照缺少这些输入时会返回非零退出码。 |
| 第三方结构误用主机排查 | controller_candidates_client.py --name <新名> --core <核心JAR> --helper <audit-runtime JAR>；标题页遍历全部注册谓词，命中自机填壳时核对真实预览，不开玩家世界 |
| Lens_module实例KJS配方声明/隐藏输入检查 | [audit_lens_module.js](audit_lens_module.js)，传入KJS脚本及可选JSON报告路径；不启动游戏 |
| 模组图标重绘 | ../_tools/make_mod_branding.py；来源与启动器限制见 [说明](../docs/模组图标与启动器.md) |
| 工业园结构覆盖/标牌 | generate_planned_campus_catalog.py --check、test_planned_campus_catalog.py、generate_campus_sign_labels.py --check；更新清单用--inventory运行期JSON |
| 预制维度机器机位TXT | export_campus_machine_positions.py；五列含数量/包络尺寸/占地，导出当前三模板与历史四身份，电压为规划等级；默认写根目录导出文件夹 |
| 石英工厂目录/冻结布局/验收 | generate_factory_campus_program.py --check、generate_factory_campus_layout.py --check；factory_campus_client.py --name <新名> --core <JAR> --helper <audit-runtime>，隔离真实三尺寸与局部新世界 |
| 工业园真实UI/世界 | planned_campus_client.py --name <新名> --core <JAR> --helper <audit-runtime>；--inventory-only全注册标题清点，--ui-only不建世界；不读玩家世界 |
| 传送器搜索/清晰地图GUI | campus_search_client.py --name <新名> --core <JAR> --helper <audit-runtime>；三尺寸、拼音全拼/首字母/输入/循环/缓存/滚轮；预览与合成会话，不开玩家世界 |
| 私人维度管理验收 | personal_plot_management_server.py / personal_plot_management_client.py --name <新名> --core <核心JAR> --helper <audit-runtime>；专服四JVM创建/删除/重建/重启、标题页三尺寸UI与机器探针；不读玩家存档 |
| 巨构资源与材质生成 | import_*.py、generate_*.py、structure_design/；输入看对应脚本 |
| 三台巨构特效GPU验收 | celestial_effects_client.py --name <新名> --core <核心JAR> --helper <audit-runtime>；标题页真实BER、4朝向/门控/四视角三时刻36图/完整日志；不读玩家世界，保留回执后自动清临时实例 |
| 星图黑屏/眼共享状态回归 | celestial_state_client.py --name <新名> --core <核心JAR> --helper <audit-runtime>；44场景/真实deferred entry人工flush/GL状态/后继绘制与准星；astrograph_world_client.py同参数在全新隔离世界验16场景真实光影off/on/off、进出范围及资源重载，禁止指向玩家世界 |
| 结构/场效离线检查 | test_megastructure_import.py、test_structure_upgrades.py、validate_black_hole.py、validate_stellar_forge.py |
| 隐藏结构方块审查/复现 | hidden_structure_geometry.py 自测；hollow_structures.py、native_hidden_structures.py 用 --check 核对、--write 生成；原始导入资源保留，谓词证据见 hidden_structure_bindings.json |
| 隔离运行/性能检查 | audit_runtime_validation.py、iv_runtime_validation.py、functional_*.py、benchmark_chunks.py |
| 帧时间补丁加载检查 | frame_pacing_client.py；独立隐藏Forge标题页验证实际Mixin及CSV/JFR收尾，不开世界，不代表FPS验收 |
| 多方块结构翻页 | preview_navigation_client.py --name <新名> --core <JAR> --helper <audit-runtime>；隔离新世界、真实JEI按钮/刷新/三尺寸/快翻/材料/关闭；追加--material-audit和--audit-root _audit/<本轮主题>可验PR6候选/显示/全屏/三维选择，未读玩家存档 |
| AE/预览/Bloom/结构性能边界 | performance_client.py；--core/--helper/--name，--lang en_us或zh_cn；隔离新世界及真实JEI/截图，不读取玩家存档；不代表后期FPS验收 |
| 待机配方/IV空订单 | idle_recipe_client.py --name <新名> --core <核心JAR> --helper <audit-runtime JAR>；隔离标题页合成server-side世界，实际RecipeLogic/两IV引擎，20tick负缓存/订阅恢复/燃料/新订单；不开玩家存档，不代表TPS或真实材料EU结算 |
| 电力多方块恢复与巨型JEI | formation_client.py --core <JAR> --helper <audit-runtime JAR> --name <新名>；隔离新世界、生产配方tick、真实仓口/NBT BE重建/三态截图及退出日志；不读玩家存档 |
| 结构区块/世界卸载事件 | structure_event_client.py --core <JAR> --helper <audit-runtime JAR> --name <新名>；真实Forge总线/隔离新世界，不读取玩家存档 |
| 大额处理提料/原生long批次 | processing_dispatch_client.py --name <新名> --core <JAR> --helper <audit-runtime> --native；--baseline验证旧行为，--visual验证真实机器GUI/共享Jade组件三尺寸；标题页合成夹具，不开玩家世界 |
| 强加载保存标记清点 | forced_chunk_inventory.py --world <存档> --output <存档外JSON>；只读FTB标记与区域坐标，不开世界/改票据，不是实时加载数 |
| 客户端内存调查 | memory_client.py；只读已关闭FTB备份、隐藏独立窗口，无桌面输入；参数/专用helper见 `_audit/memory-investigation-20261014/runtime/README.md` |
| 实服探针与场景脚本 | audit_*.js、iv_*.js、processing_*.js、pattern_generator_runtime.js 等 |

运行历史脚本前必须先检查其目标版本、机器 ID、fixture 路径、端口、源实例和 Java 参数。它们不是一键全量验收入口；很多脚本保留历史测试条件，旧 `_audit/runtime-20260925` 等实例已经清理。
`frame_pacing_client.run`会在子进程退出后扫描完整日志；helper的PASS不能覆盖后续事件投递、客户端任务、server tick或ClassCast异常，`run.json`另存runtimeErrorCount/首20条信号。门禁自测`python tools/test_runtime_log_gate.py`。
`prepare-audit-fixture.ps1` 现在要求显式 `-Source <完整服务端目录>` 和 `-Fixture _audit/<主题>-<日期>`；先验证来源，再创建隔离副本。它不复制玩家世界、不启动游戏；旧 runner 的路径仍需单独适配，不能直接运行。
历史 `package_*_release.py` 绑定旧版本，仅用于复现/参考；当前整合包发布遵循根 `打包.md`，不要直接执行旧打包脚本。
特效参数与素材生成源码另在 `_tools/`；不要按前导下划线把它当垃圾。

完整成品审计需要本次构建的核心 JAR。下面沿用历史示例中的可选文件名，执行前请按目标版本核实，并将 `GTLE_AUDIT_MODS` 指向隔离的依赖目录。审计从本地依赖清单读取高级仓 fix11-Enhanced。不要再传旧版 fix9，否则审计会用它覆盖已读取的同名类。

```powershell
$gameMods = $env:GTLE_AUDIT_MODS
if (-not $gameMods) { throw '请指定隔离的 GTLE_AUDIT_MODS 目录' }
python tools/audit_artifacts.py --optional-jar "$gameMods/Re-Avaritia-forged-1.20.1-1.3.8.3.jar" --optional-jar "$gameMods/embeddium-0.3.31+mc1.20.1.jar" --optional-jar "$gameMods/JustEnoughResources-1.20.1-1.4.0.247.jar" --optional-jar "$gameMods/extendedae_plus-1.5.4.1.jar" --optional-jar "$gameMods/extendedae_plus_gtladd-1.0.3.jar" --optional-jar "$gameMods/TravelAnchors-1.20.1-5.0.1.jar"
```

`--optional-jar` 只补充审计所需的运行期兼容目标。缺失所需 AT 或 Mixin 目标会导致全量审计失败。未安装高级仓时，游戏会跳过对应的 Mixin。此快照没有 `TerminalExtrasRegression` 入口。现有 `ExPatternTerminalRegression` 使用内置夹具，不读取命令行传入的 Plus JAR。
