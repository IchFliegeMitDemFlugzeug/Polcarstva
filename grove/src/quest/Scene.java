package quest;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import java.io.*;
import java.util.*;

final class Scene {
    private static final File FILE=new File("grove/audio.yml");
    private static long modified=-1;
    private static Map<String,Double> levels=Map.of();
    private static final Map<Integer,List<int[]>> pools=new HashMap<>();
    private final Random rng=new Random();
    private final Map<String,Integer> times=new HashMap<>(), index=new HashMap<>();
    private final Map<String,String> active=new HashMap<>();
    private Location last;
    private double distance;
    private int steps=rng.nextInt(3,6),echo,far;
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
        modified=-1;reload(plugin);
    }
    static void reload(Grove plugin){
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
        times.clear();last=null;echo=far=0;distance=0;
    }
    private void play(Player p,String group,String level,String name,Location loc,double gain,float pitch){
        float v=(float)(levels.getOrDefault(level,0d)*gain);
        if(v<=0)return;
        p.playSound(loc,name,CAT,v,pitch);
        active.put(group,name);
    }
    private void bed(Player p,int t,String key,int count,double weight,int height){
        if(weight<.001||levels.getOrDefault(key,0d)==0){stop(p,key);return;}
        if(t<times.getOrDefault(key,0))return;
        int n=index.computeIfAbsent(key,k->key.equals("palace")?0:rng.nextInt(count));
        play(p,key,key,"quest:"+key+n,p.getEyeLocation().add(0,height,0),weight,1);
        index.put(key,(n+1)%count);times.put(key,t+60);
    }
    private boolean due(Player p,int t,String key,double weight,int min,int max){
        if(weight<.001){stop(p,key);return false;}
        if(t<times.computeIfAbsent(key,k->t+rng.nextInt(4,Math.max(5,min))))return false;
        times.put(key,t+rng.nextInt(min,max+1));return true;
    }
    private Location around(Player p,int radius){
        double angle=rng.nextDouble()*2*Math.PI;
        return p.getEyeLocation().add(radius*Math.cos(angle),2,radius*Math.sin(angle));
    }
    private void randomClip(Player p,int t,String group,double weight,int min,int max,int radius,String... clips){
        if(!due(p,t,group,weight,min,max))return;
        int prev=index.getOrDefault(group,-1);
        int n=rng.nextInt(clips.length);
        if(n==prev)n=(n+1)%clips.length;
        index.put(group,n);String key=clips[n];
        play(p,group,key,"quest:"+key,around(p,radius),weight,.95f+rng.nextFloat()*.09f);
    }
    private void nativeClip(Player p,int t,String key,String sound,double weight,int min,int max,int radius){
        if(due(p,t,key,weight,min,max))
            play(p,key,key,sound,around(p,radius),weight,.88f+rng.nextFloat()*.2f);
    }
    void update(Player p,int t){
        Location l=p.getLocation();
        if(last!=null&&l.distanceSquared(last)>144)clear(p);
        Mix m=new Mix(l.getX(),l.getY(),l.getZ());
        bed(p,t,"birds",18,m.birds,2);
        bed(p,t,"wind",7,m.road,1);
        bed(p,t,"palace",13,m.palace,0);
        bed(p,t,"crowd",8,m.capital*(1-.8*m.palace),0);
        randomClip(p,t,"children",m.capital*(1-m.palace),520,1300,7,"laugh");
        bed(p,t,"forest",50,m.forest,1);
        randomClip(p,t,"woods",m.forest,150,410,6,"owl0","owl1","owl2","tawny0","tawny1","creak0","creak1","creak2");
        bed(p,t,"waste",10,m.waste,1);bed(p,t,"high",5,m.city,7);
        nativeClip(p,t,"forge","block.anvil.use",m.fort,190,420,7);
        nativeClip(p,t,"horse","entity.horse.ambient",m.fort,340,780,6);
        nativeClip(p,t,"guard","entity.vindicator.celebrate",m.fort,440,900,8);
        nativeClip(p,t,"armor","item.armor.equip_iron",m.fort,160,360,4);
        nativeClip(p,t,"boots","block.stone.step",m.fort,80,170,4);
        double underground=Math.max(m.cave,m.metro);
        randomClip(p,t,"drips",underground,185,550,5,"drop0","drop1","drop2");
        steps(p,t,l,underground,Math.max(underground,m.city));
        randomClip(p,t,"souls",m.ruins,1800,3600,10,"soul0","soul1","soul2");
        double k=0;
        if(l.getZ()>2270){
            int bucket=l.getBlockZ()>>5;
            for(int j=bucket-1;j<=bucket+1;j++)for(int[] a:pools.getOrDefault(j,List.of()))
                k=Math.max(k,1-Math.sqrt(l.distanceSquared(new Location(l.getWorld(),a[0],a[1],a[2])))/34);
        }
        nativeClip(p,t,"lava","block.lava.ambient",k,40,95,3);
        nativeClip(p,t,"bubble","block.lava.pop",k,24,75,3);
        last=l;
    }
    private void steps(Player p,int t,Location l,double underground,double reverb){
        if(underground<=0){stop(p,"pebble");far=0;}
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
        distance%=1.6;echo=t+4;
        if(underground>0){
            if(far==0)far=t+8;
            if(--steps<=0){
                String key="stone"+rng.nextInt(5);
                play(p,"pebble",key,"quest:"+key,l,underground,.93f+rng.nextFloat()*.14f);
                steps=rng.nextInt(3,6);
            }
        }
    }
}
