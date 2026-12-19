"""Offline, read-only GTL-Enhancedcore runtime audit. Python 3.11+, no extra modules.
Scan a built modpack, not just Gradle compile stubs. Report potential signature
collisions separately from proven runtime conflicts. No classes executed.
"""
from collections import Counter, defaultdict
from pathlib import Path
from struct import unpack_from
from zipfile import ZipFile
from io import BytesIO
import argparse, json, re, tomllib, hashlib

class Reader:
    def __init__(self, data):
        self.data, self.i = data, 8
        assert data.startswith(bytes.fromhex("cafebabe"))
        self.cp = [None] * self.u2()
        n = 1
        while n < len(self.cp):
            tag = self.u1()
            if tag == 1:
                size = self.u2()
                self.cp[n] = data[self.i:self.i+size].decode("utf8", "replace")
                self.i += size
            elif tag in (3,4):
                self.cp[n] = unpack_from(">i", data, self.i)[0]
                self.i += 4
            elif tag in (5,6):
                self.i += 8
                n += 1
            elif tag in (7,8,16,19,20):
                self.cp[n] = (tag, self.u2())
            elif tag in (9,10,11,12,17,18):
                self.cp[n] = (tag, self.u2(), self.u2())
            elif tag == 15:
                self.i += 3
            else:
                raise ValueError("Unexpected classfile tag %d" % tag)
            n += 1
        self.flags = self.u2()
        self.name = self.name_of(self.u2())
        self.parent = self.name_of(self.u2())
        self.interfaces = [self.name_of(self.u2()) for _ in range(self.u2())]
        self.fields, self.methods = self.members(), self.members()
        self.ann = self.attrs()
    def u1(self):
        self.i += 1
        return self.data[self.i-1]
    def u2(self):
        self.i += 2
        return unpack_from(">H", self.data, self.i - 2)[0]
    def name_of(self, index):
        return self.cp[self.cp[index][1]] if index else None
    def utf(self): return self.cp[self.u2()]
    def annotation(self):
        a = {"@":self.utf().split("/")[-1].rstrip(";")}
        for _ in range(self.u2()):
            key = self.utf()
            a[key] = self.value()
        return a
    def value(self):
        tag = chr(self.u1())
        if tag == "[": return [self.value() for _ in range(self.u2())]
        if tag == "@": return self.annotation()
        if tag == "e": return [self.utf(), self.utf()]
        return self.utf()
    def attrs(self):
        annotations = []
        for _ in range(self.u2()):
            name = self.utf()
            end = self.i + 4 + unpack_from(">I", self.data, self.i)[0]
            self.i += 4
            if name in ("RuntimeVisibleAnnotations", "RuntimeInvisibleAnnotations"):
                annotations.extend(self.annotation() for _ in range(self.u2()))
            self.i = end
        return annotations
    def members(self):
        return [(self.u2(), self.utf(), self.utf(), self.attrs()) for _ in range(self.u2())]

def load_manifest(z):
    if "META-INF/MANIFEST.MF" not in z.NameToInfo: return {}
    lines = re.sub(r"\r?\n ", "", z.read("META-INF/MANIFEST.MF").decode("utf-8-sig","replace"))
    return dict(line.split(": ", 1) for line in lines.splitlines() if ": " in line)

def mixin_data(r):
    m = next((a for a in r.ann if a["@"] == "Mixin"), {})
    targets = [v[1:-1] for v in m.get("value", [])]
    targets.extend(v.replace(".", "/") for v in m.get("targets", []))
    return targets, m.get("priority"), any(a["@"]=="Pseudo" for a in r.ann)

def hooks(r, mapping):
    for flags, method, desc, ann in r.methods:
        for a in ann:
            kind = a["@"]
            if kind == "Overwrite": selectors = [method + desc]
            elif "method" in a: selectors = a["method"]
            elif kind in ("Accessor", "Invoker"):
                value = a.get("value")
                if not value:
                    raw = re.split(r"(?:^|\$)(?:get|set|is|invoke|call|new|create)(?=[A-Z])",method)[-1]
                    value = raw[:1].lower() + raw[1:] if not raw.isupper() else raw
                selectors = [value]
            else: continue
            for raw in selectors:
                resolved = mapping.get(raw, raw)
                if resolved.startswith("L") and ";" in resolved: resolved = resolved.partition(";")[-1]
                name, sep, sig = resolved.partition("(")
                name = name.rstrip("*").split(":")[0]
                record = dict(kind=kind, handler=method, selector=raw, name=name, descriptor=sep+sig)
                if "cancellable" in a: record["cancellable"] = bool(a["cancellable"])
                if "require" in a: record["require"] = a["require"]
                if "at" in a:
                    ats = a["at"] if isinstance(a["at"], list) else [a["at"]]
                    record["at"] = [{k:mapping.get(v,v) if k=="target" else v for k,v in at.items()
                                     if k in ("value","ordinal","target","shift")} for at in ats]
                yield record

def contributions(cls):
    # A soft-interface prefix is removed by Mixin when the method implements that interface.
    prefixes = [v.get("prefix","") for a in cls.ann if a["@"]=="Implements" for v in a.get("value",[])]
    for flags, name, desc, annotations in cls.methods:
        if name.startswith("<") or any(a["@"] in ("Shadow","Invoker","Accessor") or "method" in a for a in annotations):
            continue
        yield name, desc, "mixinMember"
        for prefix in prefixes:
            if prefix and name.startswith(prefix):
                yield name[len(prefix):], desc, "softInterface"

def classify(rows, injected):
    counts = Counter()
    for row in rows:
        for t in row["targets"]:
            for op in t["hooks"]:
                if op["declaredOnTarget"]: status = "direct"
                elif not t["owners"]: status = "missingClass"
                else:
                    providers = [v for v in injected.get((t["name"], op["name"]), [])
                                 if (not op["descriptor"] or v["descriptor"]==op["descriptor"])
                                 and v["mixin"] != row["mixin"]]
                    if providers:
                        status = "upstreamContribution"
                        op["possibleProviders"] = providers
                    elif any(s["declaredOnTarget"] and s["handler"]==op["handler"] and s["kind"]==op["kind"]
                             and s["name"].startswith("m_") and s["descriptor"]==op["descriptor"] for s in t["hooks"]):
                        status = "srgAlternative"
                    elif op.get("require")==0: status = "optionalAbsent"
                    else: status = "review"
                op["resolution"] = status
                counts["selectors."+status] += 1
    return counts

def audit(args):
    root, folder = args.repo, args.mods
    inventory, zips, configs, deps, nested = [], {}, [], [], []
    classes, unresolved_cfg = defaultdict(list), []
    core = None
    paths = sorted(folder.glob("*.jar"), key=lambda p:p.name.lower())
    for path in paths:
        name, z = path.name, ZipFile(path)
        mf = load_manifest(z)
        toml = tomllib.loads(z.read("META-INF/mods.toml").decode("utf-8-sig")) if "META-INF/mods.toml" in z.NameToInfo else {}
        mods = {m["modId"]:m.get("version","").replace("${file.jarVersion}", mf.get("Implementation-Version","?")) for m in toml.get("mods",[])}
        if "gtl_enhancedcore" in mods:
            if core: raise ValueError("Duplicate GTL-Enhancedcore in supplied mods dir")
            core, deps = name, toml.get("dependencies",{}).get("gtl_enhancedcore", [])
        inventory.append(dict(file=name,mods=mods))
        zips[name] = z
        if "META-INF/jarjar/metadata.json" in z.NameToInfo:
            for spec in json.loads(z.read("META-INF/jarjar/metadata.json"))["jars"]:
                jar = spec["path"]
                nested.append(dict(host=name, path=jar, artifact=spec["identifier"], version=spec["version"]))
                if jar in z.NameToInfo:
                    childname = name + "!" + jar
                    zips[childname] = ZipFile(BytesIO(z.read(jar)))
    if not core: raise ValueError("No gtl_enhancedcore in mods folder")
    with (folder / core).open("rb") as stream:
        digest = hashlib.file_digest(stream,"sha256").hexdigest()
    for name, z in zips.items():
        for f in z.NameToInfo:
            if f.endswith(".class") and not f.startswith("META-INF/"): classes[f[:-6]].append(name)
    if args.libraries:
        lib = args.libraries
        base = lib / "net/minecraftforge/forge" / (args.mc + "-" + args.forge)
        for p in [base / f"forge-{base.name}-client.jar", base / f"forge-{base.name}-universal.jar",
                  *sorted((lib / "net/minecraft/client").glob(args.mc+"-*/client-*-srg.jar"))]:
            z = ZipFile(p)
            zips[p.name] = z
            for f in z.NameToInfo:
                if f.endswith(".class") and not classes.get(f[:-6]): classes[f[:-6]].append(p.name)
    def parse_class(name, preferred=None):
        owners = classes.get(name, [])
        if not owners: return None
        z = zips[preferred if preferred in owners else owners[0]]
        return Reader(z.read(name + ".class"))
    for host, z in zips.items():
        mf = load_manifest(z)
        declared = [s.strip() for s in mf.get("MixinConfigs","").split(",") if s.strip()]
        for cfg in declared:
            owner = next((jar for jar in [host,*zips] if cfg in zips[jar].NameToInfo), None)
            if owner is None:
                unresolved_cfg.append([host,cfg])
                continue
            if not any(x[:2]==(owner,cfg) for x in configs): configs.append((owner,cfg,True))
        for cfg in z.NameToInfo:
            if (cfg.endswith(".json") and "mixin" in cfg.lower() and "refmap" not in cfg.lower()
                and "/" not in cfg and cfg not in declared and not any(x[:2]==(host,cfg) for x in configs)):
                configs.append((host,cfg,False))
    policy = (root/"src/main/java/com/gtl/enhancedcore/common/config/ForeignMachineMixinPolicy.java").read_text("utf-8-sig")
    def policy_set(field):
        return set(re.findall('"([^"]+)"',policy.partition(field + " = Set.of(")[-1].partition(");")[0]))
    structures, enhancements = policy_set("STRUCTURE_MIXINS"), policy_set("ENHANCEMENT_MIXINS")
    target_hooks, active, unused, core_rows = defaultdict(list), set(), [], []
    injected, relaxed, inactive_missing = defaultdict(list), [], []
    missing_mixins, unreadable, config_table, counts = [], [], [], Counter()
    for host,cfg,declared in configs:
        z = zips[host]
        payload = z.read(cfg).decode("utf-8-sig")
        try:
            config = json.loads(payload)
        except ValueError:
            try:
                # Some Mixin configs use a trailing array comma. Preserve that caveat in the output.
                config = json.loads(re.sub(r",(?=\s*(?:\]|\}))", "", payload))
                relaxed.append([host,cfg])
            except ValueError:
                unreadable.append([host,cfg])
                continue
        if "package" not in config: continue
        counts["declaredConfigs" if declared else "discoveredConfigs"] += 1
        mapping = {}
        if config.get("refmap") in z.NameToInfo:
            mapping = json.loads(z.read(config["refmap"]))["mappings"]
        config_table.append(dict(file=host, config=cfg, declared=declared, plugin=config.get("plugin"), counts={k:len(config.get(k,[])) for k in ("mixins","client","server")}))
        for side in ("mixins", "client", "server"):
            for entry in config.get(side, []):
                if not isinstance(entry,str): continue
                name = (config["package"]+"."+entry).replace(".", "/")
                r = parse_class(name, host)
                if not r:
                    (missing_mixins if declared else inactive_missing).append([host,cfg,entry])
                    continue
                targets,priority,pseudo = mixin_data(r)
                if priority is None: priority = config.get("mixinPriority",1000)
                counts["declaredMixinEntries" if declared else "discoveredMixinEntries"] += 1
                operations = list(hooks(r,mapping.get(name,{})))
                if host==core:
                    counts["core."+side] += 1
                    active.add(name)
                    gate = "either" if entry=="gtceu.GtlMegastructurePatternMixin" else "structure" if entry in structures else "enhancement" if entry in enhancements else "shared"
                    row = dict(mixin=entry, side=side, machinePolicy=gate, priority=priority, pseudo=pseudo, targets=[])
                    core_rows.append(row)
                for target in targets:
                    if host!=core and declared:
                        for method, desc, kind in contributions(r):
                            injected[target,method].append(dict(file=host,mixin=name,descriptor=desc,kind=kind))
                    if host==core:
                        cls = parse_class(target)
                        methods = [(n,d) for f,n,d,a in cls.methods] if cls else []
                        fields = [n for f,n,d,a in cls.fields] if cls else []
                        ops = []
                        for op in operations:
                            found = op["name"] in fields if op["kind"]=="Accessor" else any(
                                op["name"]==n and (not op["descriptor"] or op["descriptor"]==d) for n,d in methods)
                            ops.append(dict(op, declaredOnTarget=found if cls else None))
                        row["targets"].append(dict(name=target, owners=classes.get(target,[]), hooks=ops))
                    for op in operations:
                        if op["kind"] in ("Accessor","Invoker"): continue
                        target_hooks[target,op["name"]].append(dict(file=host, mixin=name, side=side,
                              priority=priority, manifest=declared, **op))
    collisions, seen = [], set()
    for (target, method), sites in sorted(target_hooks.items()):
        for i, left in enumerate(sites):
            if left["file"] != core: continue
            for j, right in enumerate(sites):
                if i==j or (left["mixin"]==right["mixin"] and left["file"]==right["file"]): continue
                if left["descriptor"] and right["descriptor"] and left["descriptor"]!=right["descriptor"]: continue
                if {left["side"],right["side"]}=={"server","client"}: continue
                key = (target,method,min(i,j),max(i,j))
                if key in seen: continue
                seen.add(key)
                risk="sharedMethod"
                if "Overwrite" in (left["kind"],right["kind"]): risk="overwrite"
                elif left["kind"]==right["kind"]=="Redirect" and any(
                      l.get("target")==r.get("target") and l.get("value")==r.get("value")
                      and ("ordinal" not in l or "ordinal" not in r or l["ordinal"]==r["ordinal"])
                      for l in left.get("at",[]) for r in right.get("at",[])): risk="sameRedirect"
                elif left.get("cancellable") and right.get("cancellable") and any(
                      l["value"]==r["value"]=="HEAD" for l in left.get("at",[]) for r in right.get("at",[])): risk="cancellableHeads"
                collisions.append(dict(target=target,method=method,otherMod=right["file"]!=core,risk=risk,left=left,right=right))
    allmods = defaultdict(list)
    for lib in inventory:
        for ident, version in lib["mods"].items():
            allmods[ident].append({"file":lib["file"],"version":version})
    allmods["forge"].append({"version":args.forge})
    allmods["minecraft"].append({"version":args.mc})
    for dep in deps: dep["providers"]=allmods.get(dep["modId"],[])
    own_classes = sorted(c for c,owners in classes.items() if core in owners)
    for c in own_classes:
        if c.startswith("com/gtl/enhancedcore/mixin/") and c not in active:
            r = parse_class(c,core)
            if any(a["@"]=="Mixin" for a in r.ann): unused.append(c)
    counts.update(classify(core_rows, injected))
    counted_targets = [t for row in core_rows for t in row["targets"]]
    counts.update(dict(topLevelJars=len(inventory), embeddedCandidates=len(nested), distinctTopLevelModIds=len(allmods)-2,
             registeredCoreMixins=len(active), dormantCoreMixins=len(unused), targetBindings=len(counted_targets),
             distinctTargets=len({t["name"] for t in counted_targets}),
             unresolvedTargets=sum(not t["owners"] for t in counted_targets),
             missingRequiredIds=sum(dep["mandatory"] and not dep["providers"] for dep in deps),
             notDeclaredOnBase=sum(op["declaredOnTarget"] is False for t in counted_targets for op in t["hooks"]),
             eachTargetSelectors=sum(len(t["hooks"]) for t in counted_targets)))
    by_kind = Counter(s["left"]["kind"]+"+"+s["right"]["kind"] for s in collisions
                      if s["otherMod"] and s["risk"]=="overwrite")
    by_family = Counter(r["mixin"].split(".")[0] for r in core_rows)
    gates = Counter(r["machinePolicy"] for r in core_rows)
    report=dict(summary=counts, integrations=by_family, machineGates=gates, externalOverwriteIntersections=by_kind,
                core=core, coreSha256=digest, mods=inventory, dependencies=deps, nestedCandidates=nested, mixinConfigs=config_table,
                unresolvedConfigs=unresolved_cfg, unreadableConfigs=unreadable, missingMixins=missing_mixins, relaxedConfigs=relaxed, missingDiscoveredMixins=inactive_missing,
                duplicateTopLevelModIds={m:v for m,v in allmods.items() if len(v)>1},
                hooks=core_rows, dormantMixins=unused, intersections=collisions,
                notes=["Candidate intersections are not proof of an active conflict. Plugins, side, defaults, constraints, slices, and other transformations may alter applicability.",
                       "Declared means listed in MixinConfigs. Discovered configs may not load. JarJar entries are candidates, not resolved winners.",
                       "Class names use JVM internal slash form. Selector check compares declared members, then separately flags contributors and SRG alternatives. Inherited members, injection points and ASM-only patches need runtime validation.",
                       "Versions are recorded without simulating Forge/Maven range or nested dependency selection.",
                       "machinePolicy classifies the machine switches separately from dependency/side filtering."])
    for z in zips.values(): z.close()
    args.output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(counts))
    print("external overwrite intersections",dict(by_kind))
    for ext in (False,True):
        print("external" if ext else "internal",Counter(c["risk"] for c in collisions if c["otherMod"]==ext))
    if missing_mixins or unreadable or unresolved_cfg: print("Unresolved:",len(missing_mixins), unreadable, unresolved_cfg)
    if args.strict and (counts["selectors.review"] or counts["unresolvedTargets"] or counts["missingRequiredIds"]
                        or report["duplicateTopLevelModIds"] or missing_mixins or unresolved_cfg or unreadable):
        raise SystemExit(1)

if __name__=="__main__":
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--mods",type=Path, required=True)
    ap.add_argument("--libraries",type=Path,help="Minecraft libraries directory, including Forge and client SRG jars.")
    ap.add_argument("--repo",type=Path,default=Path.cwd())
    ap.add_argument("--mc",default="1.20.1")
    ap.add_argument("--forge",default="47.4.16")
    ap.add_argument("--output",type=Path,required=True)
    ap.add_argument("--strict",action="store_true",help="Fail on missing IDs/classes/configs or selectors needing review.")
    audit(ap.parse_args())
