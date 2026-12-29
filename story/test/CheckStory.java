package trial;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.lang.reflect.*;

public final class CheckStory extends JavaPlugin {
    static Object field(Object o,String n)throws Exception{
        var f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);
    }
    public void onEnable(){
        Bukkit.getScheduler().runTaskLater(this,()->{
            try {
                var story=Bukkit.getPluginManager().getPlugin("PolcarstvaStory");
                var list=(List<?>)field(story,"actors");
                if(list.size()!=7)throw new AssertionError("count "+list.size());
                var locations=new ArrayList<Location>();
                for(var a:list){var l=(Location)field(a,"home");l.getChunk().load(); locations.add(l);
                    getLogger().info("Floor "+field(a,"id")+" "+l.clone().subtract(0,1,0).getBlock().getType()+" air="+l.getBlock().isPassable());}
                var refresh=story.getClass().getDeclaredMethod("refresh",List.class);refresh.setAccessible(true);
                refresh.invoke(story,locations);
                int total=0;
                for(var a:list){var entities=(List<?>)field(a,"entities");String id=(String)field(a,"id");
                    int expected=switch(id){case "rider"->152;case "wraith"->41;case "rat"->35;case "herald"->2;default->1;};
                    if(entities.size()!=expected||entities.stream().anyMatch(x->!((Entity)x).isValid()))throw new AssertionError(id+" "+entities.size()+" expected "+expected);
                    if(id.equals("herald")&&!((Entity)entities.get(0)).getPassengers().contains(entities.get(1)))throw new AssertionError("mount");
                    for(Object o:entities){
                        if(o instanceof Mannequin m)getLogger().info("Skin "+id+" "+m.getProfile().skinPatch());
                        if(o instanceof ItemDisplay d){
                            if(d.getItemStack().getItemMeta().getItemModel()==null)throw new AssertionError("model missing");
                            if(!d.getTransformation().getTranslation().isFinite())throw new AssertionError("matrix");
                        }
                    }
                    var models=(List<?>)field(a,"models");
                    for(Object m:models){
                        var update=m.getClass().getDeclaredMethod("update",int.class);update.setAccessible(true);
                        update.invoke(m,2);update.invoke(m,4);
                    }
                    total+=entities.size();
                    getLogger().info("Placement OK "+id+" "+entities.size());
                }
                Map<?,?> rigs=(Map<?,?>)field(story,"rigs");
                for(var e:rigs.entrySet())getLogger().info("Clips "+e.getKey()+" "+((Map<?,?>)field(e.getValue(),"clips")).keySet());
                refresh.invoke(story,locations);
                refresh.invoke(story,List.of());
                for(var a:list)if(!((List<?>)field(a,"entities")).isEmpty())throw new AssertionError("cleanup");
                getLogger().info("STORY TEST PASSED actors=7 entities="+total);
            } catch(Throwable t){t.printStackTrace();}
            finally { Bukkit.shutdown(); }
        },30);
    }
}
