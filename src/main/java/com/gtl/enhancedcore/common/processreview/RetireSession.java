package com.gtl.enhancedcore.common.processreview;

import static com.gtl.enhancedcore.common.processreview.RetireData.*;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableMultiblockMachine;
import com.gtl.enhancedcore.GTLEnhancedcore;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Server-authoritative route changes. Confirming a preview affects planning, never the provider inventory. */
final class RetireSession {
    private static final int MAX_ROWS=8192;
    private enum Stage { READ, PAIR, HISTORY, SEND, IDLE }
    private record Choice(Route view, RouteRule rule) {}

    private final ReviewScanner scan;
    private final ReviewIndex index;
    private final RouteBook book;
    private final int revision;
    private final WorkableMultiblockMachine host;
    private final boolean history;
    private final List<Choice> choices=new ArrayList<>(), selected=new ArrayList<>();
    private final Map<RouteSite.Address,Integer> locations=new HashMap<>();
    private final Map<Integer,RouteSite> sites=new HashMap<>();
    private final Map<IPatternDetails,List<Integer>> groups=new LinkedHashMap<>();
    private final Map<AEKey,List<Integer>> targets=new HashMap<>();
    private final List<RouteRule> records;
    private Iterator<List<Integer>> pending;
    private List<Integer> source;
    private List<Integer> options;
    private int cursor, next, sent;
    private Stage stage=Stage.READ;
    private Step step=Step.LOADING;
    private long token=nonce();

    RetireSession(ReviewScanner scan, ReviewIndex index, WorkableMultiblockMachine host, boolean history) {
        this.scan=scan;
        this.index=index;
        this.host=host;
        this.history=history;
        book=RouteBook.get(scan.player.server);
        revision=book.revision();
        records=history?book.history():List.of();
        send(Status.READY,0,List.of());
    }
    private static long nonce() { return ThreadLocalRandom.current().nextLong(); }
    boolean active() { return stage!=Stage.IDLE; }
    boolean known(Command command) { return command.token()==token; }
    int targetFor(int index,int id) {
        if (active() || id<0 || id>=choices.size()) return -1;
        var route=choices.get(id).view;
        return route.origins().contains(index) ? route.target() : -1;
    }
    private RouteSite site(int i) { return sites.computeIfAbsent(i,k->RouteSite.of(scan.entries.get(k))); }

    private void send(Status reason,int total,List<Route> list) {
        ReviewNetwork.send(scan.player,new Update(scan.id,token,history,step,reason,sent,total,list));
    }
    private void stop(Status reason) {
        stage=Stage.IDLE;
        token=nonce();
        sent=0;
        step=reason==Status.READY?Step.DONE:Step.STOPPED;
        send(reason,0,List.of());
    }
    private void start(Step page) {
        step=page; sent=0; stage=Stage.SEND; token=nonce(); sendPage();
    }
    private void sendPage() {
        var data=step==Step.LIST?choices:selected;
        int end=Math.min(sent+BATCH,data.size());
        send(data.isEmpty()?Status.EMPTY:Status.READY,data.size(),data.subList(sent,end).stream().map(Choice::view).toList());
        sent=end;
        if (sent==data.size()) stage=Stage.IDLE;
    }

    void tick(long until) {
        try {
            if ((!history && !scan.canFill()) || !scan.valid() || book.revision()!=revision) { stop(Status.CHANGED);return; }
            if (stage==Stage.SEND) { sendPage(); return; }
            do {
                if (choices.size()>=MAX_ROWS) { stop(Status.LIMIT);return; }
                switch (stage) {
                    case READ -> {
                        if (cursor<scan.entries.size()) read(cursor++);
                        else if (history) { stage=Stage.HISTORY;cursor=records.size()-1; }
                        else { pending=groups.values().iterator();stage=Stage.PAIR; }
                    }
                    case HISTORY -> {
                        if (cursor<0) {start(Step.LIST);return;}
                        history(records.get(cursor--));
                    }
                    case PAIR -> {
                        if (source==null) {
                            if (!pending.hasNext()) {start(Step.LIST);return;}
                            source=pending.next();
                            options=targets.getOrDefault(scan.entries.get(source.getFirst()).primary(),List.of());
                            next=0;
                        }
                        if (next<options.size()) pair(source,options.get(next++));
                        if (next==options.size()) source=null;
                    }
                    default -> {return;}
                }
            } while (System.nanoTime()<until);
        } catch (RuntimeException error) { failed(error); }
    }

    private void read(int id) {
        var entry=scan.entries.get(id);
        if (history) { locations.put(RouteSite.Address.of(entry),id);return; }
        var state=entry.finding().state();
        if (state!=ReviewData.State.MATCH && state!=ReviewData.State.CATALYST || entry.primary()==null) return;
        if (!entry.source().readable(scan.player,scan.hand,scan.grid)) return;
        if (FillTarget.attached(scan,host,entry.source()))
            targets.computeIfAbsent(entry.primary(),k->new ArrayList<>()).add(id);
        if (state!=ReviewData.State.MATCH || entry.finding().size()==0) return;
        var live=site(id).resolve(scan.player.server,null);
        if (live!=null && live.grid()==scan.grid)
            groups.computeIfAbsent(live.pattern(),k->new ArrayList<>()).add(id);
    }

    private void pair(List<Integer> ids,int dest) {
        if (ids.contains(dest)) return;
        var first=scan.entries.get(ids.getFirst());
        var to=scan.entries.get(dest);
        var recipe=to.finding().current();
        if (recipe==null || recipe==first.finding().current() || !first.primary().equals(to.primary())) return;
        if (ids.size()>MAX_GROUP) {
            add(List.of(ids.getFirst()),dest,null,Status.LIMIT);
            return;
        }
        RouteRule rule=null;
        Status status=Status.BLOCKED;
        try {
            var route=new FillRecipe(index,recipe,to.primary());
            rule=new RouteRule(ids.stream().map(this::site).toList(),site(dest),host.getPos(),host.getDefinition().getId(),
                    recipe.id,route.circuit,route.fixed.size());
            var check=book.validate(List.of(rule),false);
            if (check!=Status.READY) status=check;
            else if (ids.stream().anyMatch(i->scan.entries.get(i).finding().current()!=first.finding().current()))
                rule.issue=FillData.Reason.AMBIGUOUS;
            else if (rule.check(scan.player.server,index,false)!=null && to.finding().state()==ReviewData.State.MATCH)
                status=Status.READY;
        } catch (RuntimeException unsupported) {
            GTLEnhancedcore.LOGGER.debug("Unusable process route {}",recipe.id,unsupported);
        }
        // A large result set must not retain a decoded recipe or live block references for every pair.
        if (rule!=null) rule.reset();
        add(ids,dest,rule,status);
    }

    private int lookup(RouteSite endpoint) {
        Integer id=locations.get(endpoint.address());
        return id!=null && site(id).equals(endpoint) && scan.entries.get(id).source()
                .readable(scan.player,scan.hand,scan.grid) ? id : -1;
    }

    private void history(RouteRule rule) {
        var ids=new ArrayList<Integer>();
        for (var old:rule.origins) {
            int id=lookup(old);
            if (id<0) return;
            ids.add(id);
        }
        add(ids,lookup(rule.target),rule,rule.restored!=0 ? Status.RESTORED
                : book.active(rule)?Status.ACTIVE:Status.FALLBACK);
    }

    private void add(List<Integer> ids,int dest,RouteRule rule,Status status) {
        var issue=rule!=null && (status==Status.BLOCKED || status==Status.FALLBACK) ? rule.issue : FillData.Reason.OK;
        choices.add(new Choice(new Route(choices.size(),List.copyOf(ids),dest,rule==null?-1:rule.circuit,
                rule==null?0:rule.fixed,status,issue,rule==null?0:rule.created),rule));
    }

    void command(Command request) {
        if (!known(request) || stage!=Stage.IDLE) return;
        try {
            if (step==Step.PREVIEW && request.op()==Op.BACK) {
                selected.clear(); start(Step.LIST); return;
            }
            boolean preview=step==Step.LIST && request.op()==Op.PREVIEW;
            if (!preview && !(step==Step.PREVIEW && request.op()==Op.CONFIRM)) return;
            if (preview) {
                int slots=0;
                var seen=new HashSet<Integer>();
                for (int id:request.ids()) {
                    if (id<0 || id>=choices.size()) {stop(Status.CHANGED);return;}
                    var chosen=choices.get(id);
                    if (!chosen.view.status().selectable() || !seen.add(chosen.view.first())) {stop(Status.CONFLICT);return;}
                    if ((slots+=chosen.view.origins().size())>MAX_GROUP || selected.size()>=MAX_SELECT) {stop(Status.LIMIT);return;}
                    selected.add(chosen);
                }
            }
            if (book.revision()!=revision || !scan.valid() || !history && !scan.canFill()) {stop(Status.CHANGED);return;}
            Status validate=book.validate(selected.stream().map(Choice::rule).toList(),history);
            if (validate!=Status.READY) {stop(validate);return;}
            var links=new LinkedHashMap<RouteRule,RoutePlans.Link>();
            for (var choice:selected) {
                var rule=choice.rule;
                for (int id:choice.view.origins()) {
                    var entry=scan.entries.get(id);
                    if (!entry.source().readable(scan.player,scan.hand,scan.grid)) {stop(Status.CHANGED);return;}
                    var stack=entry.source().inventory().getStackInSlot(entry.slot());
                    if (stack.getCount()!=1 || !entry.pattern().matches(stack) || !history && !scan.unchanged(entry)) {
                        stop(Status.CHANGED);return;
                    }
                }
                if (history) links.put(rule,null);
                else {
                    var to=scan.entries.get(choice.view.target());
                    if (!FillTarget.attached(scan,host,to.source()) || !scan.unchanged(to)) {stop(Status.CHANGED);return;}
                    var link=rule.check(scan.player.server,index,preview);
                    if (link==null || link.service()!=scan.grid.getCraftingService()) {stop(Status.CHANGED);return;}
                    links.put(rule,link);
                }
            }
            if (preview) start(Step.PREVIEW);
            else {
                book.apply(links,history);
                stop(Status.READY);
            }
        } catch (RuntimeException error) { failed(error); }
    }

    private void failed(RuntimeException error) {
        GTLEnhancedcore.LOGGER.warn("Unable to verify process route selection",error);
        stop(Status.FAILED);
    }
}
