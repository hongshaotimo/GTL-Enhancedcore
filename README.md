# GTL-Enhancedcore

GregTech Leisure Enhanced 整合包专用核心模组，扩展工业机器、仓室、巨构结构、自动化工具以及 GTCEu / AE2 / JEI / Jade 适配。单独安装无法运行。

- 模组 ID：`gtl_enhancedcore`
- 环境：Minecraft 1.20.1 / Forge 47.x / Java 21
- 当前版本见 [gradle.properties](gradle.properties) 中的 `modVersion`
- 许可：[LGPL-3.0](LICENSE)

## 主要功能

- 大型熔炉、基础矿石处理厂、四台 Plus 工厂、四台 IV 工厂和通用联合工厂。
- 超级样板总成隔离订单：跨配方队列、共享预算、库存/能量/产物持久化与取消退料。
- 恒星约束聚变堆、铂系精炼矩阵、龙式场约束增殖核心、虚空约束采矿场、中子控制工厂、星核剥离装置、热压浸解联合体、超级粒子对撞机、星璇号空间站等后期巨构。
- 无线充能器（单方块机器）、末晶谐振器、ME 元件集成仓、量子数据访问仓、创造算力数据靶仓、电路编码仓和自适应维护仓。
- 私人维度创建器与私人维度传送器：每位玩家拥有独立维度，支持高度自定义。
- [自然林湖园区 V11](docs/woodland-v11.md) 提供中央 AE 广场、四翼生产区和巨构庭院。按中文、拼音或机器 ID 查找机位，绑定便携中央传送器后可远程打开地图。可切回自定义地皮。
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

需要 Forge 47.3.7+、Minecraft 1.20.1、GTCEu 1.4.4、GTLCore 1.2.3.3-fix5、GTLAdditions 3.6.3Custom、LDLib、GTMThings、AE2、ExtendedAE、FTB Chunks/Library/Teams 和 Architectury。JEI、Jade 为可选客户端依赖；准确版本以 `gradle/local-dependencies.json` 和整合包清单为准。

## 构建

需要 JDK 21 和 Python 3.12。首次构建前用 `python -m pip install -r src/pack/requirements.txt` 安装打包工具。按 `gradle/local-dependencies.json` 将游戏模组依赖放入 `libs/`。Oculus 只用于编译光影适配。本版另外需要 MixinSquared Forge 0.3.6-beta.1。请从已合法取得的 4.4 / 7.8.24 核心 JAR 的 `META-INF/jarjar/` 取出 `mixinsquared-forge-0.3.6-beta.1.jar` 放入 `gradle/embedded/`，或放到 `libs/`。构建时校验 SHA-256：`778bb6ed23de986e295f14f9044609baf321961a54970fc9ed7f2d2d096aab3c`。本 PR 不分发该第三方 JAR。 高级仓 fix11-Enhanced 只在开发构建中作为编译兼容依赖，请将 4.4 实例随附的同名文件按清单放入 `libs/`；不会使高级仓成为玩家端的必装依赖。CGSE 直接取自固定版本 GTLCore 中的嵌套库，不另行下载。涉及开发实例的审计脚本请显式传入实例路径，不应直接操作正式存档。Windows 构建命令如下。

```powershell
.\build.bat --no-pause --offline --deploy
```

产物位于 `build/libs/`，默认构建包含离线 `regressionTest`。构建会自动分级压缩巨构贴图并无损封装模型，保留源文件。两套 Java 解码库由 `gradle/asset-codecs/` 随核心内置，玩家无需另装。详见[分级压缩](docs/api/性能与预览.md#巨构资源分级压缩)。

源码入口：`src/main/java`；资源和 Mixin：`src/main/resources`；离线回归：`src/test`；隔离审计：`src/audit`。

本项目采用 [GNU Lesser General Public License v3.0](LICENSE)。部分代码参考 GTL-supb、GTL-dishanhai 和 [GregTech CEu Modern](https://github.com/GregTechCEu/GregTech-Modern)。
