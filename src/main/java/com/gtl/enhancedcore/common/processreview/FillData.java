package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.ReviewData.IconKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Opaque indices into one server-side scan. Clients cannot supply a slot, recipe, item or NBT. */
public final class FillData {
    private FillData() {}

    public static final int MAX_SELECTION = 1024;
    public enum Op { OPEN, PLAN, CONFIRM, REVISE, CANCEL }
    public enum Step { CHECKING, LIST, PREVIEW, WRITING, DONE, STOPPED }
    public enum Reason {
        OK, EXISTS, MISSING, CIRCUIT, CHANCE, SOURCE, SPECIAL, BYPRODUCT, CYCLE, VOLTAGE,
        MODE, FULL, COLLISION, AMBIGUOUS, NO_BUFFER, BUSY, CHANGED, REJECTED, UNPUBLISHED, FAILED, EXTRA_INPUT, RESERVED,
        CANCELLED;
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    public record Command(long session, long token, Op op, int target, List<Integer> selection) {
        static Command read(FriendlyByteBuf b) {
            long session = b.readLong(), token = b.readLong();
            Op op = b.readEnum(Op.class);
            int target = b.readVarInt(), size = ReviewNetwork.count(b, op == Op.PLAN ? MAX_SELECTION : 0);
            var selected = new ArrayList<Integer>(size);
            for (int i = 0; i < size; i++) selected.add(b.readVarInt());
            return new Command(session, token, op, target, List.copyOf(selected));
        }
        void write(FriendlyByteBuf b) {
            b.writeLong(session); b.writeLong(token); b.writeEnum(op); b.writeVarInt(target);
            b.writeVarInt(selection.size());
            for (int index : selection) b.writeVarInt(index);
        }
    }

    public record Option(int id, int source, int choice, int copies, Reason reason, int slot,
                         int circuit, int fixed, long yield, IconKey material, long amount) {
        Option at(Reason state, int index) {
            return new Option(id, source, choice, copies, state, index, circuit, fixed, yield, material, amount);
        }
        void write(FriendlyByteBuf b) {
            b.writeVarInt(id); b.writeVarInt(source); b.writeVarInt(choice); b.writeVarInt(copies);
            b.writeEnum(reason); b.writeVarInt(slot+1); b.writeVarInt(circuit+1); b.writeVarInt(fixed);
            b.writeVarLong(yield); b.writeNullable(material, ReviewNetwork::icon); b.writeVarLong(amount);
        }
        static Option read(FriendlyByteBuf b) {
            return new Option(b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readEnum(Reason.class),
                    b.readVarInt()-1, b.readVarInt()-1, b.readVarInt(), b.readVarLong(),
                    b.readNullable(ReviewNetwork::icon), b.readVarLong());
        }
    }

    public record Update(long session, long token, Step step, Reason reason, int target, int targets,
                         String name, BlockPos pos, int free, int selected, int written,
                         int offset, int total, List<Option> options) {
        void write(FriendlyByteBuf b) {
            b.writeLong(session); b.writeLong(token); b.writeEnum(step); b.writeEnum(reason);
            b.writeVarInt(target); b.writeVarInt(targets); b.writeUtf(name,160); b.writeBlockPos(pos);
            b.writeVarInt(free); b.writeVarInt(selected); b.writeVarInt(written);
            b.writeVarInt(offset); b.writeVarInt(total); b.writeVarInt(options.size());
            for (var option : options) option.write(b);
        }
        static Update read(FriendlyByteBuf b) {
            long session = b.readLong(), token = b.readLong();
            var step = b.readEnum(Step.class);
            var reason = b.readEnum(Reason.class);
            int target = b.readVarInt(), targets = b.readVarInt();
            String name = b.readUtf(160);
            var pos = b.readBlockPos();
            int free = b.readVarInt(), selected = b.readVarInt(), written = b.readVarInt();
            int offset = b.readVarInt(), total = b.readVarInt(), size = ReviewNetwork.count(b, ReviewNetwork.BATCH);
            var options = new ArrayList<Option>(size);
            for (int i=0; i<size; i++) options.add(Option.read(b));
            return new Update(session, token, step, reason, target, targets, name, pos, free, selected,
                    written, offset, total, List.copyOf(options));
        }
    }
}
