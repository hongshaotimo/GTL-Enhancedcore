# V11 空园离线预览

从项目根目录运行。使用 Python 3.12、NumPy 和 Pillow。渲染还需要支持 C++17 与 `-pthread` 的 g++ 或 clang++。不启动 Minecraft，不读取存档。使用仓库的资源即可，无需先跑 Gradle。

```bash
python -B tools/woodland/v11/preview/check.py
python -B tools/woodland/v11/preview/views.py
```

第二条命令生成 12 张 1920 × 1080 PNG，保存在 `build/woodland-v11/preview/`。程序在输出目录中新建独立临时目录，编译 `trace.cpp`，逐个渲染镜头，退出时清理自己的临时文件。同名 PNG 会被覆盖。快速检查指定场景可以用以下命令。

```bash
python -B tools/woodland/v11/preview/views.py --width 960 --aa 1 --threads 4 --output build/woodland-v11/quick entry lake orbital
```

两个脚本都支持 `--worldgen 路径`，默认读取 `src/main/resources/data/gtl_enhancedcore/worldgen/`。工具会直接读取其中的 V11 地面、布局和建筑文件，适合复核独立目录里的生成结果。`--cxx clang++` 可更换编译器，`--aa N` 表示每像素采样 N² 次，默认 N 为 2。以各镜头的原始数据重新计算，无缓存。

| 镜头名称 | 场景 |
| --- | --- |
| `entry` | 中心出生位置朝南，视点高 1.62 格 |
| `ae`、`campus` | 中央 AE 拼花、四向轴线和街区关系 |
| `junction`、`orbit` | 主路交叉口和环形雕塑 |
| `lake` | 滨水步道、栈桥和小岛 |
| `steam`、`factory`、`thermal` | 起步庭院、工厂正门和工业街区 |
| `floating`、`orbital` | 因果终端前庭和空间站浮坞 |
| `blue` | 入口楼群及路灯的夜间效果 |

## 检查范围

- `check.py` 按模板覆盖顺序重建方块，拆分上、下半砖，从接地单元做六邻域遍历。对每个实例核对接地点是否落水、水平投影是否相交，以及是否侵入 AE、共享工坊、主机预留框或机位传送点的 3 × 3 区域。任一检查失败时退出码非零。这个检查只判断几何接触，不判断结构受力。
- `views.py` 读取 WLG1 调色板和地面图，按 `CampusScene` 方向旋转模板，采样方盒与椭球。镜头定义位于 `VIEWS`，依次为视点、目标点、水平视野角、夜间开关、最远距离。坐标顺序为世界 X、距地高度、世界 Z。
- `trace.cpp` 用半格高的体素网格遍历地面与建筑。预览按项目的中央传送器和虚拟标记方块模型读取长方体，统一使用预览色。高空标记通过独立列表参与主视线，不进入阴影和反射计算。镜头外的区域按天空处理。

## 限制

仅展示预制空园的地表、标记和装饰。没有玩家搭建的机器、可选框架、定位光束、地下空间、动态模型、资源包或真实光影引擎。水面使用地面图的配色，材质、光照、雾效和反射为近似值。图像可用于评估场地关系和构图。机器成型、模组兼容及帧率仍需实际客户端验证。
