package quest;

import io.papermc.paper.datacomponent.item.ResolvableProfile;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.profile.PlayerTextures;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** У всех NPC общий граф карты и небольшие независимые автоматы занятий. */
final class Town {
    private enum Job { WALK, HOUSE, PRAY, GRAVE, WATCH, CHAT }
    private final World world;
    private final NavGraph graph;
    private final List<Resident> people=new ArrayList<>();
    private final Map<String,ResolvableProfile> skins=new HashMap<>();
    private final Map<Block,Integer> opened=new HashMap<>();
    private final Random random=new Random();
    private int tick, budget, cursor;
    Town(World world)throws IOException{
        this.world=world;graph=new NavGraph(Path.of("grove","nav.bin.gz"));
        for(String row:Files.readAllLines(Path.of("grove","people.txt"))){
            if(row.isBlank()||row.startsWith("#"))continue;
            people.add(new Resident(row.split("\\s+")));
        }
    }
    void update(){advance(world.getPlayers().stream().map(Player::getLocation).toList());}
    // Отдельный вход для интеграционного теста без настоящих игроков.
    void advance(List<Location> viewers){
        tick+=2;budget=4;
        if(tick%20==2){
            for(var p:people)p.refresh(viewers);
            closeDoors(false);
            conversations();
        }
        // Круговой порядок исключает предпочтение первых NPC при ограниченном бюджете A*.
        for(int i=0;i<people.size();i++){
            Resident p=people.get((cursor+i)%people.size());
            if(p.actor!=null&&p.actor.isValid())p.move();
        }
        cursor=(cursor+1)%Math.max(1,people.size());
    }
    void close(){for(var p:people)p.hide();closeDoors(true);}
    private static float yaw(double dx,double dz){return (float)Math.toDegrees(Math.atan2(-dx,dz));}
    private double density(NavGraph.Node n,int mask,Resident self){
        double count=0;
        for(Resident p:people)if(p!=self&&p.mask==mask){
            NavGraph.Node other=graph.nodes[p.current];
            if(Math.abs(other.x()-n.x())<20&&Math.abs(other.z()-n.z())<20)count++;
            if(p.goal>=0){var g=graph.nodes[p.goal];if(Math.abs(g.x()-n.x())<20&&Math.abs(g.z()-n.z())<20)count+=.6;}
        }
        return count;
    }
    private void conversations(){
        // Пары встречаются на улице/в крепости, поворачиваются и несколько секунд жестикулируют без звука.
        for(Resident a:people){
            if(!a.canChat()||random.nextDouble()>.035)continue;
            for(Resident b:people){
                if(b==a||b.mask!=a.mask||!b.canChat())continue;
                double d=a.actor.getLocation().distanceSquared(b.actor.getLocation());
                if(d<1.5||d>20||Math.abs(a.actor.getY()-b.actor.getY())>.6)continue;
                int duration=100+random.nextInt(140);
                a.talk(b,duration);b.talk(a,duration);break;
            }
        }
    }
    private void openAt(NavGraph.Node n){
        if(!world.isChunkLoaded(n.x()>>4,n.z()>>4))return;
        for(int y=(int)Math.floor(n.y());y<=(int)Math.floor(n.y())+1;y++){
            Block b=world.getBlockAt(n.x(),y,n.z());
            if(!NavGeometry.door(b))continue;
            b=NavGeometry.bottom(b);
            if(b.getBlockData() instanceof Openable d){
                if(!d.isOpen()){setDoor(b,true);opened.put(b,tick+55);}
                else if(opened.containsKey(b))opened.put(b,tick+55);
            }
        }
    }
    private void setDoor(Block b,boolean value){
        if(b.getBlockData() instanceof Openable d){
            d.setOpen(value);b.setBlockData(d,false);
            if(d instanceof org.bukkit.block.data.type.Door){
                Block top=b.getRelative(0,1,0);
                if(top.getBlockData() instanceof org.bukkit.block.data.type.Door a){a.setOpen(value);top.setBlockData(a,false);}
            }
        }
    }
    private void closeDoors(boolean all){
        var it=opened.entrySet().iterator();
        while(it.hasNext()){
            var e=it.next();Block b=e.getKey();
            if(!world.isChunkLoaded(b.getX()>>4,b.getZ()>>4))continue;
            if(!NavGeometry.door(b)){it.remove();continue;}
            if(!all&&e.getValue()>tick)continue;
            Location l=b.getLocation().add(.5,.5,.5);
            // Не захлопываем дверь перед игроком или проходящим жителем.
            if(world.getPlayers().stream().anyMatch(p->p.getLocation().distanceSquared(l)<4)||
                people.stream().anyMatch(p->p.actor!=null&&p.actor.isValid()&&p.actor.getLocation().distanceSquared(l)<2.5))continue;
            setDoor(b,false);it.remove();
        }
    }
    private final class Resident {
        private final String skin;
        private final Location home;
        private final int mask,offset;
        private final boolean station;
        private final Material item;
        private final Map<Job,int[]> choices=new EnumMap<>(Job.class);
        private final Set<Long> blocked=new HashSet<>();
        private Mannequin actor;
        private int current,goal=-1, nextIndex, pauseUntil, retryAt, chatAgain, blockedUntil;
        private int[] path=new int[0];
        private double progress;
        private Job job=Job.WALK,pausedJob=Job.WALK;
        private Resident partner;
        Resident(String[] s){
            skin=s[0];item=Material.valueOf(s[5].toUpperCase(Locale.ROOT));
            offset=Math.floorMod(Arrays.hashCode(s),10000);
            home=new Location(world,Integer.parseInt(s[1])+.5,Integer.parseInt(s[2]),Integer.parseInt(s[3])+.5,Float.parseFloat(s[4]),0);
            String mode=s.length>=9?s[8]:"walk";
            boolean capital=home.getZ()<1000;
            station=mode.equals("post")||mode.equals("bridge");
            mask=mode.equals("bridge")?NavGraph.BRIDGE:item==Material.CROSSBOW?(capital?NavGraph.CITY_WALL:NavGraph.FORT_WALL):(capital?NavGraph.CITY:NavGraph.FORT);
            current=graph.nearest(home,mask,station);
            if(current<0)throw new IllegalArgumentException("No route for "+home);
            // Наборы целей фильтруем один раз; молитвы и кладбище не зависят от случайного попадания в редкую клетку.
            for(Job j:Job.values()){
                int flag=switch(j){case HOUSE->NavGraph.INDOOR;case PRAY->NavGraph.CHURCH;case GRAVE->NavGraph.GRAVE;case WATCH,CHAT->NavGraph.STREET;default->0;};
                choices.put(j,graph.pool(current,mask,flag));
            }
        }
        void hide(){
            if(actor!=null&&actor.isValid())actor.remove();actor=null;
            path=new int[0];nextIndex=0;progress=0;goal=-1;pauseUntil=0;partner=null;
        }
        void refresh(List<Location> viewers){
            if(actor!=null&&!actor.isValid())hide();
            var pos=actor==null?graph.nodes[current].loc(world):actor.getLocation();
            double radius=actor==null?70:84;
            if(viewers.stream().noneMatch(l->l.getWorld()==world&&l.distanceSquared(pos)<radius*radius)){hide();return;}
            if(actor!=null||!pos.isChunkLoaded()||!NavGeometry.clear(world,pos.getX(),pos.getY(),pos.getZ(),false))return;
            var profile=skins.computeIfAbsent(skin,k->ResolvableProfile.resolvableProfile()
                .skinPatch(p->p.body(new NamespacedKey("quest","entity/town/"+k)).model(PlayerTextures.SkinModel.CLASSIC)).build());
            pos.setYaw(home.getYaw());
            actor=world.spawn(pos,Mannequin.class,m->{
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
                    eq.setLeggings(new ItemStack(Material.CHAINMAIL_LEGGINGS));eq.setBoots(new ItemStack(Material.IRON_BOOTS));
                    if(item==Material.IRON_SWORD)eq.setItemInOffHand(new ItemStack(Material.SHIELD));
                }
            });
            retryAt=tick+offset%20;
        }
        boolean canChat(){return !station&&(mask==NavGraph.CITY||mask==NavGraph.FORT)
            &&actor!=null&&actor.isValid()&&tick>=pauseUntil&&tick>=chatAgain
            &&(graph.nodes[current].flags()&NavGraph.STREET)!=0&&!skin.startsWith("kid");}
        void talk(Resident p,int duration){
            partner=p;pausedJob=Job.CHAT;pauseUntil=tick+duration;chatAgain=pauseUntil+220;
        }
        private void lookAt(double x,double z,float pitch){
            Location l=actor.getLocation();
            actor.setRotation(yaw(x-l.getX(),z-l.getZ()),pitch);
        }
        private Job chooseJob(){
            if(mask==NavGraph.CITY_WALL||mask==NavGraph.FORT_WALL)return Job.WALK;
            double r=random.nextDouble();
            if(mask==NavGraph.FORT)return r<.17?Job.HOUSE:r<.30?Job.WATCH:Job.WALK;
            if(r<.09)return Job.PRAY;
            if(r<.15)return Job.GRAVE;
            if(r<.41)return Job.HOUSE;
            return Job.WALK;
        }
        private int chooseGoal(Job activity){
            int[] candidates=choices.get(activity);
            if(candidates.length==0)return -1;
            var start=graph.nodes[current];
            boolean wall=mask==NavGraph.CITY_WALL||mask==NavGraph.FORT_WALL;
            int range=wall?27:mask==NavGraph.FORT?40:65;
            int minimum=wall?4:mask==NavGraph.FORT?6:10;
            int best=-1;double score=Double.NEGATIVE_INFINITY;
            for(int i=0;i<220;i++){
                int k=candidates[random.nextInt(candidates.length)];if(k==current)continue;
                var n=graph.nodes[k];int d=Math.abs(n.x()-start.x())+Math.abs(n.z()-start.z());
                if(d>range||d<minimum&&Math.abs(n.y()-start.y())<3)continue;
                if(mask==NavGraph.CITY&&activity==Job.WALK&&n.y()>71.5)continue;
                if(mask==NavGraph.FORT&&(n.x()<-40||n.x()>32||n.z()<1413||n.z()>1459))continue;
                if(!world.isChunkLoaded(n.x()>>4,n.z()>>4))continue;
                if(NavGeometry.door(world.getBlockAt(n.x(),(int)n.y(),n.z())))continue;
                if(!wall&&activity==Job.WALK&&(n.flags()&NavGraph.STREET)==0&&random.nextDouble()<.8)continue;
                double s=random.nextDouble()*6-density(n,mask,this)*.8+d*.035;
                // Пехота чаще выбирает другой этаж, если он связан с текущим.
                if(mask==NavGraph.FORT&&Math.abs(n.y()-start.y())>2)s+=1.3;
                if(s>score){score=s;best=k;}
                if(i>40&&best>=0)break;
            }
            return best;
        }
        private void plan(){
            if(tick<retryAt||budget<=0)return;budget--;retryAt=tick+10;
            if(tick>=blockedUntil){blocked.clear();blockedUntil=tick+300;}
            job=chooseJob();goal=chooseGoal(job);
            if(goal<0){job=Job.WALK;goal=chooseGoal(job);}
            if(goal<0)return;
            path=graph.path(current,goal,mask,blocked);nextIndex=0;progress=0;
            if(path.length==0){goal=-1;retryAt=tick+18;}
        }
        private void arrive(){
            goal=-1;pausedJob=job;
            int delay=switch(job){case PRAY->180+random.nextInt(221);case GRAVE->120+random.nextInt(181);
                case HOUSE->70+random.nextInt(151);case WATCH->60+random.nextInt(101);default->0;};
            pauseUntil=tick+delay;
            if(job==Job.PRAY){
                actor.setPose(Pose.SNEAKING,true);lookAt(-56.5,-90.5,23);
            }else if(job==Job.GRAVE){
                // Поворачиваемся к ближайшей надгробной плите либо к центру кладбища.
                NavGraph.Node n=graph.nodes[current];double x=-48.5,z=-125.5;double best=16;
                for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++){
                    if(dx==0&&dz==0)continue;
                    Block b=world.getBlockAt(n.x()+dx,(int)n.y(),n.z()+dz);
                    String type=b.getType().name();double d=dx*dx+dz*dz;
                    if((type.contains("STAIRS")||type.contains("SLAB")||type.contains("WALL")||type.contains("SIGN"))&&d<best){best=d;x=b.getX()+.5;z=b.getZ()+.5;}
                }
                lookAt(x,z,24);
            }
        }
        private void move(){
            if(station){
                if((tick+offset)%20<2)actor.setRotation(home.getYaw()+(float)(Math.sin((tick+offset)*.017)*24),0);
                return;
            }
            if(tick<pauseUntil){
                if(pausedJob==Job.CHAT&&partner!=null&&partner.actor!=null){
                    var l=partner.actor.getLocation();lookAt(l.getX(),l.getZ(),0);
                    if((tick+offset)%36<2)actor.swingMainHand();
                }
                return;
            }
            if(partner!=null){partner=null;chatAgain=tick+160;}
            if(actor.getPose()!=Pose.STANDING)actor.setPose(Pose.STANDING,true);
            if(nextIndex>=path.length){plan();if(nextIndex>=path.length)return;}
            int next=path[nextIndex];var a=graph.nodes[current];var b=graph.nodes[next];
            boolean climb=((a.flags()|b.flags())&NavGraph.LADDER)!=0;
            if(!world.isChunkLoaded(b.x()>>4,b.z()>>4)){
                path=new int[0];nextIndex=0;progress=0;goal=-1;retryAt=tick+20;return;
            }
            if(progress==0){
                if(((b.flags()&NavGraph.LADDER)==0&&!NavGeometry.supported(world,b.x()+.5,b.y(),b.z()+.5))||
                    !NavGeometry.edge(world,a.x()+.5,a.y(),a.z()+.5,b.x()+.5,b.y(),b.z()+.5,climb)){
                    blocked.add(NavGraph.edgeKey(current,next));path=new int[0];nextIndex=0;goal=-1;retryAt=tick+4;return;
                }
                openAt(a);openAt(b);
            }
            // Скорость в блоках за два такта. Лестницы медленнее; плавная вертикальная интерполяция.
            double speed=climb?.115:skin.startsWith("kid")?.23:.175;
            progress=Math.min(1,progress+speed);
            double f=progress,x=a.x()+.5+(b.x()-a.x())*f,z=a.z()+.5+(b.z()-a.z())*f;
            boolean vertical=a.x()==b.x()&&a.z()==b.z();
            double y=vertical?a.y()+(b.y()-a.y())*f:NavGeometry.height(a.y(),b.y(),f);
            float facing=vertical?actor.getLocation().getYaw():yaw(b.x()-a.x(),b.z()-a.z());
            // Без рывка головы при повороте на перекрёстке.
            float old=actor.getLocation().getYaw(),delta=(facing-old+540)%360-180;
            actor.teleport(new Location(world,x,y,z,old+Math.clamp(delta,-35,35),0));
            if(progress==1){
                current=next;progress=0;nextIndex++;
                if(nextIndex>=path.length)arrive();
            }
        }
    }
}
