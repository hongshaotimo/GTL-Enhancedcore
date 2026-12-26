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
