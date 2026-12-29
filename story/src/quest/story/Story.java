package quest.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

/** Изолированный предпросмотр расположения сюжетных персонажей, без квестового поведения. */
public final class Story extends JavaPlugin implements Listener {
    private static final String TAG = "polcarstva_story_preview";
    private final List<Actor> actors = new ArrayList<>();
    private World world;

    @Override public void onEnable() {
        // Не создаём декорации в другом мире и не меняем блоки или настройки окружения.
        Path root = getServer().getLevelDirectory().toAbsolutePath().normalize();
        if (!root.endsWith("polcarstva-v3") || !Files.isRegularFile(root.resolve(".polcarstva_build"))) return;
        world = getServer().getWorlds().getFirst();
        try {
            var cfg = new YamlConfiguration();
            cfg.load(Path.of("story", "actors.yml").toFile());
            if (!cfg.getBoolean("preview", false)) return;
            var section = Objects.requireNonNull(cfg.getConfigurationSection("actors"));
            for (String id : List.of("king", "princess", "gerhard", "wraith", "rat", "rider")) {
                var a = Objects.requireNonNull(section.getConfigurationSection(id));
                var p = a.getDoubleList("position");
                if (p.size() != 3 || p.stream().anyMatch(x -> !Double.isFinite(x))) throw new IllegalArgumentException(id);
                actors.add(new Actor(id, a.getString("name", id),
                    new Location(world, p.get(0), p.get(1), p.get(2), (float)a.getDouble("yaw"), 0)));
            }
        } catch (Exception e) {
            getLogger().warning("Предпросмотр отключён: " + e.getMessage());
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, () -> refresh(world.getPlayers().stream().map(Player::getLocation).toList()), 20, 20);
        getLogger().info("Сюжетные персонажи: 6 мест (временные макеты, не оригинальные модели).");
    }

    /** Проверяем расстояние отдельно для каждого места, не загружаем дальние чанки. */
    private void refresh(List<Location> viewers) {
        for (Actor a : actors) {
            boolean near = viewers.stream().anyMatch(p -> p.distanceSquared(a.home) < 48 * 48);
            if (!near || !a.home.isChunkLoaded()) { a.clear(); continue; }
            if (!a.entities.isEmpty() && a.entities.stream().allMatch(Entity::isValid)) continue;
            a.clear();
            try { a.spawn(); }
            catch (RuntimeException e) { a.clear(); getLogger().warning(a.id + ": " + e.getMessage()); }
        }
    }

    private void prepare(LivingEntity e, String name) {
        // Метка квестового моба ставится до появления, иначе фильтр мира его удалит.
        e.addScoreboardTag("quest_mob");
        e.addScoreboardTag(TAG);
        e.setPersistent(false);
        e.setSilent(true);
        e.setInvulnerable(true);
        e.setGravity(false);
        e.setCollidable(false);
        e.customName(Component.text(name + " [макет]"));
        e.setCustomNameVisible(true);
        if (e instanceof Mob m) {
            m.setAI(false);
            m.setAware(false);
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
        }
    }
    private Mannequin mannequin(Location l, String name, Material helmet, Material armor, Material hand) {
        return world.spawn(l, Mannequin.class, m -> {
            prepare(m, name);
            m.setImmovable(true);
            m.setDescription(null);
            var eq = m.getEquipment();
            if (helmet != Material.AIR) eq.setHelmet(new ItemStack(helmet));
            if (armor != Material.AIR) eq.setChestplate(new ItemStack(armor));
            if (hand != Material.AIR) eq.setItemInMainHand(new ItemStack(hand));
        });
    }

    private final class Actor {
        final String id, name;
        final Location home;
        final List<Entity> entities = new ArrayList<>();
        Actor(String id, String name, Location home) { this.id=id; this.name=name; this.home=home; }
        void clear() {
            for (Entity e : entities) if (e.isValid()) e.remove();
            entities.clear();
        }
        void spawn() {
            switch (id) {
                case "king" -> entities.add(mannequin(home, name, Material.GOLDEN_HELMET, Material.GOLDEN_CHESTPLATE, Material.AIR));
                case "princess" -> entities.add(mannequin(home, name, Material.AIR, Material.AIR, Material.WHITE_TULIP));
                case "gerhard" -> entities.add(mannequin(home, name, Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_SWORD));
                case "wraith" -> entities.add(world.spawn(home, Vex.class, e -> { prepare(e, name); e.setCharging(false); e.getEquipment().clear(); }));
                case "rat" -> entities.add(world.spawn(home, Silverfish.class, e -> { prepare(e, name); e.getAttribute(Attribute.SCALE).setBaseValue(2.0); }));
                case "rider" -> {
                    // Фантом служит только временным макетом ездового дракона; настоящий дракон не призывается,
                    // поэтому крепость не подвергается разрушению, не создаётся шкала босса.
                    Phantom mount = world.spawn(home, Phantom.class, e -> { prepare(e, "Дракон"); e.setSize(3); });
                    entities.add(mount);
                    Mannequin rider = mannequin(home.clone().add(0, 1, 0), name, Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_SWORD);
                    entities.add(rider);
                    if (!mount.addPassenger(rider)) throw new IllegalStateException("Не удалось посадить макет всадника");
                }
            }
        }
    }

    // Макеты нельзя атаковать, и они никогда не наносят урон.
    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void damage(EntityDamageEvent e) {
        if (e.getEntity().getScoreboardTags().contains(TAG)
            || e instanceof EntityDamageByEntityEvent d && d.getDamager().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }
    @Override public void onDisable() { for (Actor a : actors) a.clear(); }
}
