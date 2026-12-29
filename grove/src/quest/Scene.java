package quest;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import java.io.*;
import java.util.*;

final class Scene {
    private static final File FILE=new File("grove/audio.yml");
    private static final File SCHEDULE=new File("grove/intervals.yml");
    private static long changed=-1;
    private static Intervals config;
    private Intervals schedule;
    private static long modified=-1;
    private static Map<String,Double> levels=Map.of();
    private static final Map<Integer,List<int[]>> pools=new HashMap<>();
    private final Random rng=new Random();
    private final Map<String,Integer> times=new HashMap<>(), index=new HashMap<>();
    private final Map<String,String> active=new HashMap<>();
    private Location last;
    private double distance;
    private int steps,echo,far,boots,nextBoot,patrolSize;
    private double heading;
    private int hooves,hoofCount,nextHoof;
    private double hoofAngle;
    private final Map<String,String> previous=new HashMap<>();
    private static final SoundCategory CAT=SoundCategory.AMBIENT;
    static void init(Grove plugin)throws IOException{
        Mix.route.clear();pools.clear();
        try(var s=new Scanner(Objects.requireNonNull(plugin.getResource("paths.txt")))){
            while(s.hasNextInt())Mix.route.add(new Mix.Point(s.nextInt(),s.nextInt()));
        }
        try(var s=new Scanner(Objects.requireNonNull(plugin.getResource("lava.txt")))){
            while(s.hasNextInt()){
                int x=s.nextInt(),y=s.nextInt(),z=s.nextInt();
                pools.computeIfAbsent(z>>5,k->new ArrayList<>()).add(new int[]{x,y,z});
            }
        }
        changed=modified=-1;reload(plugin);
    }
    static void reload(Grove plugin){
        if(changed!=SCHEDULE.lastModified()){
            changed=SCHEDULE.lastModified();
            try{
                config=new Intervals(SCHEDULE);
                plugin.getLogger().info("Loaded intervals.yml");
            }catch(Exception e){plugin.getLogger().warning("Keeping previous intervals: "+e);}
        }
        long stamp=FILE.lastModified();if(stamp==modified)return;
        modified=stamp;
        try{
            var cfg=new YamlConfiguration();cfg.load(FILE);
            var map=new HashMap<String,Double>();
            for(String key:cfg.getKeys(false)){
                double v=cfg.getDouble(key,-1);
                if(!Double.isFinite(v)||v<0||v>100)throw new IOException(key+" outside 0..100");
                map.put(key,v/100);
            }
            if(map.isEmpty())throw new IOException("Empty audio.yml");
            levels=map;plugin.getLogger().info("Loaded "+map.size()+" audio levels");
        }catch(Exception e){plugin.getLogger().warning("Keeping previous audio settings: "+e);}
    }
    private void stop(Player p,String key){
        var sound=active.remove(key);if(sound!=null)p.stopSound(sound,CAT);
        times.remove(key);
    }
    void clear(Player p){
        for(String key:new ArrayList<>(active.keySet()))stop(p,key);
        times.clear();last=null;echo=far=boots=steps=hooves=0;distance=0;
    }
    private void play(Player p,String group,String level,String name,Location loc,double gain,float pitch){
        float v=(float)Math.min(1,levels.getOrDefault(level,0d)*gain);
        if(v<=0)return;
        // Длинная запись следует за слушателем, даже если он бежит мимо ворот.
        if(group.equals("souls")||group.equals("prayer"))p.playSound(p,name,CAT,v,pitch);
        else p.playSound(loc,name,CAT,v,pitch);
        active.put(group,name);
    }
    private void bed(Player p,int t,String key,int count,double weight,int height){
        if(weight<.001||levels.getOrDefault(key,0d)==0){stop(p,key);return;}
        if(t<times.getOrDefault(key,0))return;
        int n=index.computeIfAbsent(key,k->key.equals("palace")?0:rng.nextInt(count));
        play(p,key,key,"quest:"+key+n,p.getEyeLocation().add(0,height,0),weight,1);
        index.put(key,(n+1)%count);times.put(key,t+60);
    }
    private boolean due(Player p,int t,String key,double weight){
        if(weight<.001){stop(p,key);return false;}
        var rule=schedule.get(key);
        if(t<times.computeIfAbsent(key,k->t+rule.delay(rng,true)))return false;
        times.put(key,t+rule.delay(rng,false));return rule.roll(rng);
    }
    private Location around(Player p,int radius){
        double angle=rng.nextDouble()*2*Math.PI;
        return p.getEyeLocation().add(radius*Math.cos(angle),2,radius*Math.sin(angle));
    }
    private void randomClip(Player p,int t,String group,double weight,int radius,String... clips){
        if(!due(p,t,group,weight))return;
        String key=schedule.get(group).choose(rng,previous.get(group),levels,clips);
        if(key==null)return;
        previous.put(group,key);
        play(p,group,key,"quest:"+key,around(p,radius),weight,.95f+rng.nextFloat()*.09f);
    }
    private void nativeClip(Player p,int t,String key,String sound,double weight,int radius){
        if(due(p,t,key,weight))
            play(p,key,key,sound,around(p,radius),weight,.88f+rng.nextFloat()*.2f);
    }
    // Звуковая имитация дозора. Источник последовательно проходит сбоку от игрока.
    private void patrol(Player p,int t,double gain){
        if(gain<.12){stop(p,"boots");boots=0;return;}
        if(boots==0){
            if(!due(p,t,"boots",gain))return;
            boots=patrolSize=rng.nextInt(schedule.countMin,schedule.countMax+1);
            heading=rng.nextDouble()*2*Math.PI;
            nextBoot=t;
        }
        if(t<nextBoot)return;
        double x=Math.cos(heading),z=Math.sin(heading),step=(patrolSize+1)*.5-boots;
        Location pos=p.getLocation().add(x*step-z*2.5,0,z*step+x*2.5);
        play(p,"boots","boots","block.stone.step",pos,gain*1.65,(boots%2==0?.79f:.89f));
        boots--;nextBoot=t+schedule.stride;
    }
    private void horses(Player p,int t,double gain){
        nativeClip(p,t,"city_horse","entity.horse.ambient",gain,6);
        if(gain<.08){stop(p,"hooves");hooves=0;return;}
        if(hooves==0){
            if(!due(p,t,"hooves",gain))return;
            hooves=hoofCount=rng.nextInt(schedule.hoofMin,schedule.hoofMax+1);
            hoofAngle=rng.nextDouble()*2*Math.PI;
            nextHoof=t;
        }
        if(t<nextHoof)return;
        double x=Math.cos(hoofAngle),z=Math.sin(hoofAngle),pos=(hoofCount+1)*.5-hooves;
        var loc=p.getLocation().add(x*pos-z*4,0,z*pos+x*4);
        play(p,"hooves","hooves","entity.horse.step",loc,gain,(hooves%2==0?.86f:.94f));
        hooves--;nextHoof=t+schedule.walk;
    }
    void update(Player p,int t){
        // Ошибка в файле при старте не мешает фильтру мобов и исправляется без перезапуска.
        if(config==null)return;
        if(schedule!=config){
            schedule=config;
            times.keySet().removeIf(k->schedule.get(k)!=null);
            boots=steps=echo=far=hooves=0;
        }
        Location l=p.getLocation();
        if(last!=null&&l.distanceSquared(last)>144)clear(p);
        Mix m=new Mix(l.getX(),l.getY(),l.getZ());
        if(m.church&&levels.getOrDefault("prayer",0d)>0){
            if(t>=times.getOrDefault("prayer",0)){
                play(p,"prayer","prayer","quest:prayer",l,1,1);
                times.put("prayer",t+960);
            }
        }else stop(p,"prayer");
        double street=m.church?0:m.capital*(1-m.palace);
        horses(p,t,street);
        bed(p,t,"birds",18,m.church?0:m.birds,2);
        bed(p,t,"wind",7,m.road,1);
        bed(p,t,"palace",13,m.palace,0);
        bed(p,t,"crowd",8,m.church?0:m.capital*(1-.8*m.palace),0);
        randomClip(p,t,"children",street,7,"laugh");
        bed(p,t,"forest",50,m.forest,1);
        randomClip(p,t,"woods",m.forest,6,"owl0","owl1","owl2","tawny0","tawny1","creak0","creak1","creak2");
        bed(p,t,"waste",10,m.waste,1);bed(p,t,"high",5,m.city,7);
        nativeClip(p,t,"forge","block.anvil.use",m.fort,7);
        nativeClip(p,t,"horse","entity.horse.ambient",m.fort,6);
        nativeClip(p,t,"guard","entity.vindicator.celebrate",m.fort,8);
        nativeClip(p,t,"armor","item.armor.equip_iron",m.fort,4);
        patrol(p,t,m.fort);
        double underground=Math.max(m.cave,m.metro);
        randomClip(p,t,"drips",underground,5,"drop0","drop1","drop2");
        steps(p,t,l,underground,Math.max(underground,m.city));
        randomClip(p,t,"souls",m.ruins<.25?0:m.ruins,0,"soul0","soul1","soul2");
        double k=0;
        if(l.getZ()>2270){
            int bucket=l.getBlockZ()>>5;
            for(int j=bucket-1;j<=bucket+1;j++)for(int[] a:pools.getOrDefault(j,List.of()))
                k=Math.max(k,1-Math.sqrt(l.distanceSquared(new Location(l.getWorld(),a[0],a[1],a[2])))/34);
        }
        nativeClip(p,t,"lava","block.lava.ambient",k,3);
        nativeClip(p,t,"bubble","block.lava.pop",k,3);
        last=l;
    }
    private void steps(Player p,int t,Location l,double underground,double reverb){
        if(underground<=0){stop(p,"pebble");far=steps=0;}
        if(reverb<=0){distance=0;echo=far=0;stop(p,"echo");stop(p,"echo_far");return;}
        if(echo>0&&t>=echo){
            play(p,"echo","echo","block.stone.step",l,reverb,.8f);echo=0;
        }
        if(far>0&&t>=far){
            play(p,"echo_far","echo_far","block.stone.step",l,underground,.65f);far=0;
        }
        if(last==null||p.isFlying()||p.isInsideVehicle()||!p.isOnGround()||p.isSwimming()||p.getGameMode()==GameMode.SPECTATOR)return;
        distance+=Math.hypot(l.getX()-last.getX(),l.getZ()-last.getZ());
        if(distance<1.6)return;
        distance%=1.6;
        var near=schedule.get("echo");
        if(echo==0&&near.roll(rng))echo=t+near.min()*4;
        if(underground>0){
            var distant=schedule.get("echo_far");
            if(far==0&&distant.roll(rng))far=t+distant.min()*4;
            var rule=schedule.get("pebble");
            if(steps==0)steps=rng.nextInt(rule.min(),rule.max()+1);
            if(--steps<=0){
                String key=rule.choose(rng,previous.get("pebble"),levels,"stone0","stone1","stone2","stone3","stone4");
                if(key!=null&&rule.roll(rng)){
                    previous.put("pebble",key);
                    play(p,"pebble",key,"quest:"+key,l,underground,.93f+rng.nextFloat()*.14f);
                }
            }
        }
    }
}
