// Reconstructed from the project’s 7.8.24 release (e6053e4b); see docs/核心源码恢复.md.
package com.gtl.enhancedcore.common.machine;

import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.api.misc.EnergyContainerList;
import com.gtl.enhancedcore.common.recipe.EnergyContainerListView;
import com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput;
import com.gtl.enhancedcore.common.recipe.GridRecipePayment;
import java.util.List;

final class FusionGridIntake extends EnergyContainerList {
    private final List<? extends IEnergyContainer> ports;

    static EnergyContainerList wrap(EnergyContainerList original) {
        if (!(original instanceof EnergyContainerListView view)) return original;
        var ports = view.enhancedcore$energyContainers();
        return ports.stream().anyMatch(p -> p instanceof GridEnergyRecipeInput) ? new FusionGridIntake(ports) : original;
    }

    private FusionGridIntake(List<? extends IEnergyContainer> ports) {
        super(ports);
        this.ports = ports;
    }

    @Override
    public long getEnergyStored() {
        long stored = 0L;

        for (IEnergyContainer port : this.ports) {
            long available = port instanceof GridEnergyRecipeInput grid ? available(port, grid) : Math.max(0L, port.getEnergyStored());
            stored += Math.min(Long.MAX_VALUE - stored, available);
        }

        return stored;
    }

    private static long available(IEnergyContainer p, GridEnergyRecipeInput g) {
        long v = p.getInputVoltage();
        long a = p.getInputAmperage();
        if (!g.gridEnergyConnected() || a <= 0 || v <= 0) return 0L;
        long capacity = v > Long.MAX_VALUE / a ? Long.MAX_VALUE : v * a;
        return Math.min(GridRecipePayment.availableAsLong(g.gridEnergyAvailable()), capacity);
    }

    @Override
    public long removeEnergy(long requested) {
        long taken = 0L;

        for (IEnergyContainer p : this.ports) {
            long left = requested - taken;
            if (left <= 0L) {
                break;
            }

            if (p instanceof GridEnergyRecipeInput g) {
                long n = Math.min(left, available(p, g));
                if (n > 0L && g.gridEnergyPay(n)) {
                    taken += n;
                }
            } else {
                taken += p.removeEnergy(left);
            }
        }

        return taken;
    }
}
