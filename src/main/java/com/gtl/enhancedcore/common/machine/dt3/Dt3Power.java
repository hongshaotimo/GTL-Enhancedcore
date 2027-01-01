package com.gtl.enhancedcore.common.machine.dt3;

import com.gtl.enhancedcore.common.grid.GridFlow;
import com.gtl.enhancedcore.common.grid.GridGuard;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.capability.IEnergyContainer;
import com.gregtechceu.gtceu.utils.GTUtil;
import com.gtl.enhancedcore.common.recipe.GridEnergyRecipeInput;
import com.gtl.enhancedcore.common.recipe.GridRecipePayment;
import com.gtl.enhancedcore.common.recipe.RecipePowerBudget;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;

/** Per-tick shared supply. Two hatches on one wireless account cannot spend its balance twice. */
final class Dt3Power {
    private final List<Port> ports = new ArrayList<Port>(3);
    private final long[] used;
    private final long voltage;
    private long total;

    Dt3Power(List<IEnergyContainer> inputs) {
        var seen = new IdentityHashMap<IEnergyContainer, Boolean>();
        long highest = 0;
        int count = 0;
        for (var leaf : inputs) {
            if (seen.put(leaf, true) != null) continue;
            GridEnergyRecipeInput grid = leaf instanceof GridEnergyRecipeInput g ? g : null;
            if (grid != null && !grid.gridEnergyConnected()) continue;
            long voltage = leaf.getInputVoltage();
            long rate = RecipePowerBudget.power(voltage, leaf.getInputAmperage());
            if (rate <= 0) continue;
            ports.add(new Port(leaf, grid, grid == null ? leaf : grid.gridEnergyAccountKey(), rate));
            if (voltage > highest) {
                highest = voltage;
                count = 1;
            } else if (voltage == highest) count++;
        }
        // Mirror the native consumer's tier boost, counting only distinct, connected inputs.
        // Power and account balances are still limited separately by plan().
        this.voltage = count > 1 ? GTValues.V[Math.min(GTValues.MAX, GTUtil.getTierByVoltage(highest) + 1)] : highest;
        this.used = new long[this.ports.size()];
    }

    long voltage() {
        return voltage;
    }

    boolean permitsVoltage(long eut) {
        // Above one MAX amp GT still classifies the recipe as MAX. Only its voltage
        // requirement saturates. The full long EU/t must be payable every tick.
        return eut >= 0 && Math.min(eut, GTValues.V[GTValues.MAX]) <= voltage;
    }

    long rate() {
        long n = 0L;
        for (Port p : this.ports) {
            n = RecipePowerBudget.add(n, p.rate);
        }
        return n;
    }

    long total() {
        return this.total;
    }

    private List<Debit> plan(long demand) {
        if (demand < 0L || demand > Long.MAX_VALUE - this.total) {
            return null;
        }
        ArrayList<Debit> pending = new ArrayList<Debit>(3);
        HashMap<Object, Long> balances = new HashMap<Object, Long>();
        for (int i = 0; i < this.ports.size() && demand > 0L; ++i) {
            Port p = this.ports.get(i);
            long balance = balances.computeIfAbsent(p.key, ignored -> p.grid == null
                    ? Math.max(0L, p.energy.getEnergyStored()) : GridRecipePayment.availableAsLong(p.grid.gridEnergyAvailable()));
            long amount = Math.min(demand, Math.min(balance, p.rate - this.used[i]));
            if (amount <= 0L) continue;
            if (p.grid != null && GridGuard.active(GridFlow.current())) {
                long requested = amount;
                for (var earlier : pending) if (ports.get(earlier.port).key.equals(p.key))
                    requested = Math.addExact(requested, earlier.amount);
                if (!GridFlow.preflight(GridFlow.current(), p.grid.gridEnergyOwner(), BigInteger.valueOf(requested))) return null;
            }
            pending.add(new Debit(i, amount, null));
            balances.put(p.key, balance - amount);
            demand -= amount;
        }
        return demand == 0L ? pending : null;
    }

    boolean canPay(long amount) {
        return this.plan(amount) != null;
    }

    Payment pay(long amount) {
        List<Debit> requests = this.plan(amount);
        if (requests == null) {
            return null;
        }
        Payment payment = new Payment();
        try {
            for (Debit debit : requests) {
                Port p = this.ports.get(debit.port);
                var receipt = new GridFlow.Receipt();
                long paid = p.grid == null ? p.energy.removeEnergy(debit.amount)
                        : (receipt.pay(() -> p.grid.gridEnergyPay(debit.amount)) ? debit.amount : 0L);
                if (paid > 0L) {
                    payment.paid.add(new Debit(debit.port, paid, receipt));
                }
                if (paid == debit.amount) continue;
                payment.close();
                return null;
            }
            return payment;
        }
        catch (RuntimeException ex) {
            payment.close();
            throw ex;
        }
    }

    private record Port(IEnergyContainer energy, GridEnergyRecipeInput grid, Object key, long rate) {
    }

    private record Debit(int port, long amount, GridFlow.Receipt receipt) {
    }

    final class Payment implements AutoCloseable {
        private final List<Debit> paid = new ArrayList<Debit>(3);
        private boolean closed;

        void commit() {
            if (this.closed) {
                throw new IllegalStateException("DT-3 payment closed");
            }
            for (Debit d : this.paid) {
                int n = d.port;
                Dt3Power.this.used[n] += d.amount;
                Dt3Power.this.total += d.amount;
            }
            this.closed = true;
        }

        @Override
        public void close() {
            if (this.closed) {
                return;
            }
            this.closed = true;
            for (int i = this.paid.size() - 1; i >= 0; --i) {
                Debit d = this.paid.get(i);
                Port p = Dt3Power.this.ports.get(d.port);
                if (p.grid != null ? d.receipt.refund(() -> p.grid.gridEnergyTransfer(BigInteger.valueOf(d.amount))) : p.energy.addEnergy(d.amount) == d.amount) continue;
                throw new IllegalStateException("DT-3 energy source refused an immediate refund");
            }
        }
    }
}

