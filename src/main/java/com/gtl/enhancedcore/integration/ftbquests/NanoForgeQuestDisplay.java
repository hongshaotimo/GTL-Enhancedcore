package com.gtl.enhancedcore.integration.ftbquests;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import net.minecraft.server.level.ServerPlayer;

/** Optional display/progress adapter only. Does not participate in any recipe, placement or payment lock. */
public final class NanoForgeQuestDisplay {
    private static final long[] Q={0x3B098EA4601A7827L,0x1C4D5D7786F64485L,0x6C1AB68CC57D8670L,0x1E220C2F02E65FFCL};
    private static final long[] T={0x429C36800C493E79L,0x2EA2C34D0708CF9AL,0x37C6A37E62975D44L,0x7AC30167CA6E2D12L};
    private NanoForgeQuestDisplay() {}
    public static int stage(ItemTask task) {
        for (int i=0;i<T.length;i++) if (task.getId()==T[i] && task.getQuest().getId()==Q[i]) return i+1;
        return 0;
    }
    public static void record(ServerPlayer p,int formed) {
        var file=ServerQuestFile.INSTANCE;
        if (file==null || !p.serverLevel().getServer().isSameThread())return;
        var team=file.getOrCreateTeamData(p);
        if (team==null || !file.isPlayerOnTeam(p,team)) return;
        for (int i=0;i<Math.min(formed,4);i++) {
            var q=file.getQuest(Q[i]);
            if (q==null || !(file.getTask(T[i]) instanceof ItemTask task) || stage(task)!=i+1) continue;
            // Preserve FTB's normal quest visibility/reward progression only; the machine has already
            // formed and doesn't depend on this optional registration or prior task completion.
            if (!team.isCompleted(task) && team.areDependenciesComplete(q) && team.canStartTasks(q))
                team.setProgress(task,task.getMaxProgress());
        }
    }
}
