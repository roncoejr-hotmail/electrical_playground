package playground.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import playground.sim.Part;
import playground.sim.PartKind;
import playground.sim.Pt;

/** Saves the sandbox and lesson progress under ~/.electrical-playground as small line-based text files. */
final class Persistence {
    private static final Path DIR = Path.of(System.getProperty("user.home"), ".electrical-playground");
    private static final Path SANDBOX = DIR.resolve("sandbox.txt");
    private static final Path PROGRESS = DIR.resolve("progress.txt");

    private Persistence() {
    }

    static void saveSandbox(List<Part> parts) {
        StringBuilder sb = new StringBuilder("# kind id ax ay bx by rot broken key=type:value...\n");
        for (Part p : parts) {
            sb.append(p.kind).append(' ').append(p.id).append(' ').append(p.a.x()).append(' ').append(p.a.y()).append(' ')
                    .append(p.b.x()).append(' ').append(p.b.y()).append(' ').append(p.rot).append(' ').append(p.broken);
            for (Map.Entry<String, Object> e : p.props.entrySet()) {
                Object v = e.getValue();
                String t = v instanceof Boolean ? "b" : v instanceof Number ? "n" : "s";
                sb.append(' ').append(e.getKey()).append('=').append(t).append(':').append(String.valueOf(v).replace(' ', '_'));
            }
            sb.append('\n');
        }
        write(SANDBOX, sb.toString());
    }

    static List<Part> loadSandbox() {
        List<String> lines = read(SANDBOX);
        if (lines == null) return null;
        List<Part> out = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) continue;
            try {
                String[] f = line.trim().split(" ");
                Map<String, Object> props = new HashMap<>();
                for (int i = 8; i < f.length; i++) {
                    int eq = f[i].indexOf('=');
                    String key = f[i].substring(0, eq);
                    char type = f[i].charAt(eq + 1);
                    String raw = f[i].substring(eq + 3).replace('_', ' ');
                    props.put(key, type == 'b' ? (Object) Boolean.parseBoolean(raw) : type == 'n' ? (Object) Double.parseDouble(raw) : raw);
                }
                Part p = Part.of(PartKind.valueOf(f[0]), f[1], new Pt(Integer.parseInt(f[2]), Integer.parseInt(f[3])),
                        new Pt(Integer.parseInt(f[4]), Integer.parseInt(f[5])), props);
                p.rot = Integer.parseInt(f[6]);
                p.broken = Boolean.parseBoolean(f[7]);
                out.add(p);
            } catch (RuntimeException e) {
                System.err.println("Skipping unreadable sandbox line: " + line);
            }
        }
        return out;
    }

    static Set<String> loadProgress() {
        List<String> lines = read(PROGRESS);
        Set<String> out = new LinkedHashSet<>();
        if (lines != null) for (String l : lines) if (!l.isBlank()) out.add(l.trim());
        return out;
    }

    static void saveProgress(Set<String> done) {
        write(PROGRESS, String.join("\n", done) + "\n");
    }

    private static List<String> read(Path p) {
        try {
            return Files.exists(p) ? Files.readAllLines(p, StandardCharsets.UTF_8) : null;
        } catch (IOException e) {
            return null;
        }
    }

    private static void write(Path p, String text) {
        try {
            Files.createDirectories(DIR);
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            System.err.println("Could not save " + p + ": " + e.getMessage());
        }
    }
}
