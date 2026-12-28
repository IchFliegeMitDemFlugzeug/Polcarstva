package quest;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/** Однократная локальная правка ландшафта существующего мира v3. */
final class TerrainCorrection {
    private record Column(int x, int z) {}
    private record Edit(int y, Material before, Material after) {}

    static void apply(JavaPlugin plugin, World world, Path root) throws IOException {
        Path marker = root.resolve(".terrain-v3-1-applied");
        // Не повторять правку после каждого перезапуска, особенно если игроки изменили местность.
        if (Files.exists(marker)) return;
        var columns = new LinkedHashMap<Column, List<Edit>>();
        // Сначала полностью разобрать ресурс, чтобы ошибка формата не поломала половину карты.
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(plugin.getResource("terrain-v3-1.tsv")),
                StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                String[] t = line.split("\t");
                var key = new Column(Integer.parseInt(t[0]), Integer.parseInt(t[2]));
                var edit = new Edit(Integer.parseInt(t[1]),
                        Objects.requireNonNull(Material.matchMaterial(t[3])),
                        Objects.requireNonNull(Material.matchMaterial(t[4])));
                columns.computeIfAbsent(key, k -> new ArrayList<>()).add(edit);
            }
        }
        int changed = 0, skipped = 0;
        for (var entry : columns.entrySet()) {
            var c = entry.getKey();
            var edits = entry.getValue();
            // При изменении игроком любой из запланированных клеток пропускаем столб целиком.
            boolean safe = true;
            for (var e : edits) {
                var current = world.getBlockAt(c.x(),e.y(),c.z()).getType();
                if (current != e.before() && current != e.after()) { safe = false; break; }
            }
            if (!safe) { skipped++; continue; }
            for (var e : edits) {
                var block = world.getBlockAt(c.x(),e.y(),c.z());
                if (block.getType() == e.before()) {
                    // Без промежуточного обрушения гравия и растекания ещё не готового русла.
                    block.setType(e.after(),false);
                    changed++;
                }
            }
        }
        // Сохраняем изменения и помечаем установку. Штатный прогресс обоих миров не удаляется.
        world.save();
        Files.writeString(marker, "changed=" + changed + "\nskipped_columns=" + skipped + "\n");
        plugin.getLogger().info("Terrain v3.1: changed " + changed + " blocks; skipped " + skipped + " columns.");
    }
}
