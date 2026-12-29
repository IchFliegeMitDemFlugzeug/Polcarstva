package quest.gardens;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.plugin.java.JavaPlugin;

/** Одноразовая посадка на подготовленных участках Вероны. */
public final class Gardens extends JavaPlugin {
    private record Plant(int x,int y,int z,BlockData data){}
    @Override public void onEnable(){
        Path root=getServer().getLevelDirectory().toAbsolutePath().normalize();
        Path flag=root.resolve(".verona-gardens-v1");
        if(!root.endsWith("polcarstva-v3")||!Files.isRegularFile(root.resolve(".polcarstva_build"))||Files.exists(flag))return;
        try{
            // Сначала проверяем весь файл и все идентификаторы блоков.
            List<List<Plant>> groups=new ArrayList<>();
            Map<String,BlockData> palette=new HashMap<>();
            try(var in=new BufferedReader(new InputStreamReader(new GZIPInputStream(
                 Objects.requireNonNull(getResource("plantings.gz"))),StandardCharsets.UTF_8))){
                String line;
                while((line=in.readLine())!=null){
                    int count=Integer.parseInt(line);
                    if(count<1||count>1000)throw new IOException("Invalid group");
                    var group=new ArrayList<Plant>();
                    for(int i=0;i<count;i++){
                        String[] row=in.readLine().split(" ");
                        int x=Integer.parseInt(row[0]),y=Integer.parseInt(row[1]),z=Integer.parseInt(row[2]);
                        if(Math.abs(x)>170||Math.abs(z)>215||y<50||y>135)throw new IOException("Outside Verona");
                        group.add(new Plant(x,y,z,palette.computeIfAbsent(row[3],k->Bukkit.createBlockData("minecraft:"+k))));
                    }
                    groups.add(group);
                }
            }
            World world=getServer().getWorlds().getFirst();
            int placed=0,skipped=0;
            for(var group:groups){
                // Защищаем изменённые игроками места. Никаких замен непустых блоков.
                boolean valid=true;
                for(var p:group){
                    Block b=world.getBlockAt(p.x,p.y,p.z);
                    if(!b.getType().isAir()&&!b.getBlockData().matches(p.data)){valid=false;break;}
                    if(p.y==69&&b.getRelative(0,-1,0).getType()!=Material.GRASS_BLOCK
                        &&!p.data.getMaterial().name().endsWith("_LEAVES")){valid=false;break;}
                }
                if(!valid){skipped++;continue;}
                for(var p:group){
                    Block b=world.getBlockAt(p.x,p.y,p.z);
                    if(b.getType().isAir()){b.setBlockData(p.data,false);placed++;}
                }
            }
            world.save();
            String result="Verona gardens v1 placed="+placed+" skippedGroups="+skipped;
            Files.writeString(flag,result);
            getLogger().info(result);
        }catch(Exception e){throw new IllegalStateException("Verona gardens installation failed",e);}
    }
}
