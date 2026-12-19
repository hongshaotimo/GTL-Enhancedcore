import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Pattern;
import jdk.jfr.consumer.RecordingFile;

/** Stream JFR binary records; avoid expanding shared metadata into multi-GB JSON. */
public class ChunkProfileSummary {
    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]);
        var starts = new ArrayList<Integer>();
        var phases = new ArrayList<String>();
        var pattern = Pattern.compile("\\[(\\d\\d):(\\d\\d):(\\d\\d)\\].*\\[CHUNK_BENCH\\] BEGIN (\\w+)");
        for (String line : new String(Files.readAllBytes(root.resolve("process.log")),
                java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
            var m = pattern.matcher(line);
            if (m.find()) {
                starts.add(Integer.parseInt(m.group(1)) * 3600 + Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3)));
                phases.add(m.group(4));
            }
        }
        var counts = new HashMap<String, Map<String, Long>>();
        var totals = new HashMap<String, Long>();
        int custom = 0;
        try (var recording = new RecordingFile(root.resolve("chunk-profile.jfr"))) {
            while (recording.hasMoreEvents()) {
                var event = recording.readEvent();
                String name = event.getEventType().getName();
                var local = event.getStartTime().atZone(ZoneId.systemDefault()).toLocalTime();
                String phase = "startup";
                for (int i = 0; i < starts.size(); i++) if (local.toSecondOfDay() >= starts.get(i)) phase = phases.get(i);
                if (name.equals("gtlcore.ThroughputTick") && custom++ < 3) System.out.println(event);
                if (name.equals("jdk.GarbageCollection")) {
                    totals.merge(phase + " GC count", 1L, Long::sum);
                    totals.merge(phase + " GC pause ns", event.getDuration("sumOfPauses").toNanos(), Long::sum);
                }
                if (name.equals("jdk.ObjectAllocationSample")) {
                    String type = event.getClass("objectClass").getName();
                    counts.computeIfAbsent(phase + " ALLOCATION_BYTES_SAMPLED", k -> new HashMap<>())
                            .merge(type, event.getLong("weight"), Long::sum);
                    var stack = event.getStackTrace();
                    if (phase.equals("startup") && stack != null) {
                        for (var frame : stack.getFrames()) {
                            if (frame.getMethod().getName().equals("gatherBlockDrops")) {
                                counts.computeIfAbsent("startup MATERIAL_ALLOCATION_BYTES_SAMPLED", k -> new HashMap<>())
                                        .merge(type, event.getLong("weight"), Long::sum);
                                break;
                            }
                        }
                    }
                }
                if (!name.equals("jdk.ExecutionSample")) continue;
                var thread = event.getThread("sampledThread");
                String threadName = thread.getJavaName().replaceAll("Worker-Main-\\d+", "Worker-Main-*")
                        .replaceAll("Chunk Render Task Executor #\\d+", "Chunk Render Task Executor #*");
                String key = phase + " | " + threadName;
                totals.merge(key + " samples", 1L, Long::sum);
                var stack = event.getStackTrace();
                if (stack == null) continue;
                var seen = new HashSet<String>();
                boolean first = true;
                for (var frame : stack.getFrames()) {
                    var method = frame.getMethod();
                    String id = method.getType().getName() + "." + method.getName();
                    if (first) {
                        counts.computeIfAbsent(key + " LEAF", k -> new HashMap<>()).merge(id, 1L, Long::sum);
                        first = false;
                    }
                    if (seen.add(id)) counts.computeIfAbsent(key + " INCLUSIVE", k -> new HashMap<>()).merge(id, 1L, Long::sum);
                }
            }
        }
        totals.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(System.out::println);
        counts.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(group -> {
            if (!(group.getKey().contains("Server thread") || group.getKey().contains("Render thread")
                    || group.getKey().contains(" | main ") || group.getKey().contains("Worker-Main-*")
                    || group.getKey().contains("ALLOCATION_BYTES"))) return;
            System.out.println("\n" + group.getKey());
            group.getValue().entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(16).forEach(System.out::println);
        });
    }
}
