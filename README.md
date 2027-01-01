# GTL-Enhancedcore

GregTech Leisure Enhanced 整合包专用核心模组，扩展工业机器、仓室、巨构结构、自动化工具以及 GTCEu / AE2 / JEI / Jade 适配。单独安装无法运行。

- 模组 ID：`gtl_enhancedcore`
- 环境：Minecraft 1.20.1 / Forge `[47.3.7,48)` / Java 21
- 当前版本见 [gradle.properties](gradle.properties) 中的 `modVersion`
- 许可：[LGPL-3.0](LICENSE)

## 主要功能

- 大型熔炉、基础矿石处理厂、四台 Plus 工厂、四台 IV 工厂和通用联合工厂。
- 超级样板总成隔离订单：跨配方队列、共享预算、库存/能量/产物持久化与取消退料。
- 恒星约束聚变堆、铂系精炼矩阵、龙式场约束增殖核心、虚空约束采矿场、中子控制工厂、星核剥离装置、热压浸解联合体、超级粒子对撞机、星璇号空间站等后期巨构。
- 无线充能器（单方块机器）、末晶谐振器、ME 元件集成仓、量子数据访问仓、创造算力数据靶仓、电路编码仓和自适应维护仓。
- 私人维度创建器与私人维度传送器：每位玩家拥有独立维度，支持高度自定义。
- 自然林湖园区在[当前预设清单](src/main/resources/data/gtl_enhancedcore/worldgen/campus_presets.json)中登记为 `natural_woodland_v13`。按中文、拼音或机器 ID 查找机位，绑定便携中央传送器后可远程打开地图。可切回自定义地皮。[V11 布局说明](docs/woodland-v11.md)保留供历史对照。
- 镧系精炼枢纽：自有镧系精炼配方与多方块结构。
- 矿产解离浮选联合体：自有浮选配方与多方块结构，配套钯催化过氧化氢直合成。
- 总成管理器：持久化 AE 网络镜像管理，可在列表内换源/解绑，准星附近显示名称并支持 Alt 传送。
- 样板切割：在预览界面直接切割样板并粘贴到目标仓室，支持命名与存档。
- 样板生成工具、气象锚点、因果重构终端、领地置换终端及第三方结构/配方适配。
- 光影兼容：机器场与宇宙之心特效接入 Oculus 最终画面，开关光影后状态不泄漏；43 台第三方替换结构的仓室按机壳绘制。
- 龙域体系：龙域捕获、龙域崩塌核心与龙域奇点渲染，配套碰撞与体积处理。
- 星辰之翼：飞行状态、加速与网络同步，含专属 JEI 归属。
- 存储与合成：超限合成存储、存储管理器接入、创造储罐与 AE 精确累加/输出缓冲。
- 仓室与工具：中子阵列仓、电网能源仓、世界碎片收集器、多方块构筑器。

恒星约束聚变堆从无线电网扣 EU，并行与跨配方线程取无限上限，单批固定 20 tick，结构只接受输入/输出仓。星核剥离装置定位 UHV，碎片世界采集配方，固定 128 条跨配方线程。

## 依赖

需要 Forge 47.3.7+、Minecraft 1.20.1、GTCEu 1.4.4、GTLCore 1.2.3.4-fix2、GTLAdditions 3.6.12Custom_SubSpace、LDLib、GTMThings、AE2、ExtendedAE、FTB Chunks/Library/Teams 和 Architectury。JEI、Jade 为可选客户端依赖；准确版本以 `gradle/local-dependencies.json` 和整合包清单为准。

## 构建

需要 JDK 21 和 Python 3.12。首次构建前用 `python -m pip install -r src/pack/requirements.txt` 安装打包工具。按 `gradle/local-dependencies.json` 将游戏模组依赖放入 `libs/`。Oculus 只用于编译光影适配。另见[本机构建记录](SOURCE_SNAPSHOT.md)。

- 审计编译另需 `libs/` 中的 `extendedae_plus-1.5.4.1.jar`、`ae2wtlib-15.3.3-forge.jar` 和 `curios-forge-5.14.1+1.20.1.jar`。构建不会把它们打进核心包。
- 回归会逐一校验 `libs/` 中历史样本 `gtladditions-3.3.1Custom.jar`、`gtladditions-3.6.2Custom.jar` 和 `gtmadvancedhatch-0.1.10-fix2.jar` 的 SHA-256。三者只供 ASM 读取，不加入类路径。生物圈和空输入回归会另测当前清单中的 ADD，两组高级仓回归也检查当前 fix11。
- 回归时将 `SHCORE_GAME_DIR` 指向独立测试目录，在其 `mods/` 下放入含拼音词典的真实 `jecharacters-*.jar`（本次用 4.6.12）。也可向 Gradle 传入 `-Dgtl.enhancedcore.pinyinDictionaryJar=完整路径`，该参数只指定词典，不改变 TravelAnchors 回归查找模组的目录。

Windows 本地构建会清理当前构建目录。请在独立工作目录执行。

```powershell
.\build.bat --no-pause --offline
```

普通构建不部署。指定实例并显式传入 `--deploy` 才会替换核心。产物位于 `build/libs/`，默认构建包含离线 `regressionTest`。构建会自动分级压缩巨构贴图并无损封装模型，保留源文件。两套 Java 解码库由 `gradle/asset-codecs/` 随核心内置，玩家无需另装。详见[分级压缩](docs/api/性能与预览.md#巨构资源分级压缩)。

源码入口：`src/main/java`；资源和 Mixin：`src/main/resources`；离线回归：`src/test`；隔离审计：`src/audit`。

本项目采用 [GNU Lesser General Public License v3.0](LICENSE)。部分代码参考 GTL-supb、GTL-dishanhai 和 [GregTech CEu Modern](https://github.com/GregTechCEu/GregTech-Modern)。
