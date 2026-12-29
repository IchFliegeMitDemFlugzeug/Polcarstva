package quest.story;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.attribute.Attribute;
import org.joml.Vector3f;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.profile.PlayerTextures;
import org.joml.Matrix4f;

/** Расстановка оригинальных персонажей без AI и изменения мира, с проверяемыми целями для ударов. */
public final class Story extends JavaPlugin implements Listener {
    private static final String TAG = "polcarstva_story_actor";
    private static final UUID PACK = UUID.fromString("65e9faab-4bd0-4101-b301-b7203256a804");
    private static final String URL = "https://raw.githubusercontent.com/IchFliegeMitDemFlugzeug/Polcarstva/main/story/actors-pack.zip";
    private static final byte[] HASH = HexFormat.of().parseHex("112e2e7f0723a83857d06e96603b1d995ddcb722");
    private final List<Actor> actors = new ArrayList<>();
    private final Map<String,Rig> rigs = new HashMap<>();
    private final Map<UUID,MovingModel> hitboxes = new HashMap<>();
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
            if(a.defeated) continue;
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
        final Actor actor;
        final String id;
        final Matrix4f placement;
        final List<Slime> targets = new ArrayList<>();
        private String clip = "idle";
        private int clipStart;
        final List<ItemDisplay> displays = new ArrayList<>();
        MovingModel(Actor actor,String id,float y,float z) {
            this.actor=actor;this.id=id;rig=rigs.get(id);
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
                    d.setTransformationMatrix(rig.matrix("idle",tick,part,placement,true));
                });
                displays.add(display);actor.entities.add(display);
            }
            // Живая, невидимая цель, привязанная к торсу, а не к визуальным ItemDisplay.
            // Второй объём крысы покрывает голову; урон поступает в общий запас здоровья.
            switch(id) {
                case "rat" -> { target(0,0,.18f,3,24); target(0,.35f,-.95f,2,24); }
                case "dragon" -> target(0,.35f,0,4,60);
                case "rider" -> target(0,.35f,0,2,30);
            }
        }
        void target(float x,float y,float z,int size,double health) {
            Vector3f p=placement.transformPosition(new Vector3f(x,y,z));
            Location l=actor.home.clone().add(p.x,p.y,p.z);
            Slime target=world.spawn(l,Slime.class,m->{
                prepare(m);
                m.setSize(size);
                m.setInvisible(true);
                m.setInvulnerable(false);
                var hp=Objects.requireNonNull(m.getAttribute(Attribute.MAX_HEALTH));
                hp.setBaseValue(health);m.setHealth(health);
                Objects.requireNonNull(m.getAttribute(Attribute.KNOCKBACK_RESISTANCE)).setBaseValue(1);
            });
            if(!target.isValid())throw new IllegalStateException("Не создан объём попадания "+id);
            targets.add(target);actor.entities.add(target);hitboxes.put(target.getUniqueId(),this);
        }
        Slime primary(){return targets.getFirst();}
        void play(String name) {
            if(rig.clips.containsKey(name)){clip=name;clipStart=tick;}
        }
        void update(int tick){
            if(!clip.equals("idle")&&!clip.equals("death")&&tick-clipStart>=rig.duration(clip))clip="idle";
            boolean loop=clip.equals("idle");
            int elapsed=loop?tick:tick-clipStart;
            for(int i=0;i<displays.size();i++){
                ItemDisplay d=displays.get(i);
                if(!d.isValid())continue;
                d.setInterpolationDelay(0);
                d.setTransformationMatrix(rig.matrix(clip,elapsed,i,placement,loop));
            }
        }
    }

    private final class Actor {
        final String id, name;
        final Location home;
        final List<Entity> entities = new ArrayList<>();
        final List<MovingModel> models = new ArrayList<>();
        boolean defeated;
        Actor(String id, String name, Location home) { this.id=id; this.name=name; this.home=home; }
        void clear() {
            for (Entity e : entities) { hitboxes.remove(e.getUniqueId()); if (e.isValid()) e.remove(); }
            entities.clear();models.clear();
        }
        void spawn() {
            switch (id) {
                case "king","princess","gerhard" -> entities.add(mannequin(home,name,id));
                case "wraith","rat" -> models.add(new MovingModel(this,id,0,0));
                case "rider" -> {
                    // Два скелета закреплены в одной системе координат; всадник сидит на спине дракона.
                    models.add(new MovingModel(this,"dragon",0,0));
                    models.add(new MovingModel(this,"rider",1.27f,-.16f));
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
        if(e instanceof EntityDamageByEntityEvent d && d.getDamager().getScoreboardTags().contains(TAG)){
            e.setCancelled(true); return;
        }
        if(!e.getEntity().getScoreboardTags().contains(TAG))return;
        MovingModel model=hitboxes.get(e.getEntity().getUniqueId());
        if(model==null||model.actor.defeated){e.setCancelled(true);return;}
        // Временные цели получают именно боевой урон, не погибают от окружения.
        if(!(e instanceof EntityDamageByEntityEvent)&&e.getCause()!=EntityDamageEvent.DamageCause.CUSTOM){
            e.setCancelled(true);return;
        }
        if(!e.getEntity().equals(model.primary())){
            e.setCancelled(true);
            model.primary().damage(e.getDamage(),e.getDamageSource());
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void hurt(EntityDamageEvent e){
        MovingModel model=hitboxes.get(e.getEntity().getUniqueId());
        if(model!=null&&e.getFinalDamage()>0)model.play("hurt");
    }
    @EventHandler
    public void death(EntityDeathEvent e){
        MovingModel model=hitboxes.get(e.getEntity().getUniqueId());
        if(model==null)return;
        e.getDrops().clear();e.setDroppedExp(0);
        Actor a=model.actor;
        // Это этап проверки персонажей, без сценария боя и наград.
        // Сцена исчезает после смерти цели и не восстанавливается до рестарта.
        a.defeated=true;
        for(MovingModel other:a.models)for(Slime target:other.targets){
            hitboxes.remove(target.getUniqueId());
            if(!target.equals(e.getEntity()))target.remove();
        }
        model.play("death");
        int delay=model.rig.clips.containsKey("death")?model.rig.duration("death"):1;
        getServer().getScheduler().runTaskLater(this,a::clear,delay+2L);
    }
    @EventHandler
    public void split(SlimeSplitEvent e){
        if(e.getEntity().getScoreboardTags().contains(TAG))e.setCancelled(true);
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void interact(PlayerInteractEntityEvent e){
        if(e.getRightClicked().getScoreboardTags().contains(TAG))e.setCancelled(true);
    }
    @Override public void onDisable() { for (Actor a : actors) a.clear(); }
}
