package quest;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.world.EntitiesLoadEvent;
import io.papermc.paper.event.entity.EntityMoveEvent;

/** Фильтр только для основного мира Полцарства. Декорации и игроки не относятся к Mob. */
final class Wildlife implements Listener {
    private final World world;
    private Wildlife(World w){world=w;}
    static void install(Grove plugin,World w){
        var rules=new Wildlife(w);
        Bukkit.getPluginManager().registerEvents(rules,plugin);
        // Только уже загруженные чанки. Остальные проверяются, когда туда приходят игроки.
        for(Mob mob:w.getEntitiesByClass(Mob.class))rules.clean(mob);
    }
    static boolean light(double x,double z){
        if(z<1462)return true;
        if(z>=1523)return false;
        // У настила мост начинается раньше погодной границы. Сводим границы по берегу.
        double bank=1498+15*Math.sin(x/63)+10*Math.sin(x/29);
        double offset=Math.max(0,Math.abs(x+120)-10);
        return z<Math.min(bank,1462+offset);
    }
    private boolean animal(Mob mob){
        return !(mob instanceof Enemy) && mob.getSpawnCategory()!=SpawnCategory.MONSTER
            && (mob instanceof Animals || mob instanceof WaterMob || mob instanceof Bat);
    }
    private boolean scripted(Mob mob){
        return mob.getScoreboardTags().contains("quest_mob");
    }
    private boolean allowed(Mob mob,Location l){
        return scripted(mob)||animal(mob)&&light(l.getX(),l.getZ());
    }
    private void clean(Entity e){
        if(!(e instanceof Mob mob)||allowed(mob,mob.getLocation()))return;
        // Уже приручённых любимцев не уничтожаем при установке обновления.
        if(animal(mob)&&mob instanceof Tameable pet&&pet.isTamed())return;
        mob.remove();
    }
    @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true)
    public void spawn(CreatureSpawnEvent e){
        if(e.getEntity() instanceof Mob mob && mob.getWorld()==world && !allowed(mob,e.getLocation()))e.setCancelled(true);
    }
    @EventHandler
    public void load(EntitiesLoadEvent e){
        if(e.getWorld()==world)for(Entity entity:e.getEntities())clean(entity);
    }
    @EventHandler(ignoreCancelled=true)
    public void move(EntityMoveEvent e){
        if(e.getEntity().getWorld()!=world||!(e.getEntity() instanceof Mob mob))return;
        if(e.getTo().getZ()<1462||!e.hasChangedPosition())return;
        if(!light(e.getTo().getX(),e.getTo().getZ())&&light(e.getFrom().getX(),e.getFrom().getZ())&&!scripted(mob))
            e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled=true)
    public void teleport(EntityTeleportEvent e){
        Location dest=e.getTo();
        if(dest!=null&&dest.getWorld()==world&&e.getEntity() instanceof Mob mob&&!allowed(mob,dest))e.setCancelled(true);
    }
}
