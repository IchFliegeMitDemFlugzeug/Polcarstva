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
                if(list.size()!=6)throw new AssertionError("count "+list.size());
                var locations=new ArrayList<Location>();
                for(var a:list){var l=(Location)field(a,"home");l.getChunk().load(); locations.add(l);
                    getLogger().info("Floor "+field(a,"id")+" "+l.clone().subtract(0,1,0).getBlock().getType()+" air="+l.getBlock().isPassable());}
                var refresh=story.getClass().getDeclaredMethod("refresh",List.class);refresh.setAccessible(true);
                refresh.invoke(story,locations);
                for(var a:list){var entities=(List<?>)field(a,"entities");String id=(String)field(a,"id");
                    if(entities.size()!=(id.equals("rider")?2:1)||entities.stream().anyMatch(x->!((Entity)x).isValid()))throw new AssertionError(id+" "+entities);
                    if(id.equals("rider")&&!((Entity)entities.get(0)).getPassengers().contains(entities.get(1)))throw new AssertionError("mount");
                    getLogger().info("Placement OK "+id+" "+entities.size());
                }
                refresh.invoke(story,locations);
                refresh.invoke(story,List.of());
                for(var a:list)if(!((List<?>)field(a,"entities")).isEmpty())throw new AssertionError("cleanup");
                getLogger().info("STORY TEST PASSED");
            } catch(Throwable t){t.printStackTrace();}
            finally { Bukkit.shutdown(); }
        },30);
    }
}
