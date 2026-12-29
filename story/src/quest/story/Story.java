package quest.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.profile.PlayerTextures;
import org.joml.Matrix4f;

/** Расстановка оригинальных персонажей без боевого поведения и изменения мира. */
public final class Story extends JavaPlugin implements Listener {
    private static final String TAG = "polcarstva_story_actor";
    private static final UUID PACK = UUID.fromString("65e9faab-4bd0-4101-b301-b7203256a804");
    private static final String URL = "https://raw.githubusercontent.com/IchFliegeMitDemFlugzeug/Polcarstva/main/story/actors-pack.zip";
    private static final byte[] HASH = HexFormat.of().parseHex("bec661db4cbee43702b79f34d235190a1cd218e7");
    private final List<Actor> actors = new ArrayList<>();
    private final Map<String,Rig> rigs = new HashMap<>();
    private World world;
    private int tick;

    @Override public void onEnable() {
        // Не создаём декорации в другом мире и не меняем блоки или настройки окружения.
        Path root = getServer().getLevelDirectory().toAbsolutePath().normalize();
        if (!root.endsWith("polcarstva-v3") || !Files.isRegularFile(root.resolve(".polcarstva_build"))) return;
        world = getServer().getWorlds().getFirst();
        try {
            var cfg = new YamlConfiguration();
            cfg.load(Path.of("story", "actors.yml").toFile());
            if (!cfg.getBoolean("enabled", false)) return;
            var section = Objects.requireNonNull(cfg.getConfigurationSection("actors"));
            for (String id : List.of("king", "princess", "gerhard", "wraith", "rat", "rider", "herald")) {
                var a = Objects.requireNonNull(section.getConfigurationSection(id));
                var p = a.getDoubleList("position");
                if (p.size() != 3 || p.stream().anyMatch(x -> !Double.isFinite(x))) throw new IllegalArgumentException(id);
                actors.add(new Actor(id, a.getString("name", id),
                    new Location(world, p.get(0), p.get(1), p.get(2), (float)a.getDouble("yaw"), 0)));
            }
            for(String id:List.of("dragon","rider","wraith","rat")) rigs.put(id,new Rig(id));
        } catch (Exception e) {
            actors.clear();
            getLogger().warning("Сюжетные персонажи отключены: " + e.getMessage());
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getScheduler().runTaskTimer(this, () -> {
            tick+=2;
            if(tick%20==2) refresh(world.getPlayers().stream().map(Player::getLocation).toList());
            for(Actor a:actors) for(MovingModel model:a.models) model.update(tick);
        }, 12, 2);
        getLogger().info("Сюжетные персонажи: 7 мест; оригинальные модели и скины.");
    }

    @EventHandler public void join(PlayerJoinEvent e) {
        // Независимый пакет добавляется поверх пакета звуков и жителей, не заменяя его.
        e.getPlayer().addResourcePack(PACK,URL,HASH,"Полцарства • сюжетные персонажи",false);
    }

    /** Для всех игроков одно расположение. Дальние чанки не загружаются принудительно. */
    private void refresh(List<Location> viewers) {
        for (Actor a : actors) {
            double radius=a.entities.isEmpty()?48:64;
            boolean near = viewers.stream().anyMatch(p -> p.distanceSquared(a.home) < radius*radius);
            if (!near || !a.home.isChunkLoaded()) { a.clear(); continue; }
            if (!a.entities.isEmpty() && a.entities.stream().allMatch(Entity::isValid)) continue;
            a.clear();
            try { a.spawn(); }
            catch (RuntimeException e) { a.clear(); getLogger().warning(a.id + ": " + e.getMessage()); }
        }
    }

    private void prepare(Entity e) {
        // Метка квестового моба ставится до появления, иначе фильтр мира его удалит.
        e.addScoreboardTag("quest_mob");
        e.addScoreboardTag(TAG);
        e.setPersistent(false);
        e.setSilent(true);
        e.setInvulnerable(true);
        e.setGravity(false);
        if(e instanceof LivingEntity living) living.setCollidable(false);
        if (e instanceof Mob m) {
            m.setAI(false);
            m.setAware(false);
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
        }
    }
    private Mannequin mannequin(Location l, String name, String id) {
        return world.spawn(l, Mannequin.class, m -> {
            prepare(m);
            m.setImmovable(true);
            m.setDescription(null);
            m.customName(Component.text(name));
            m.setCustomNameVisible(false);
            var profile=ResolvableProfile.resolvableProfile().skinPatch(p->p.body(new NamespacedKey("quest_story","entity/"+id))
                .model(id.equals("princess")||id.equals("herald")?PlayerTextures.SkinModel.SLIM:PlayerTextures.SkinModel.CLASSIC)).build();
            m.setProfile(profile);
            if(id.equals("gerhard")) m.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
        });
    }

    private final class MovingModel {
        final Rig rig;
        final Matrix4f placement;
        final List<ItemDisplay> displays = new ArrayList<>();
        MovingModel(Actor actor,String id,float y,float z) {
            rig=rigs.get(id);
            // У исходных моделей морда ориентирована на -Z. Поворот согласуем с yaw Minecraft.
            placement=new Matrix4f().rotateY((float)Math.toRadians(180-actor.home.getYaw())).translate(0,y,z);
            Location origin=actor.home.clone();
            origin.setYaw(0);origin.setPitch(0);
            for(int i=0;i<rig.parts.length;i++){
                final int part=i;
                ItemStack stack = new ItemStack(Material.PAPER);
                stack.editMeta(m->m.setItemModel(new NamespacedKey("quest_story",rig.parts[part])));
                ItemDisplay display=world.spawn(origin,ItemDisplay.class,d->{
                    prepare(d);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setItemStack(stack);
                    d.setDisplayWidth(24);
                    d.setDisplayHeight(16);
                    d.setViewRange(1.0f);
                    d.setInterpolationDuration(2);
                    d.setTransformationMatrix(rig.matrix("idle",tick,part,placement));
                });
                displays.add(display);actor.entities.add(display);
            }
        }
        void update(int tick){
            for(int i=0;i<displays.size();i++){
                ItemDisplay d=displays.get(i);
                if(!d.isValid())continue;
                d.setInterpolationDelay(0);
                d.setTransformationMatrix(rig.matrix("idle",tick,i,placement));
            }
        }
    }

    private final class Actor {
        final String id, name;
        final Location home;
        final List<Entity> entities = new ArrayList<>();
        final List<MovingModel> models = new ArrayList<>();
        Actor(String id, String name, Location home) { this.id=id; this.name=name; this.home=home; }
        void clear() {
            for (Entity e : entities) if (e.isValid()) e.remove();
            entities.clear();models.clear();
        }
        void spawn() {
            switch (id) {
                case "king","princess","gerhard" -> entities.add(mannequin(home,name,id));
                case "wraith","rat" -> models.add(new MovingModel(this,id,0,0));
                case "rider" -> {
                    // Два скелета закреплены в одной системе координат; всадник сидит на спине дракона.
                    models.add(new MovingModel(this,"dragon",0,0));
                    models.add(new MovingModel(this,"rider",1.14f,-.35f));
                }
                case "herald" -> {
                    Horse horse=world.spawn(home,Horse.class,h->{
                        prepare(h);h.setAdult();h.setTamed(true);h.setColor(Horse.Color.BROWN);
                        h.setStyle(Horse.Style.NONE);h.getInventory().setSaddle(new ItemStack(Material.SADDLE));
                    });
                    entities.add(horse);
                    Mannequin herald=mannequin(home.clone().add(0,1,0),name,id);
                    entities.add(herald);
                    if(!horse.addPassenger(herald))throw new IllegalStateException("Не удалось посадить глашатая");
                }
            }
        }
    }

    @EventHandler(priority=EventPriority.HIGHEST, ignoreCancelled=true)
    public void damage(EntityDamageEvent e) {
        if (e.getEntity().getScoreboardTags().contains(TAG)
            || e instanceof EntityDamageByEntityEvent d && d.getDamager().getScoreboardTags().contains(TAG)) e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interact(PlayerInteractEntityEvent e){
        if(e.getRightClicked().getScoreboardTags().contains(TAG))e.setCancelled(true);
    }
    @Override public void onDisable() { for (Actor a : actors) a.clear(); }
}
