package com.gtl.enhancedcore.common.processreview;

import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** The client can name a recipe and request a page. It cannot name a network, machine or player. */
public final class PatternQuery {
    private PatternQuery() {}
    public static final int LIMIT = 48, PAGE = 6;
    public static final String MARKER = "GTLReviewRecipe";
    public enum Kind { GT, CRAFT, UNKNOWN }
    public enum Status { PRESENT, ABSENT, STORED, VERIFY, UNKNOWN, SCANNING, OFFLINE, DENIED, CHANGED, INCOMPLETE, UNBOUND }
    public enum Why {
        MARKED, CONTENT, CRAFT, PROXY, SPECIAL, AMBIGUOUS, CHANCE, ALTERNATIVES, PARTIAL, STALE,
        CATALYST, BILLED, RETIRED, FALLBACK, UNFORMED, UNPUBLISHED, MULTIPLE, NO_HOST, MODE, PAUSED,
        NETWORK, INCOMPLETE, CIRCUIT, UNSUPPORTED, READY
    }
    public enum Access { NONE, MENU, TOOL, WIRELESS }
    public record Key(Kind kind, String type, String id) {
        public static final Key UNKNOWN = new Key(Kind.UNKNOWN, "", "");
        public static Key gt(GTRecipe recipe) {
            if (recipe == null || recipe.id == null || recipe.recipeType.registryName == null) return UNKNOWN;
            return new Key(Kind.GT, recipe.recipeType.registryName.toString(), recipe.id.toString());
        }
        static Key read(FriendlyByteBuf b) { return new Key(b.readEnum(Kind.class), b.readUtf(256), b.readUtf(512)); }
        void write(FriendlyByteBuf b) { b.writeEnum(kind); b.writeUtf(type,256); b.writeUtf(id,512); }
    }
    public record Network(Access access, int slot, String dimension, BlockPos pos, int choices, long ticket) {
        public static final Network NONE = new Network(Access.NONE,-1,"",BlockPos.ZERO,0,0);
        public net.minecraft.network.chat.Component label() {
            if (access == Access.NONE) return ReviewData.tr("net.none");
            return ReviewData.tr("net."+access.name().toLowerCase(Locale.ROOT),slot+1,dimension,pos.toShortString());
        }
        public static Network read(FriendlyByteBuf b) {
            return new Network(b.readEnum(Access.class), b.readVarInt(),b.readUtf(256), b.readBlockPos(),b.readVarInt(), b.readLong());
        }
        public void write(FriendlyByteBuf b) {
            b.writeEnum(access); b.writeVarInt(slot); b.writeUtf(dimension,256); b.writeBlockPos(pos); b.writeVarInt(choices); b.writeLong(ticket);
        }
    }
    public record Request(int serial, long ticket, boolean cycle, int focus, int page, List<Key> keys) {
        static Request read(FriendlyByteBuf b) {
            int serial=b.readVarInt(); long ticket=b.readLong(); boolean cycle=b.readBoolean();
            int focus=b.readVarInt(), page=b.readVarInt(), count=ReviewNetwork.count(b,LIMIT);
            var keys=new ArrayList<Key>(count);
            for(int i=0;i<count;i++) keys.add(Key.read(b));
            return new Request(serial,ticket,cycle,focus,Math.max(0,Math.min(1_000_000,page)),List.copyOf(keys));
        }
        void write(FriendlyByteBuf b) {
            b.writeVarInt(serial); b.writeLong(ticket); b.writeBoolean(cycle); b.writeVarInt(focus);
            b.writeVarInt(page); b.writeVarInt(keys.size()); keys.forEach(k->k.write(b));
        }
    }
    public record Result(Status status, Why basis, Why use, int sources, int available, boolean partial) {
        public Result(Status status,Why basis,Why use,int sources,int available) {
            this(status,basis,use,sources,available,status==Status.INCOMPLETE);
        }
        static Result empty(Status state,Why why) { return new Result(state,why,why,0,0); }
        static Result read(FriendlyByteBuf b) {
            return new Result(b.readEnum(Status.class),b.readEnum(Why.class),b.readEnum(Why.class),b.readVarInt(),b.readVarInt(),b.readBoolean());
        }
        void write(FriendlyByteBuf b) {
            b.writeEnum(status); b.writeEnum(basis); b.writeEnum(use); b.writeVarInt(sources); b.writeVarInt(available); b.writeBoolean(partial);
        }
    }
    public record Location(String name, String dimension, BlockPos pos, int side, int slot, String machine, String custom,
                           BlockPos controller, BlockPos proxy, Why basis, Why use, boolean available) {
        static Location read(FriendlyByteBuf b) {
            return new Location(b.readUtf(160),b.readUtf(256),b.readBlockPos(),b.readVarInt(),b.readVarInt(),
                    b.readUtf(256),b.readUtf(160),b.readNullable(FriendlyByteBuf::readBlockPos),b.readNullable(FriendlyByteBuf::readBlockPos),
                    b.readEnum(Why.class),b.readEnum(Why.class),b.readBoolean());
        }
        void write(FriendlyByteBuf b) {
            b.writeUtf(name,160); b.writeUtf(dimension,256); b.writeBlockPos(pos); b.writeVarInt(side); b.writeVarInt(slot);
            b.writeUtf(machine,256); b.writeUtf(custom,160);
            b.writeNullable(controller,FriendlyByteBuf::writeBlockPos); b.writeNullable(proxy,FriendlyByteBuf::writeBlockPos);
            b.writeEnum(basis); b.writeEnum(use); b.writeBoolean(available);
        }
    }
    public record Response(int serial, Network network, List<Result> results, int page, List<Location> locations) {
        static Response read(FriendlyByteBuf b) {
            int serial=b.readVarInt(); var net=Network.read(b); int size=ReviewNetwork.count(b,LIMIT);
            var results=new ArrayList<Result>(size);
            for(int i=0;i<size;i++) results.add(Result.read(b));
            int page=b.readVarInt(); size=ReviewNetwork.count(b,PAGE);
            var locations=new ArrayList<Location>(size);
            for(int i=0;i<size;i++) locations.add(Location.read(b));
            return new Response(serial,net,List.copyOf(results),page,List.copyOf(locations));
        }
        void write(FriendlyByteBuf b) {
            b.writeVarInt(serial); network.write(b); b.writeVarInt(results.size()); results.forEach(v->v.write(b));
            b.writeVarInt(page); b.writeVarInt(locations.size()); locations.forEach(v->v.write(b));
        }
    }
}
