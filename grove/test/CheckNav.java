package trial;

import java.lang.reflect.*;
import java.util.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Интеграционный тест на отдельной копии карты. Не устанавливать на игровой сервер. */
public final class CheckNav extends JavaPlugin {
    static Object get(Object o,String k)throws Exception{Field f=o.getClass().getDeclaredField(k);f.setAccessible(true);return f.get(o);}
    static Method method(Object o,String k,Class<?>... types)throws Exception{Method m=o.getClass().getDeclaredMethod(k,types);m.setAccessible(true);return m;}
    public void onEnable(){
        Bukkit.getScheduler().runTaskLater(this,()->{
            try{
                World w=Bukkit.getWorlds().getFirst();
                // Загрузка чанков здесь только для теста; рабочий плагин этого не делает.
                for(int cx=-7;cx<=6;cx++)for(int cz=-10;cz<=10;cz++)w.getChunkAt(cx,cz).addPluginChunkTicket(this);
                for(int cx=-8;cx<=3;cx++)for(int cz=87;cz<=92;cz++)w.getChunkAt(cx,cz).addPluginChunkTicket(this);
                var viewers=new ArrayList<Location>();
                for(int x=-80;x<=80;x+=40)for(int z=-140;z<=140;z+=40)viewers.add(new Location(w,x,69,z));
                viewers.add(new Location(w,-15,85,1430));viewers.add(new Location(w,-120,77,1459));
                Object town=get(Bukkit.getPluginManager().getPlugin("PolcarstvaGrove"),"town");
                var people=(List<?>)get(town,"people");var advance=method(town,"advance",List.class);
                Object graph=get(town,"graph");Object[] nodes=(Object[])get(graph,"nodes");
                for(int i=0;i<12;i++)advance.invoke(town,viewers);
                var initial=new HashMap<Object,Location>();int fixed=0,archers=0;
                for(Object p:people){
                    Mannequin m=(Mannequin)get(p,"actor");
                    if(m==null)throw new AssertionError("spawn "+get(p,"home"));
                    initial.put(p,m.getLocation());
                    if((boolean)get(p,"station"))fixed++;
                    int mask=(int)get(p,"mask");if(mask==4||mask==8)archers++;
                    if(mask==1&&!(boolean)get(p,"station")){
                        var choices=(Map<?,?>)get(p,"choices");
                        for(var e:choices.entrySet())if(e.getKey().toString().matches("PRAY|GRAVE")&&((int[])e.getValue()).length==0)
                            throw new AssertionError("unreachable landmark "+get(p,"home"));
                    }
                }
                Set<Object> moved=new HashSet<>(),vertical=new HashSet<>();Set<String> jobs=new TreeSet<>();
                long start=System.nanoTime();
                for(int t=0;t<900;t+=2){
                    advance.invoke(town,viewers);
                    if(t%20!=0)continue;
                    for(Object p:people){
                        Mannequin m=(Mannequin)get(p,"actor");if(m==null)throw new AssertionError("lost actor "+get(p,"home"));
                        if(m.getLocation().distanceSquared(initial.get(p))>1)moved.add(p);
                        if(Math.abs(m.getY()-initial.get(p).getY())>1.3)vertical.add(p);
                        int current=(int)get(p,"current"),mask=(int)get(p,"mask");
                        Object node=nodes[current];
                        if(((int)method(node,"mask").invoke(node)&mask)==0)throw new AssertionError("escaped route");
                        if((boolean)get(p,"station")&&m.getLocation().distanceSquared(initial.get(p))>.01)throw new AssertionError("post moved");
                        if((int)get(p,"pauseUntil")>(int)get(town,"tick"))jobs.add(get(p,"pausedJob").toString());
                    }
                }
                getLogger().info("NAV MOVE population="+people.size()+" fixed="+fixed+" archers="+archers+" moved="+moved.size()+" vertical="+vertical.size()+" jobs="+jobs+" ms="+((System.nanoTime()-start)/1000000));
                if(moved.size()<people.size()-fixed-4||vertical.isEmpty())throw new AssertionError("not enough mobility");
                // Принудительно проверяем позу молитвы (сама навигация выше работает в случайном режиме).
                Object resident=people.stream().filter(p->{try{return (int)get(p,"mask")==1&&!(boolean)get(p,"station");}catch(Exception e){throw new RuntimeException(e);}}).findFirst().orElseThrow();
                Field job=resident.getClass().getDeclaredField("job");job.setAccessible(true);
                int startNode=(int)get(resident,"current");
                for(var entry:((Map<?,?>)get(resident,"choices")).entrySet()){
                    if(!entry.getKey().toString().matches("PRAY|GRAVE"))continue;
                    int[] candidates=(int[])entry.getValue();
                    boolean reached=false;
                    for(int candidate:candidates){
                        if(candidate==startNode)continue;
                        int[] route=(int[])method(graph,"path",int.class,int.class,int.class,Set.class)
                            .invoke(graph,startNode,candidate,1,Set.of());
                        if(route.length>0&&route[route.length-1]==candidate){reached=true;break;}
                    }
                    if(!reached)throw new AssertionError("no route to "+entry.getKey());
                    getLogger().info("NAV LANDMARK REACHABLE "+entry.getKey());
                }
                for(Object j:job.getType().getEnumConstants())if(j.toString().equals("PRAY"))job.set(resident,j);
                method(resident,"arrive").invoke(resident);
                Mannequin m=(Mannequin)get(resident,"actor");
                if(m.getPose()!=Pose.SNEAKING)throw new AssertionError("prayer pose");
                method(town,"close").invoke(town);
                getLogger().info("NAV TEST PASSED");
            }catch(Throwable e){e.printStackTrace();}
            finally{Bukkit.shutdown();}
        },20);
    }
}
