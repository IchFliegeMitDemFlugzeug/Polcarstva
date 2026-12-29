package quest;
import org.bukkit.*;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class Grove extends JavaPlugin implements org.bukkit.event.Listener {
    private static final UUID PACK=UUID.fromString("419167f4-a490-45e8-a900-17dcd2815902");
    private static final String URL="https://raw.githubusercontent.com/IchFliegeMitDemFlugzeug/Polcarstva/main/grove/town-33.zip";
    private static final byte[] HASH=HexFormat.of().parseHex("e21f1a2622b71af4c98db2b9a3550821f8becad7");
    private Town town;
    @org.bukkit.event.EventHandler
    public void join(org.bukkit.event.player.PlayerJoinEvent event){
        event.getPlayer().addResourcePack(PACK,URL,HASH,"Полцарства • жители, сова и звуки",false);
    }
    @org.bukkit.event.EventHandler
    public void quit(org.bukkit.event.player.PlayerQuitEvent event){
        scenes.remove(event.getPlayer().getUniqueId());
    }
    private World world;
    private ItemDisplay owl;
    private final Map<UUID,Scene> scenes=new HashMap<>();
    private int tick;
    public void onEnable(){
        Path root=getServer().getLevelDirectory().toAbsolutePath().normalize();
        if(!root.endsWith("polcarstva-v3")||!Files.isRegularFile(root.resolve(".polcarstva_build")))return;
        world=getServer().getWorlds().getFirst();
        Wildlife.install(this,world);
        try {
            Scene.init(this);
            install(root);
            town=new Town(world);
            Bukkit.getScheduler().runTaskTimer(this,town::update,12,2);
        }catch(Exception e){throw new IllegalStateException("Grove installation failed",e);}
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskTimer(this,this::update,10,4);
    }
    private void update(){
        tick+=4;
        if(tick%100==4)Scene.reload(this);
        for(Player player:world.getPlayers()){
            scenes.computeIfAbsent(player.getUniqueId(),k->new Scene()).update(player,tick);
        }
        scenes.keySet().removeIf(id->{
            Player p=Bukkit.getPlayer(id);
            if(p==null)return true;
            if(p.getWorld()==world)return false;
            scenes.get(id).clear(p);
            return true;
        });
        if(tick%20==4 && world.isChunkLoaded(14,36))watch();
    }
    private void watch(){
        Location branch=new Location(world,226.5,104.5,577.5);
        if(owl==null||!owl.isValid()){
            owl=world.getNearbyEntitiesByType(ItemDisplay.class,branch,1.5).stream()
                .filter(e->e.getScoreboardTags().contains("quest_owl")).findFirst().orElse(null);
            if(owl==null && world.getBlockAt(226,103,577).getType()==Material.DARK_OAK_LOG){
                ItemStack item=new ItemStack(Material.FEATHER);
                item.editMeta(m->m.setItemModel(new NamespacedKey("quest","owl")));
                owl=world.spawn(branch,ItemDisplay.class,e->{
                    e.addScoreboardTag("quest_owl");
                    e.setPersistent(true);e.setInvulnerable(true);e.setGravity(false);
                    e.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    e.setItemStack(item);e.setTeleportDuration(18);
                });
            }
        }
        if(owl!=null&&owl.isValid() && tick%100==4)
            owl.setRotation((float)(-34+22*Math.sin(tick*.008)),0);
    }
    private void install(Path root)throws IOException{
        Path flag=root.resolve(".terrain-v3-2-applied");
        if(Files.exists(flag))return;
        // Проверяем палитру и контрольную сумму gzip до обращения к миру.
        byte[] raw;
        try(var stream=new GZIPInputStream(Objects.requireNonNull(getResource("grove.gz")))){
            raw=stream.readAllBytes();
        }
        var in=new DataInputStream(new ByteArrayInputStream(raw));
        String[] palette=new String[in.readUnsignedShort()];
        BlockData[] after=new BlockData[palette.length];
        for(int i=0;i<palette.length;i++)palette[i]=in.readUTF();
        int n=in.readInt();
        if(n*9!=in.available())throw new IOException("Invalid patch");
        in.mark(raw.length);
        for(int i=0;i<n;i++){
            int x=in.readUnsignedShort(),z=in.readUnsignedShort(),y=in.readUnsignedByte();
            if(x<11||x>279||z<513||z>926||y<64||y>=172||(x>=204&&z>=590&&z<=858))
                throw new IOException("Outside forest");
            in.readUnsignedShort();
            int id=in.readUnsignedShort();
            if(after[id]==null)after[id]=Bukkit.createBlockData("minecraft:"+palette[id]);
        }
        in.reset();
        int changed=0,skipped=0;
        for(int i=0;i<n;i++){
            int x=in.readUnsignedShort(),z=in.readUnsignedShort(),y=in.readUnsignedByte();
            var b=world.getBlockAt(x,y,z);
            var expected=palette[in.readUnsignedShort()];
            var target=after[in.readUnsignedShort()];
            // Изменённые игроками блоки с другим материалом остаются на месте.
            if(b.getType().getKey().getKey().equals(expected)){
                b.setBlockData(target,false);changed++;
            }else if(!b.getBlockData().matches(target))skipped++;
        }
        watch();
        world.save();
        String result="Grove 3.2 changed="+changed+" skipped="+skipped;
        Files.writeString(flag,result);
        getLogger().info(result);
    }
    public void onDisable(){
        if(town!=null)town.close();
        if(world!=null)for(Player p:world.getPlayers()){
            Scene s=scenes.get(p.getUniqueId());if(s!=null)s.clear(p);
        }
    }
}
