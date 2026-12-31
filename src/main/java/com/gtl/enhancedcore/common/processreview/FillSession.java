package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.FillData.*;
import static com.gtl.enhancedcore.common.processreview.ReviewData.State;

import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import com.gtl.enhancedcore.common.recipe.iv.IvBuffers;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/** One short-lived plan bound to the held terminal. All callbacks run on the server thread. */
final class FillSession {
    private static final int PER_TICK = 8;
    private enum Stage { DISCOVER, CATALOG, SEND, IDLE, PLAN, VERIFY, WRITE }
    private record Product(AEKey key, State state) {}
    private record Origin(int index, int copies) {}
    private record Candidate(Option view, FillRecipe recipe, BitSet slots) {}
    private record Line(Candidate candidate, FillTarget.Seat seat) {}
    private final ReviewScanner scan;
    private final ReviewIndex recipes;
    private final WorkableMultiblockMachine host;
    private final int destination;
    private final List<ReviewAccess.Source> targets = new ArrayList<>();
    private final List<Candidate> candidates = new ArrayList<>();
    private final List<Line> plan = new ArrayList<>();
    private final List<Option> preview = new ArrayList<>();
    private final List<Candidate> selected = new ArrayList<>();
    private final Map<Integer, Line> pinned = new HashMap<>();
    private final Map<Product, Origin> origins = new LinkedHashMap<>();
    private Iterator<Origin> pending;
    private Origin current;
    private FillTarget target;
    private Step step = Step.CHECKING;
    private Stage stage = Stage.DISCOVER;
    private int cursor, choice, written, sent;
    private int[] assigned;
    private long token = nonce(), confirmationToken;

    FillSession(ReviewScanner scan, ReviewIndex recipes, MetaMachine machine, int destination) {
        this.scan = scan;
        this.recipes = recipes;
        host = machine instanceof WorkableMultiblockMachine controller ? controller : null;
        this.destination = Math.max(0, destination);
        send(Reason.OK, 0, List.of());
    }

    private static long nonce() { return ThreadLocalRandom.current().nextLong(); }
    boolean active() { return stage != Stage.IDLE; }
    boolean writing() { return stage == Stage.VERIFY || stage == Stage.WRITE; }
    boolean reserves(Object buffer) {
        return target!=null && target.buffer==buffer && (active() || step==Step.PREVIEW);
    }

    boolean dismiss(Command command) {
        if (command.target() != destination) return false;
        // The stop request can cross the new token in flight immediately after confirmation.
        if (writing()) {
            if (command.token() == token || command.token() == confirmationToken) stop(Reason.CANCELLED);
            return false;
        }
        return command.token() == token;
    }

    private void send(Reason reason, int total, List<Option> entries) {
        ReviewNetwork.send(scan.player, new Update(scan.id, token, step, reason, destination, targets.size(),
                target == null ? "" : target.source.name(), target == null ? BlockPos.ZERO : target.source.pos(),
                target == null ? 0 : target.free.size(), plan.size(), written, sent, total, entries));
    }
    private void stop(Reason reason) {
        stage = Stage.IDLE;
        step = reason == Reason.OK ? Step.DONE : Step.STOPPED;
        token = nonce();
        sent = 0;
        send(reason, 0, List.of());
    }

    void command(Command command) {
        if (stage != Stage.IDLE || command.token() != token || command.target() != destination) return;
        if (command.op() == Op.PLAN && step == Step.LIST && !command.selection().isEmpty()) {
            if (command.selection().size() > MAX_SELECTION) return;
            var unique = new HashSet<AEKey>();
            for (int id : command.selection()) {
                if (id < 0 || id >= candidates.size()) { stop(Reason.CHANGED); return; }
                var entry = candidates.get(id);
                if (entry.view.reason() != Reason.OK && entry.view.reason()!=Reason.MISSING || entry.recipe==null
                        || !unique.add(entry.recipe.published.primary())) {
                    stop(Reason.CHANGED);
                    return;
                }
                selected.add(entry);
            }
            selected.sort(Comparator.comparingInt(c -> c.slots.cardinality()));
            assigned = new int[target.free.size()];
            Arrays.fill(assigned, -1);
            stage = Stage.PLAN;
        } else if (command.op() == Op.CONFIRM && step == Step.PREVIEW && !plan.isEmpty()
                && preview.stream().noneMatch(row->row.reason()==Reason.MISSING)) {
            confirmationToken = token;
            stage = Stage.VERIFY;
        } else if (command.op() == Op.REVISE && step == Step.PREVIEW) {
            for (var line : plan) target.visible.remove(line.candidate.recipe.published);
            selected.clear(); plan.clear(); pinned.clear(); preview.clear();
            startSend(Step.LIST);
            return;
        } else return;
        token = nonce();
        sent = cursor = 0;
        step = Step.CHECKING;
        send(Reason.OK, 0, List.of());
    }

    void tick(long until) {
        try {
            if (host == null) { stop(Reason.NO_BUFFER); return; }
            if (!scan.canFill()) { stop(Reason.CHANGED); return; }
            if (stage == Stage.DISCOVER) {
                for (var source : scan.sources) if (FillTarget.attached(scan, host, source)) targets.add(source);
                if (destination >= targets.size()) { stop(Reason.NO_BUFFER); return; }
                target = new FillTarget(scan, host, targets, destination);
                Reason available = target.available();
                if (available != Reason.OK) { stop(available); return; }
                if (!target.snapshot()) { stop(Reason.CHANGED); return; }
                stage = Stage.CATALOG;
            } else if (stage == Stage.CATALOG) {
                if (!FillTarget.attached(scan, host, target.source)) { stop(Reason.CHANGED); return; }
                catalog(until);
            } else if (stage == Stage.SEND) {
                sendPage();
            } else {
                var available = target.available();
                if (available != Reason.OK) { stop(available); return; }
                if (!target.unchanged()) { stop(Reason.CHANGED); return; }
                if (stage == Stage.PLAN) plan(until);
                else if (writing()) execute(until);
            }
        } catch (RuntimeException failure) {
            GTLEnhancedcore.LOGGER.warn("Stopped terminal fill after {} insertions at {}", written, host == null ? null : host.getPos(), failure);
            stop(Reason.FAILED);
        }
    }

    private void catalog(long until) {
        do {
            if (cursor < scan.entries.size()) {
                int i = cursor++;
                var entry = scan.entries.get(i);
                var finding = entry.finding();
                boolean here = targets.contains(entry.source());
                if (finding.size() == 0 && !(here && finding.state() == State.MATCH)) continue;
                Product key = new Product(entry.primary(), finding.state());
                Origin prior = origins.get(key);
                if (prior == null || targets.contains(scan.entries.get(prior.index).source()) && !here)
                    origins.put(key, new Origin(i, 1));
                else if (!here) origins.put(key, new Origin(prior.index, prior.copies + 1));
                continue;
            }
            if (pending == null) pending = origins.values().iterator();
            if (current == null) {
                if (!pending.hasNext()) { startSend(Step.LIST); return; }
                current = pending.next();
                choice = 0;
            }
            var entry = scan.entries.get(current.index);
            var finding = entry.finding();
            if (choice == 0 && (!entry.source().readable(scan.player, scan.hand, scan.grid)
                    || !entry.pattern().matches(entry.source().inventory().getStackInSlot(entry.slot())))) {
                stop(Reason.CHANGED); return;
            }
            if (finding.state() != State.MATCH || finding.size() == 0) {
                Reason reason = finding.state() == State.MATCH ? FillRecipe.existing(entry)
                        : finding.state() == State.CHANCE ? Reason.CHANCE : Reason.SOURCE;
                add(null, new FillRecipe.Check(reason), new BitSet(), reason == Reason.EXISTS && entry.source() == target.source ? entry.slot() : -1);
                current = null;
                continue;
            }
            try {
                var recipe = new FillRecipe(recipes, finding.choice(choice), entry.primary());
                inspect(recipe);
            } catch (RuntimeException unsupported) {
                GTLEnhancedcore.LOGGER.debug("Cannot safely encode process route {}", finding.choice(choice).id, unsupported);
                add(null, new FillRecipe.Check(Reason.SPECIAL), new BitSet(), -1);
            }
            if (++choice >= finding.size()) current = null;
        } while (System.nanoTime() < until);
    }

    private void inspect(FillRecipe recipe) {
        var slots = new BitSet();
        var existing = target.deployed.get(recipe.recipe);
        if (existing != null) {
            add(recipe, new FillRecipe.Check(FillRecipe.existing(existing)), slots,
                    existing.source() == target.source ? existing.slot() : -1);
            return;
        }
        var reason = recipe.eligible(scan.player, host, target.buffer);
        if (reason == Reason.OK && target.visible.contains(recipe.published)) reason = Reason.COLLISION;
        if (reason != Reason.OK) { add(recipe, new FillRecipe.Check(reason), slots, -1); return; }
        var seen = new IdentityHashMap<PatternRead, FillRecipe.Check>();
        var best = new FillRecipe.Check(Reason.FULL);
        var shortages = new BitSet();
        int example = -1;
        for (int i=0; i<target.free.size(); i++) {
            var seat = target.free.get(i);
            var result = seen.computeIfAbsent(seat.supplies(), p -> recipe.check(p, target.isolated));
            if (result.reason() == Reason.OK) slots.set(i);
            if (result.reason() == Reason.MISSING && result.missing()!=null) shortages.set(i);
            if (example == -1 || result.betterThan(best)) {
                best = result; example = seat.slot();
            }
        }
        if (slots.isEmpty() && best.reason()==Reason.MISSING) slots.or(shortages);
        add(recipe, best, slots, example);
    }

    private void add(FillRecipe recipe, FillRecipe.Check check, BitSet slots, int slot) {
        AEKey material = check.missing();
        long amount = check.amount();
        if (material == null && (check.reason()==Reason.OK || check.reason()==Reason.EXISTS)
                && recipe != null && recipe.published.inputs().size() == 1) {
            var only = recipe.published.inputs().entrySet().iterator().next();
            material = only.getKey(); amount = only.getValue();
        }
        var view = new Option(candidates.size(), current.index, choice, current.copies, check.reason(), slot,
                recipe == null ? -1 : recipe.circuit, recipe == null ? 0 : recipe.fixed.size(),
                recipe == null ? 0 : recipe.amount, material == null ? null : PatternRead.icon(material), amount);
        candidates.add(new Candidate(view, recipe, slots));
    }

    PatternRead supplies(int row, int choice) {
        if (target == null || !scan.canFill() || !FillTarget.attached(scan, host, target.source)) return null;
        for (var c : candidates) if (c.view.source() == row && c.view.choice() == choice && c.recipe != null) {
            var line = pinned.get(c.view.id());
            int slot = line == null ? c.view.slot() : line.seat.slot();
            if (slot < 0) return null;
            var p = PatternRead.supplies(target.buffer, slot);
            if (c.recipe.program != null && c.view.reason() != Reason.CIRCUIT) {
                p.local.keySet().removeIf(IvBuffers::isCircuit);
                p.shared.keySet().removeIf(IvBuffers::isCircuit);
                p.inputs.put(c.recipe.program, 1L);
            }
            return p;
        }
        return null;
    }

    private void startSend(Step view) {
        step = view; stage = Stage.SEND;
        sent = 0; token = nonce();
        sendPage();
    }
    private void sendPage() {
        int total = step == Step.LIST ? candidates.size() : preview.size();
        int end = Math.min(sent + ReviewNetwork.BATCH, total);
        var rows = step == Step.LIST ? candidates.subList(sent, end).stream().map(Candidate::view).toList()
                : List.copyOf(preview.subList(sent, end));
        send(Reason.OK, total, rows);
        sent = end;
        if (sent >= total) stage = Stage.IDLE;
    }

    /** Find an augmenting path before preview. No slot can ever move after the preview is sent. */
    private void assign(int start) {
        int[] parent = new int[assigned.length];
        Arrays.fill(parent, -1);
        int[] currentSeat = new int[selected.size()];
        Arrays.fill(currentSeat, -1);
        var queue = new ArrayDeque<Integer>();
        queue.add(start);
        while (!queue.isEmpty()) {
            int row = queue.remove();
            var possible = selected.get(row).slots;
            int preferred=-1;
            if (selected.get(row).view.reason()==Reason.MISSING)
                for(int i=possible.nextSetBit(0);i>=0;i=possible.nextSetBit(i+1))
                    if(target.free.get(i).slot()==selected.get(row).view.slot()) { preferred=i;break; }
            for (int next=preferred>=0 ? preferred : possible.nextSetBit(0); next>=0;) {
                int slot=next;
                next=slot==preferred ? possible.nextSetBit(0) : possible.nextSetBit(slot+1);
                preferred=-1;
                if (parent[slot] != -1) continue;
                parent[slot] = row;
                if (assigned[slot] < 0) {
                    while (slot >= 0) {
                        assigned[slot] = parent[slot];
                        slot = currentSeat[parent[slot]];
                    }
                    return;
                }
                currentSeat[assigned[slot]] = slot;
                queue.add(assigned[slot]);
            }
        }
    }

    private void plan(long until) {
        do {
            if (cursor < selected.size()) {
                assign(cursor++);
                continue;
            }
            if (preview.size() == selected.size()) { startSend(Step.PREVIEW); return; }
            int row = preview.size();
            Candidate c = selected.get(row);
            int index = -1;
            for (int i=0; i<assigned.length; i++) if (assigned[i] == row) { index = i; break; }
            if (index < 0) {
                preview.add(c.view.at(Reason.FULL, -1));
                continue;
            }
            var seat = target.free.get(index);
            var line = new Line(c, seat);
            if (!scan.unchanged(scan.entries.get(c.view.source()))) { stop(Reason.CHANGED); return; }
            ItemStack stack = c.recipe.encode(scan.player, target.source, seat.slot());
            Reason status = target.validate(c.recipe, seat, stack);
            if (status != Reason.OK && !(status==Reason.MISSING && c.view.reason()==Reason.MISSING)) { stop(status); return; }
            if (!target.visible.add(c.recipe.published)) { stop(Reason.COLLISION); return; }
            plan.add(line);
            pinned.put(c.view.id(), line);
            preview.add(c.view.at(status, seat.slot()));
        } while (System.nanoTime() < until);
    }

    FillTarget prepareCatalysts(long expected,List<CatalystSession.Task> tasks) {
        if (active() || token!=expected || step!=Step.PREVIEW || !scan.canFill() || target.available()!=Reason.OK
                || !target.unchanged()) return null;
        for (var line:plan) {
            var c=line.candidate;
            if (!scan.unchanged(scan.entries.get(c.view.source()))) return null;
            tasks.add(new CatalystSession.Task(c.recipe,line.seat.slot(),null,c.view.source()));
        }
        return target;
    }

    /** Re-pin only the actual post-transfer state. The player still has to confirm pattern insertion. */
    void afterCatalysts() {
        if (step!=Step.PREVIEW || active() || target.available()!=Reason.OK || !target.unchanged()) {
            stop(Reason.CHANGED);return;
        }
        for (int i=0;i<plan.size();i++) {
            var previous=plan.get(i);
            var c=previous.candidate;
            int slot=previous.seat.slot();
            var seat=new FillTarget.Seat(slot,PatternRead.supplies(target.buffer,slot));
            var line=new Line(c,seat);
            Reason result=target.validate(c.recipe,seat,c.recipe.encode(scan.player,target.source,slot));
            if (result!=Reason.OK && result!=Reason.MISSING) { stop(result);return; }
            pinned.put(c.view.id(),line);plan.set(i,line);
            for(int j=0;j<preview.size();j++) if (preview.get(j).id()==c.view.id()) preview.set(j,c.view.at(result,slot));
        }
        startSend(Step.PREVIEW);
    }

    private void execute(long until) {
        int operations = 0;
        do {
            var line = plan.get(cursor);
            var candidate = line.candidate;
            if (!scan.unchanged(scan.entries.get(candidate.view.source()))) { stop(Reason.CHANGED); return; }
            int slot = line.seat.slot();
            ItemStack pattern = candidate.recipe.encode(scan.player, target.source, slot);
            var result = target.validate(candidate.recipe, line.seat, pattern);
            if (result != Reason.OK) { stop(result); return; }
            if (stage == Stage.WRITE) {
                if (!target.insert(line.seat, pattern)) { stop(Reason.REJECTED); return; }
                written++;
                if (!target.published(candidate.recipe, slot)) { stop(Reason.UNPUBLISHED); return; }
            }
            if (++cursor == plan.size()) {
                if (stage == Stage.WRITE) { stop(Reason.OK); return; }
                cursor = 0;
                stage = Stage.WRITE;
                step = Step.WRITING;
                send(Reason.OK, 0, List.of());
                return;
            }
        } while (++operations < PER_TICK && System.nanoTime() < until);
        if (stage == Stage.WRITE) send(Reason.OK, 0, List.of());
    }
}
