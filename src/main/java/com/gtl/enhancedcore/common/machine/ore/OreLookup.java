package com.gtl.enhancedcore.common.machine.ore;

import appeng.api.stacks.*;
import java.util.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

/** Server-built postings. A route is indexed under its actual input variant and each individual output key. */
final class OreLookup {
    static final int SIZE=4, CHUNK=192;
    private record Entry(AEItemKey ore, OreCatalog.Route route, int slot, OreCatalog.Product product) {}
    static final class Index {
        final List<AEKey> names=new ArrayList<>();
        final Map<AEKey,List<Entry>> postings=new LinkedHashMap<>();
        final Set<AEItemKey> inputs=new LinkedHashSet<>();
        Index(){}
        Index(Index base){
            // Only immutable catalogue postings are shared. Private named variants stay in this menu.
            names.addAll(base.names);inputs.addAll(base.inputs);
            base.postings.forEach((k,list)->postings.put(k,new ArrayList<>(list)));
        }
        private void add(AEKey key,Entry value) {
            postings.computeIfAbsent(key,k->{names.add(k);return new ArrayList<>();}).add(value);
        }
        void register(OreCatalog catalog,AEItemKey key) {
            if(!inputs.add(key))return;
            int slot=0;
            for(var route:catalog.valid(key)) {
                add(key,new Entry(key,route,slot,null));
                for(var product:route.outputs())add(product.key(),new Entry(key,route,slot,product));
                slot++;
            }
        }
    }
    record Roll(long amount,double chance) {}
    record Hit(AEItemKey key,long stock,int priority,int slot,int alternatives,int circuit,long batch,
               AEKey product,long amount,double chance,String reason,String recipe,int tier,List<Roll> extra) {}
    private Index index,base;
    boolean loading(){return index!=null&&sent<index.names.size();}
    private int sent,scope,start;
    private final Map<AEItemKey,Map<Integer,Entry>> results=new LinkedHashMap<>();
    private final Map<AEKey,Integer> rank=new HashMap<>();
    private boolean stocked,byName,invert;
    private int serial;
    final List<AEKey> names=new ArrayList<>();
    final List<Hit> page=new ArrayList<>();
    int total,offset,expected,generation;
    String queryKey="";
    Object language;
    int mode;
    int clicked=-1;
    private List<Entry> visible=List.of();
    boolean belongsTo(OreCatalog catalog){return base==catalog.reverse;}

    void request(FriendlyByteBuf b) {
        if(index==null||b.readInt()!=generation)return;
        int next=b.readUnsignedByte();
        if(next>2)return;
        int pos=b.readVarInt();
        var matches=BitSet.valueOf(b.readByteArray((sent+7)/8));
        if(matches.length()>sent)return;
        boolean sort=b.readBoolean(),reverse=b.readBoolean(),only=b.readBoolean();
        var ranks=sort?b.readVarIntArray(sent):null;
        if(sort&&ranks.length!=sent)return;
        scope=next;start=Math.max(0,pos);stocked=only;byName=sort;invert=reverse;
        results.clear();rank.clear();
        if(sort)for(int i=0;i<ranks.length;i++)rank.put(index.names.get(i),ranks[i]);
        if(next==0)return;
        for(int id=matches.nextSetBit(0);id>=0;id=matches.nextSetBit(id+1)){
            var key=index.names.get(id);
            for(var e:index.postings.get(key)) {
                if(e.product==null&&next==1)continue;
                // A route can match its ore name, several products and repeated chance slots.
                var routes=results.computeIfAbsent(e.ore,k->new LinkedHashMap<>());
                var prior=routes.putIfAbsent(e.slot,e);
                if(prior!=null&&prior.product==null&&e.product!=null)routes.put(e.slot,e);
            }
        }
    }

    private record Match(Entry entry,long stock,int priority,String reason,int alternatives) {}
    private List<Match> sorted(OreCenterMachine m,OreLink.Connection link) {
        var rows=new ArrayList<Match>();
        results.forEach((key,entries)->{
            int alternatives=entries.size();
            var s=m.book.stock.get(key);
            long count=s==null?0:s.infinite&&!m.book.filter.blocks(key)?Long.MAX_VALUE:s.amount;
            if(stocked&&count==0)return;
            Match best=null;
            for(var e:entries.values()) {
                String reason=m.engine.unavailable(link,key,s,e.route);
                if(best==null||reason.isEmpty()&&!best.reason.isEmpty()
                        ||reason.isEmpty()==best.reason.isEmpty()&&best.entry.product==null&&e.product!=null)
                    best=new Match(e,count,s==null?0:s.priority,reason,alternatives);
                if(reason.isEmpty()&&e.product!=null)break;
            }
            if(best!=null)rows.add(best);
        });
        Comparator<Match> sort=byName?Comparator.comparingInt(a->rank.getOrDefault(a.entry.ore,Integer.MAX_VALUE)):
                Comparator.comparingLong(Match::stock).reversed();
        rows.sort(Comparator.comparing((Match a)->!a.reason.isEmpty()).thenComparing(invert?sort.reversed():sort));
        return rows;
    }
    void write(FriendlyByteBuf b,OreCatalog catalog,OreCenterMachine m) {
        if(base!=catalog.reverse) {
            base=catalog.reverse;
            index=new Index(base);sent=scope=start=0;generation++;serial++;visible=List.of();results.clear();rank.clear();
        }
        for(var key:m.book.stock.keySet())index.register(catalog,key);
        int last=Math.min(index.names.size(),sent+CHUNK);
        b.writeInt(generation);b.writeVarInt(index.names.size());b.writeVarInt(last-sent);
        while(sent<last)AEKey.writeKey(b,index.names.get(sent++));
        var rows=scope==0?List.<Match>of():sorted(m,m.link.resolve((ServerLevel)m.getLevel()));
        offset=Math.min(start,Math.max(0,(rows.size()-1)/SIZE*SIZE));
        var next=rows.subList(offset,Math.min(rows.size(),offset+SIZE)).stream().map(Match::entry).toList();
        // Time passing alone must not invalidate a legitimate click from a slower connection.
        if(!next.equals(visible)) {visible=next;serial++;}
        b.writeVarInt(rows.size());b.writeVarInt(offset);b.writeInt(serial);
        for(int i=0;i<visible.size();i++) {
            var row=rows.get(offset+i);
            var e=row.entry; var r=e.route;
            var out=e.product==null?r.outputs().getFirst():e.product;
            AEKey.writeKey(b,e.ore);b.writeVarLong(row.stock);b.writeByte(row.priority);
            b.writeVarInt(e.slot);b.writeVarInt(row.alternatives);b.writeVarInt(r.circuit());b.writeVarLong(r.consume());
            AEKey.writeKey(b,out.key());b.writeVarLong(out.amount());b.writeDouble(out.probability(m.effectiveTier(),r.recipe()));
            b.writeUtf(row.reason);b.writeResourceLocation(r.recipe().id);b.writeVarInt(r.voltage());
            // One item can occupy several independently rolled output slots on this same circuit.
            var others=r.outputs().stream().filter(o->o!=out&&o.key().equals(out.key())).toList();
            b.writeVarInt(others.size());
            for(var o:others){b.writeVarLong(o.amount());b.writeDouble(o.probability(m.effectiveTier(),r.recipe()));}
        }
    }
    AEItemKey choose(int stamp,int i,int slot) {
        if(serial!=stamp||i<0||i>=visible.size())return null;
        var e=visible.get(i);
        return e.slot==slot?e.ore:null;
    }
    int stamp(){return serial;}
    private static List<Roll> readExtra(FriendlyByteBuf b){
        int count=b.readVarInt();
        if(count==0)return List.of();
        var extra=new ArrayList<Roll>();
        for(int i=0;i<count;i++)extra.add(new Roll(b.readVarLong(),b.readDouble()));
        return List.copyOf(extra);
    }
    void read(FriendlyByteBuf b) {
        int gen=b.readInt();
        if(generation!=gen){names.clear();queryKey="";generation=gen;}
        expected=b.readVarInt();
        for(int n=b.readVarInt();n>0;n--)names.add(AEKey.readKey(b));
        total=b.readVarInt();offset=b.readVarInt();serial=b.readInt();page.clear();
        for(int i=0;i<Math.min(SIZE,total-offset);i++)
            page.add(new Hit((AEItemKey)AEKey.readKey(b),b.readVarLong(),b.readUnsignedByte(),b.readVarInt(),
                    b.readVarInt(),b.readVarInt(),b.readVarLong(),AEKey.readKey(b),b.readVarLong(),b.readDouble(),
                    b.readUtf(),b.readResourceLocation().toString(),b.readVarInt(),readExtra(b)));
    }
}
