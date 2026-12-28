package quest;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import java.util.*;
import static net.minecraft.network.protocol.game.ClientboundGameEventPacket.*;

public final class PolcarstvaSky extends JavaPlugin {
    // Собственная погода действует только в новом мире квеста.
    private final Map<UUID,Integer> states = new HashMap<>();
    private final List<Bat> bats = new ArrayList<>();
    private final Random rng = new Random();
    private int step, bolt;
    private World quest;
    public void onEnable() {
        // В Paper 26.3 у основного измерения может быть имя minecraft:overworld.
        // Проверяем папку сохранения, чтобы случайно не изменить старый мир.
        var root=getServer().getLevelDirectory().toAbsolutePath().normalize();
        if (!root.getFileName().toString().equals("polcarstva-v3") ||
            !java.nio.file.Files.isRegularFile(root.resolve(".polcarstva_build"))) return;
        quest=getServer().getWorlds().getFirst();
        try {
            TerrainCorrection.apply(this, quest, root);
        } catch (java.io.IOException e) {
            // Без маркера следующая загрузка безопасно повторит незавершённую правку.
            getLogger().log(java.util.logging.Level.SEVERE, "Terrain patch failed", e);
        }
        quest.setSpawnLocation(-39,68,-345,0f);
        getLogger().info("Quest spawn: "+quest.getSpawnLocation());
        // Один общий таймер для всех участников, без фоновой генерации чанков.
        Bukkit.getScheduler().runTaskTimer(this,this::update,10L,5L);
    }
    private static double ease(double x) {
        // Плавный переход без скачка на границе двух зон.
        x=Math.min(1,Math.max(0,x));
        return x*x*(3-2*x);
    }
    private void update() {
        step++;
        var seen=new HashSet<UUID>();
        var candidates=new ArrayList<Player>();
        for(Player p:Bukkit.getOnlinePlayers()){
            World w=p.getWorld();
            if(w!=quest)continue;
            seen.add(p.getUniqueId());
            var l=p.getLocation();
            double x=l.getX(),z=l.getZ();
            // Северный берег остаётся светлым, над руинами дождь достигает максимума.
            double bank=1498+15*Math.sin(x/63)+10*Math.sin(x/29);
            float rain=(float)(.52*ease((z-bank)/135)+.48*ease((z-1690)/358));
            float thunder=(float)ease((z-2350)/446);
            int state=Math.round(100*rain)+Math.round(100*thunder)*101;
            var old=states.put(p.getUniqueId(),state);
            // Повторная синхронизация после возрождения и телепортации.
            if(old==null || old!=state || step%12==0){
                var connection=((CraftPlayer)p).getHandle().connection;
                connection.send(new ClientboundGameEventPacket(RAIN_LEVEL_CHANGE,rain));
                connection.send(new ClientboundGameEventPacket(THUNDER_LEVEL_CHANGE,thunder));
                p.setPlayerTime(4900+Math.round(rain*3500+thunder*4300),false);
            }
            if(thunder<.03)continue;
            if(thunder>.52)candidates.add(p);
            // Пепельный снег высылается только наблюдателю под открытым небом.
            if(l.getBlock().getLightFromSky()<13)continue;
            double y=l.getY()+5;
            p.spawnParticle(Particle.ASH,x,y,z,(int)(thunder*38),6,4,6,.01);
            p.spawnParticle(Particle.FALLING_DUST,x,y,z,(int)(thunder*24),5,3,5,0,Material.BLACK_CONCRETE_POWDER.createBlockData());
            p.spawnParticle(Particle.FALLING_DUST,x,y+1,z,(int)(thunder*18),6,3,6,0,Material.GRAY_CONCRETE_POWDER.createBlockData());
        }
        states.keySet().retainAll(seen);
        // Одна гроза на группу, без повреждений и загрузки далёких регионов.
        if(!candidates.isEmpty() && step>=bolt){
            var origin=candidates.get(rng.nextInt(candidates.size())).getLocation();
            var w=origin.getWorld();
            double a=rng.nextDouble()*Math.PI*2;
            int x=origin.getBlockX()+(int)(48*Math.cos(a)),z=origin.getBlockZ()+(int)(48*Math.sin(a));
            if(w.isChunkLoaded(x>>4,z>>4)){
                var pos=new Location(w,x+.5,w.getHighestBlockYAt(x,z)+1,z+.5);
                w.strikeLightningEffect(pos);
            }
            bolt=step+13+rng.nextInt(21);
        }
        if(step%16!=0)return;
        // Ограничиваем число летучих мышей на весь сервер.
        bats.removeIf(b->{
            if(!b.isValid())return true;
            if(candidates.stream().anyMatch(p->p.getLocation().distanceSquared(b.getLocation())<3600))return false;
            b.remove();return true;
        });
        if(!candidates.isEmpty() && bats.size()<6){
            var l=candidates.get(rng.nextInt(candidates.size())).getLocation().add(rng.nextInt(21)-10,5,rng.nextInt(21)-10);
            if(l.getWorld().isChunkLoaded(l.getBlockX()>>4,l.getBlockZ()>>4)&&l.getBlock().isEmpty())
                bats.add(l.getWorld().spawn(l,Bat.class,b->{b.setPersistent(false);b.setAwake(true);}));
        }
    }
    public void onDisable() {
        for(Bat b:bats)if(b.isValid())b.remove();
        for(Player p:Bukkit.getOnlinePlayers())if(states.containsKey(p.getUniqueId())){
            p.resetPlayerTime();p.resetPlayerWeather();
        }
    }
}
