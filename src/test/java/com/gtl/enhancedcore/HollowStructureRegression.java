package com.gtl.enhancedcore;

import com.gtl.enhancedcore.common.structure.HollowStructureResources;
import com.gtl.enhancedcore.common.structure.StructureData;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class HollowStructureRegression {
    private static final String ROOT = "/data/gtl_enhancedcore/structures/";

    static int run() throws Exception {
        var root = Path.of("src/main/resources" + ROOT);
        var hollow = root.resolve("hollow");
        int variants = 0;
        try (var files = Files.walk(root)) {
            for (Path path : files.filter(p -> !p.startsWith(hollow) && p.toString().endsWith(".pattern.gz")).toList()) {
                String relative = root.relativize(path).toString().replace('\\', '/');
                String original = ROOT + relative;
                String variant = ROOT + "hollow/" + relative;
                check(HollowStructureResources.resolve(original, false).equals(original), "disabled: " + relative);
                boolean generated = Files.isRegularFile(hollow.resolve(relative));
                check(HollowStructureResources.resolve(original, true).equals(generated ? variant : original),
                        "enabled: " + relative);
                if (!generated) continue;
                variants++;
                var before = read(original);
                var after = read(variant);
                check(before.size() == after.size(), "depth: " + relative);
                int removed = 0;
                for (int z = 0; z < before.size(); z++) {
                    check(before.get(z).length == after.get(z).length, "height: " + relative);
                    for (int y = 0; y < before.get(z).length; y++) {
                        String from = before.get(z)[y], to = after.get(z)[y];
                        check(from.length() == to.length(), "width: " + relative);
                        if (from.equals(to)) continue;
                        for (int x = 0; x < from.length(); x++) {
                            char cell = from.charAt(x);
                            if (cell == to.charAt(x)) continue;
                            check(to.charAt(x) == ' ' && cell != '@' && cell != '#',
                                    "unexpected geometry change: " + relative + " cell=" + cell);
                            removed++;
                        }
                    }
                }
                check(removed > 0, "empty variant: " + relative);
                if (relative.equals("hydrothermal_leaching_complex.pattern.gz"))
                    check(removed == 104_069, "hydrothermal switch preserves full layout");
            }
        }
        check(variants > 0, "variants exist");
        check(HollowStructureResources.resolve(ROOT + "legacy/compact_high_power.pattern.gz", true)
                .equals(ROOT + "legacy/compact_high_power.pattern.gz"), "inactive legacy geometry retained");
        check(HollowStructureResources.resolve(ROOT + "causality_terminal.pattern.gz", true)
                .equals(ROOT + "causality_terminal.pattern.gz"), "CT-1 always uses the authored pattern");
        return variants;
    }

    private static List<String[]> read(String resource) throws Exception {
        List<String[]> rows = new ArrayList<>();
        StructureData.read(HollowStructureRegression.class.getResourceAsStream(resource)).forEachAisle(rows::add);
        return rows;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
