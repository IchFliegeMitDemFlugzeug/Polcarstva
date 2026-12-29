package quest;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.*;
import java.util.*;

/** Времена в файле указаны в секундах. Сцена обновляется раз в четыре такта. */
final class Intervals {
    record Rule(int firstMin,int firstMax,int min,int max,double chance,Map<String,Double> weights){
        boolean roll(Random rng){return rng.nextDouble()*100<chance;}
        int delay(Random rng,boolean first){
            return 4*(first?rng.nextInt(firstMin,firstMax+1):rng.nextInt(min,max+1));
        }
        // Исключаем выключенные записи до выбора, чтобы не получать пустые попытки.
        String choose(Random rng,String previous,Map<String,Double> levels,String... names){
            double total=0;
            String fallback=null;
            for(String name:names){
                if(levels.getOrDefault(name,0d)<=0)continue;
                double weight=weights.getOrDefault(name,1d);
                if(weight<=0)continue;
                if(name.equals(previous))fallback=name;
                else total+=weight;
            }
            if(total==0)return fallback;
            double n=rng.nextDouble()*total;
            for(String name:names){
                if(name.equals(previous)||levels.getOrDefault(name,0d)<=0)continue;
                n-=weights.getOrDefault(name,1d);
                if(n<0)return name;
            }
            return fallback;
        }
    }
    private final Map<String,Rule> rules=new HashMap<>();
    final int countMin,countMax,stride,hoofMin,hoofMax,walk;
    Rule get(String name){return rules.get(name);}
    private static double number(ConfigurationSection c,String key,double lo,double hi)throws IOException{
        double n=c.getDouble(key,Double.NaN);
        if(!Double.isFinite(n)||n<lo||n>hi)throw new IOException(c.getCurrentPath()+"."+key+" outside "+lo+".."+hi);
        return n;
    }
    private static int seconds(ConfigurationSection c,String key)throws IOException{
        return (int)Math.round(number(c,key,.2,86400)*5);
    }
    private static int count(ConfigurationSection c,String key)throws IOException{
        double n=number(c,key,1,1000);
        if(n!=(int)n)throw new IOException("Integer required for "+key);
        return (int)n;
    }
    Intervals(File file)throws Exception{
        var cfg=new YamlConfiguration();cfg.load(file);
        for(String name:"souls lava bubble boots armor forge horse guard children woods drips pebble echo echo_far city_horse hooves".split(" ")){
            var c=Objects.requireNonNull(cfg.getConfigurationSection(name),name);
            int a=0,b=0,min,max;
            if(name.equals("pebble")){
                min=count(c,"min");max=count(c,"max");
            }else if(name.startsWith("echo")){
                min=max=seconds(c,"delay");
            }else{
                a=seconds(c,"first_min");b=seconds(c,"first_max");
                min=seconds(c,"min");max=seconds(c,"max");
            }
            if(b<a||max<min)throw new IOException(name+" min > max");
            var weights=new HashMap<String,Double>();
            var w=c.getConfigurationSection("weights");
            if(w!=null)for(String clip:w.getKeys(false))weights.put(clip,number(w,clip,0,1000000));
            rules.put(name,new Rule(a,b,min,max,number(c,"chance",0,100),weights));
        }
        var patrol=Objects.requireNonNull(cfg.getConfigurationSection("stride"),"stride");
        stride=4*seconds(patrol,"seconds");
        countMin=count(patrol,"count_min");countMax=count(patrol,"count_max");
        if(countMax<countMin)throw new IOException("count_min > count_max");
        var horse=Objects.requireNonNull(cfg.getConfigurationSection("walk"),"walk");
        walk=Math.max(8,4*seconds(horse,"seconds"));
        hoofMin=count(horse,"count_min");hoofMax=count(horse,"count_max");
        if(hoofMax<hoofMin)throw new IOException("walk count_min > count_max");
    }
}
