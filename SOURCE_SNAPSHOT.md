# 增强版 4.4 / GTL-Enhancedcore 7.8.24 源码增量

本次以 PR #14 合入后的 master 为基线，分主题更新源码、制作资源和可复用回归用例，不部署或替换玩家实例。4.4 对应的已发布核心 JAR SHA-256 为：

    e6053e4b7d2d2aa33c0db06dd274348ca9b781895fa7d77a78335775f580557d

## 本次纳入

- 生产与诊断：订单追踪、物料去向、设备故障历史、生产与并行检查。
- 机器与兼容：本地线程对不同最低温度配方的调度、超维等离子锻炉超频和无线耗能、普通太空电梯重复渲染、自适配能源仓的读档恢复，以及相应依赖适配。
- 操作入口：结构检测与全部适用机器的 JEI 材料清单、可升级结构的 AE 补料与下单；ME 矿石处理的退回和黑名单。
- 已发布园区、建造与预览、机械动作与机器工作音效、模型打包工具和玩家侧公告。音效只含游戏内使用的成品，不含制作母带；整合包任务、赞助明细、开发/玩家实例和发布压缩包均不在此仓库。

## 如何核对

1. 核心源码版本和 Forge 模组元数据以 7.8.24 对齐。开发依赖矩阵指向 GTLCore 1.2.3.4-fix2；4.4 游戏实例的可选高级仓为 0.1.10 fix11-Enhanced，并未将它改成核心必装依赖。MixinSquared 的本地准备方式及 SHA-256 见 README。
2. 主 Mixin 清单及两个无线专用清单按 7.8.24 的实际注册项核对；不把沿用旧源码但未在正式包生效的钩子重新注册。中英文语言表、装备配方等直接数据以已发布内容核对，制作 PNG/SHM1 源文件不被生产打包过程的 WebP/压缩模型反向覆盖。
3. 7.5.6 到 7.8.24 有增删改的 class 家族中，涉及的 539 个 Java 源路径均有对应：538 个在此次增量中，另一个相关方法已在基线源码。此结论只说明路径与功能代码覆盖，不能替代从零构建或源代码到官方字节码的等价性证明。
4. 正式 7.8.24 的 2,627 个 JVM SourceFile 路径中，119 个历史源文件在现有仓库与可用原件里都未找到（对应 237 个 class，与 7.5.6 相同）。保留已有原件和分支历史，不提交反编译冒充的源码或二进制依赖来填数。不能把本次源码发布当作官方 JAR 的可复现构建。


### 该 PR 的离线编译检查

使用 JDK 21、Gradle 8.5、本机对应依赖，从 PR 源树运行 `compileJava --offline`；没有用已发行核心 JAR 充作编译兜底。已修正三个先前不在编译/注解处理路径上的依赖：可选高级仓 fix11-Enhanced 的 API、GTLCore fix2 内嵌 CGSE 0.5.3、MixinSquared 注解处理器。`verifyLocalDependencies` 通过，相关依赖和选择器的错误不再出现。

**净编译未通过。** javac 仍报 6 处错误，引用 5 个历史缺失的原始类型：`NeutronAna2Clock`、`Spc21Clock`、`Stellar2Clock`、`Syphon1Clock`、`Syphon1Snapshots`。解决它们需要原始源文件；本次没有用反编译代码补洞，也未将二进制依赖、测试存档或发行包上传。

以下保留此前版本记录，不是对当前版本的额外验收声明。

# GTL-Enhancedcore source snapshot: 2026-12-26

This update is based on the repository after PR #13. It adds the day's reviewed
changes through **7.5.0**, rather than replacing the branch with a local worktree.
The reference development-instance JAR has SHA-256
`b549e70c6007bd7463214375d86dfa7638f8dce9924164850f3d6b43acf4b550`.
This is a source PR, not a binary distribution or a claim of a clean rebuild.

The initial source-recovery audit matched 1,932 of 2,190 historical top-level
source groups to the corresponding class families in that audit's runtime.
The remaining 258 groups were not byte-proven in that audit; this is not a
count of unresolved compiler errors or a count of files missing in this PR.
Previously absent verified originals are restored where still applicable.
Packaged resource transforms retain their authoring inputs. Player saves,
instance-only chapters and scripts, private review material, media masters,
and the unfinished structure-panel prototype are outside this snapshot.

## Historical baseline

# GTL-Enhancedcore 7.3.64 source snapshot

This commit synchronizes the available project source and the required assets of the installed, tested 7.3.64 runtime. It does **not** certify a clean-build reproduction of that runtime.

Runtime reference SHA-256: `d81d46735c6b175e43e1a468ce71902104f586892ad8c1b39d4d979e9ab7ded2`. The tested runtime had 7,249 JAR members.

- Current production Java source files: 1757; additional original sources recovered from archived compile outputs whose class bytes match the runtime: 106.
- 327 runtime Java SourceFile paths are still absent from this source snapshot; some existing shared source implementations also differ from the tested bytecode. No missing original source is silently substituted by a decompiler.
- Runtime-only models, textures, effects, structure grids, collision and other required resources were recovered from the accepted runtime. Authored mesh and texture inputs were retained where the build packs them for distribution.
- Build configuration records the dependency versions in the accepted runtime. A clean build and comprehensive source-to-bytecode equivalence have not been verified. Do not replace a working runtime with an unvalidated rebuild from this source snapshot.

Known source recovery gaps include the original large fragment world collector drill routes/cache hook and the DT-3 multi-lane controller/tooltip implementation. Historical Git commits remain intact.

## Tested incremental update 7.3.65 (terminal construction)
The tested cumulative candidate SHA-256 is `4e853de0cccb836a043e60ef1291031ddbd8dad9fea2199d3f34ecf5cf865060`; the build overlays only the relevant source classes and translations on the accepted 7.3.64 runtime. The original `Syphon1Site.java` remains missing in the available snapshot; the previously tested `Syphon1Site.class`, orientation call and message were preserved. The original snapshot's clean-rebuild limitation still applies.

## Tested incremental update 7.3.66 (terminal structure detection)
The tested cumulative candidate SHA-256 is `a6adb0bfb716fe189289bd668de812b974a0f6ad178abd7606d265fa9543217c`. The active-grid scan checks 274,588 real AA-1 predicate sites: 0.450 s first, 0.348 s cached, exactly three introduced errors detected. A small native maintenance-hatch repair also passed. The older scan was observed for 11.29 s but deliberately not run to completion; do not present its estimated completion time as measured. The original source snapshot limitations remain.

## Tested incremental update 7.3.67 (ME ore intake blacklist)
The tested cumulative candidate SHA-256 is `410e2ba20de94c121253c9bfd4724a46232c27c1cd71da45f5250d78ba052a81`. Real ME grids and production confirmed that 300 raw iron and 17 same-ID NBT variants were blocked, 128 unlisted raw copper were consumed and processed, and a separate ME grid was unaffected. Switching, cached-stock processing, UI removal/clear, and cold-read persistence passed. The MAX direct intake test seeded the native stage and infinite-source flag, then used real ME transfers (77 blocked; 77 collected after disabling); it does not claim full MAX formation or controller-item teardown. The OreCatalog source synchronization restores an already-shipped optimization; its runtime class was unchanged. The original source snapshot's clean-rebuild limitation remains.
