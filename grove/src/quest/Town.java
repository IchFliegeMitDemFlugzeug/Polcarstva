package quest;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.profile.PlayerTextures;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Временные манекены из общей для всех игроков расстановки. Чанки не подгружаются принудительно. */
final class Town {
    private final World world;
    private final List<Resident> people=new ArrayList<>();
    private final Map<String,ResolvableProfile> skins=new HashMap<>();
    private int tick;
    Town(World world)throws IOException{
        this.world=world;
        for(String row:Files.readAllLines(Path.of("grove","people.txt"))){
            if(row.isBlank()||row.startsWith("#"))continue;
            people.add(new Resident(row.split("\\s+")));
        }
    }
    void update(){
        tick+=2;
        if(tick%20==2){
            var viewers=world.getPlayers().stream().map(Player::getLocation).toList();
            for(var p:people)p.refresh(viewers);
        }
        for(var p:people)if(p.actor!=null&&p.actor.isValid())p.move();
    }
    void close(){for(var p:people)p.hide();}
    private final class Resident {
        private final String skin;
        private final Location home;
        private final int dx,dz,length,wait,travel,offset;
        private final Material item;
        private Mannequin actor;
        Resident(String[] s){
            skin=s[0];
            home=new Location(world,Integer.parseInt(s[1])+.5,Integer.parseInt(s[2]),Integer.parseInt(s[3])+.5,Float.parseFloat(s[4]),0);
            item=Material.valueOf(s[5].toUpperCase(Locale.ROOT));
            dx=Integer.parseInt(s[6]);dz=Integer.parseInt(s[7]);
            length=Math.abs(dx)+Math.abs(dz);
            offset=Math.floorMod(Arrays.hashCode(s),10000);
            wait=40+offset%79;
            travel=Math.max(1,(int)Math.ceil(length*(skin.startsWith("kid")?9.5:14.5)));
        }
        void hide(){
            if(actor!=null&&actor.isValid())actor.remove();
            actor=null;
        }
        void refresh(List<Location> viewers){
            if(actor!=null&&!actor.isValid())actor=null;
            double radius=(actor==null?64:78)+length;
            if(viewers.stream().noneMatch(l->l.distanceSquared(home)<radius*radius)){hide();return;}
            if(actor!=null||!home.isChunkLoaded()||!home.clone().add(dx,0,dz).isChunkLoaded())return;
            if(!clear(home))return;
            var profile=skins.computeIfAbsent(skin,k->ResolvableProfile.resolvableProfile()
                .skinPatch(p->p.body(new NamespacedKey("quest","entity/town/"+k)).model(PlayerTextures.SkinModel.CLASSIC)).build());
            actor=world.spawn(home,Mannequin.class,m->{
                m.addScoreboardTag("quest_mob");m.addScoreboardTag("town_actor");
                m.setPersistent(false);m.setSilent(true);m.setInvulnerable(true);m.setGravity(false);
                m.setCollidable(false);m.setImmovable(true);m.setDescription(null);
                m.setProfile(profile);
                if(skin.startsWith("kid"))m.getAttribute(Attribute.SCALE).setBaseValue(.64+offset%7*.01);
                var eq=m.getEquipment();
                if(item!=Material.AIR)eq.setItemInMainHand(new ItemStack(item));
                if(skin.equals("watch")||skin.equals("ranger")){
                    eq.setHelmet(new ItemStack(Material.IRON_HELMET));
                    eq.setChestplate(new ItemStack(skin.equals("ranger")?Material.IRON_CHESTPLATE:Material.CHAINMAIL_CHESTPLATE));
                    eq.setLeggings(new ItemStack(Material.CHAINMAIL_LEGGINGS));
                    eq.setBoots(new ItemStack(Material.IRON_BOOTS));
                    if(item==Material.IRON_SWORD)eq.setItemInOffHand(new ItemStack(Material.SHIELD));
                }
            });
        }
        boolean clear(Location l){
            if(!l.isChunkLoaded())return false;
            var b=l.getBlock();
            return b.isPassable()&&b.getRelative(0,1,0).isPassable()&&b.getRelative(0,-1,0).getType().isSolid();
        }
        void move(){
            int now=tick+offset;
            if(length==0){
                if(now%20<2)actor.setRotation(home.getYaw()+(float)(Math.sin(now*.018)*17),0);
                return;
            }
            int time=now%(2*(travel+wait));
            boolean back=time>=travel+wait;
            double f=Math.min(1,(time%(travel+wait))/(double)travel);
            if(back)f=1-f;
            var l=home.clone().add(dx*f,0,dz*f);
            l.setYaw((dx!=0?-90:0)+(back?180:0));
            if(!clear(l)){hide();return;}
            if(actor.getLocation().distanceSquared(l)>.0001)actor.teleport(l);
        }
    }
}
