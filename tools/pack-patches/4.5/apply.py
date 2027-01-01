
"""Emit only the reviewed 4.4 -> 4.5 KubeJS changes; never edit an instance in place."""
from pathlib import Path
import argparse, hashlib, json, re
OLD = "3ff5e5edf587e444a7184ad000d7b9b7f2b12d773b16ca8801ce0882037885ab"
NEW = "d41af1c97e34dae090a412b00ddfc1c89e30aefc7b7c087b948c079ed94bbf4d"
REMOVED = {
    "gtceu:extractor/extract_borosilicate_glass_block",
    "gtceu:extractor/extract_borosilicate_glass_nugget",
    "gtceu:extractor/extract_fine_borosilicate_glass_wire",
    "gtceu:extractor/extract_honeycomb_block",
    "gtceu:extractor/extract_polyvinyl_butyral_block",
    "gtceu:extractor/extract_polyvinyl_butyral_nugget",
    "gtceu:extractor/extract_polyvinyl_butyral_plate",
    "gtceu:extractor/extract_wax_nugget",
}
def digest(b):
    return hashlib.sha256(b).hexdigest()

def transform(raw):
    if digest(raw) != OLD:
        raise ValueError("Expected the original 4.4 script SHA-256; preserve custom scripts for manual review.")
    text = raw.decode("utf-8")
    match = re.search(r"    var remeltRows = \[\r\n(.*?)\r\n    \]", text, re.S)
    if match is None:
        raise ValueError("Missing pinned remelt table")
    chunks = json.loads("[" + match.group(1) + "]")
    removed = []
    for chunk in chunks:
        for row in chunk.splitlines(keepends=True):
            key = row.split("\t",1)[0]
            if key in REMOVED:
                removed.append(key)
        new = "".join(row for row in chunk.splitlines(keepends=True) if row.split("\t",1)[0] not in REMOVED)
        if new != chunk:
            old_literal = json.dumps(chunk, ensure_ascii=False)
            if text.count(old_literal) != 1:
                raise ValueError("Table chunk did not match exactly")
            text = text.replace(old_literal, json.dumps(new,ensure_ascii=False),1)
    if sorted(removed) != sorted(REMOVED):
        raise ValueError("Expected eight unique non-metal routes")
    changes = {
        "// Verified against the complete accepted GTL-Enhancedcore 7.3.64 / GTLCore 1.2.3.4-fix1 recipe registry.":
        "// Checked against the 4.4 server (7.8.24 / GTLCore 1.2.3.4-fix2). Glass, wax and PVB are non-metals even when registered as ingots.",
        "// Exact current-version metal remelting: 2149 pure metal parts + 289 native cable/pipe routes with verified byproducts.":
        "// Exact current-version metal remelting: 2141 pure metal parts + 289 native cable/pipe routes with verified byproducts.",
    }
    for a,b in changes.items():
        if text.count(a)!=1:
            raise ValueError("Unexpected original metadata")
        text=text.replace(a,b,1)
    result=text.encode("utf8")
    if digest(result)!=NEW:
        raise ValueError("Output does not match the verified 4.5 script")
    return result

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original",type=Path,help="4.4 enhanced_rule_edits.js")
    parser.add_argument("output",type=Path,help="new, nonexistent output directory")
    args=parser.parse_args()
    data=transform(args.original.read_bytes())
    laser=Path(__file__).with_name("enhanced_net_laser_circuits.js").read_text(encoding="utf8").replace("\n","\r\n").encode("utf8")
    if digest(laser)!= "6f5a8f145a2fe176d71d71630a686527e396437be568e2ef369f037c5ed1bda7":
        raise ValueError("Laser recipe source does not match the accepted script")
    args.output.mkdir(parents=True, exist_ok=False)
    (args.output/"enhanced_rule_edits.js").write_bytes(data)
    (args.output/"enhanced_net_laser_circuits.js").write_bytes(laser)
    print("Verified 8 restored non-metal recipes; emitted the two accepted 4.5 scripts only.")
if __name__=="__main__":main()

