package quest;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Gate;
import org.bukkit.util.BoundingBox;

/** Общие проверки поверхности для экспорта и для живого мира. Координаты форм реальных блоков. */
final class NavGeometry {
    static boolean door(Block b) {
        var d=b.getBlockData();
        return (d instanceof Door && b.getType()!=Material.IRON_DOOR || d instanceof Gate);
    }
    static boolean dangerous(Block b) {
        String n=b.getType().name();
        return b.isLiquid() || n.equals("FIRE") || n.equals("SOUL_FIRE") || n.equals("COBWEB")
            || n.equals("POWDER_SNOW") || n.contains("CAMPFIRE") || n.equals("CACTUS") || n.equals("SWEET_BERRY_BUSH");
    }
    static boolean floor(Block b) {
        Material m=b.getType();
        if(m.isAir()||dangerous(b))return false;
        String n=m.name();
        if(n.endsWith("_CARPET"))return true;
        if(!m.isSolid())return false;
        return !(n.contains("FENCE")||n.endsWith("_WALL")||n.contains("DOOR")
            ||n.endsWith("_LEAVES")||n.contains("CHEST")||n.endsWith("_BED")
            ||n.contains("GLASS")||n.contains("PANE")||n.contains("FURNACE")||n.contains("TABLE")
            ||n.contains("ANVIL")||n.contains("BARREL")||n.contains("BOOKSHELF")||n.contains("CAULDRON")
            ||n.contains("HOPPER")||n.contains("SKULL")||n.contains("HEAD")||n.contains("POT")
            ||n.contains("LANTERN")||n.contains("BELL")||n.contains("CAKE")||n.contains("PISTON"));
    }
    static double top(Block b) {
        double top=-1;
        if(!floor(b))return top;
        for(BoundingBox q:b.getCollisionShape().getBoundingBoxes())
            if(q.getMaxX()>.21&&q.getMinX()<.79&&q.getMaxZ()>.21&&q.getMinZ()<.79)top=Math.max(top,q.getMaxY());
        return top;
    }
    static boolean clear(World w,double x,double y,double z,boolean doors) { return clear(w,x,y,z,doors,false); }
    static boolean clear(World w,double x,double y,double z,boolean doors,boolean climbing) {
        // Проверяем объём тела, а не только материал в центре. Не загружаем недоступные чанки.
        double minX=x-.29,maxX=x+.29,minZ=z-.29,maxZ=z+.29,minY=y+.0001,maxY=y+1.79;
        for(int bx=(int)Math.floor(minX);bx<=Math.floor(maxX);bx++)
        for(int bz=(int)Math.floor(minZ);bz<=Math.floor(maxZ);bz++){
            if(!w.isChunkLoaded(bx>>4,bz>>4))return false;
            for(int by=(int)Math.floor(minY);by<=Math.floor(maxY);by++){
                Block b=w.getBlockAt(bx,by,bz);
                if(dangerous(b))return false;
                if(b.getType().isAir()||doors&&door(b)||climbing&&(b.getType()==Material.LADDER||b.getType()==Material.SCAFFOLDING))continue;
                for(BoundingBox q:b.getCollisionShape().getBoundingBoxes())
                    if(q.getMaxX()+bx>minX&&q.getMinX()+bx<maxX&&q.getMaxZ()+bz>minZ&&q.getMinZ()+bz<maxZ
                      &&q.getMaxY()+by>minY&&q.getMinY()+by<maxY)return false;
            }
        }
        return true;
    }
    static double height(double a,double b,double f){
        // Подъём до пересечения ребра ступени; спуск после пересечения.
        if(b>a)return a+(b-a)*Math.min(1,f*5);
        return b+(a-b)*Math.min(1,(1-f)*5);
    }
    static boolean edge(World w,double x,double y,double z,double X,double Y,double Z){ return edge(w,x,y,z,X,Y,Z,false); }
    static boolean edge(World w,double x,double y,double z,double X,double Y,double Z,boolean climbing){
        if(Math.abs(y-Y)>1.001)return false;
        for(double f:new double[]{.18,.36,.5,.64,.82,1})
            if(!clear(w,x+(X-x)*f,x==X&&z==Z?y+(Y-y)*f:height(y,Y,f),z+(Z-z)*f,true,climbing))return false;
        return true;
    }
    static Block bottom(Block b){
        if(b.getBlockData() instanceof Door d && d.getHalf()==Bisected.Half.TOP)return b.getRelative(0,-1,0);
        return b;
    }
    static boolean supported(World w,double x,double y,double z) {
        if(!w.isChunkLoaded((int)Math.floor(x)>>4,(int)Math.floor(z)>>4))return false;
        Block b=w.getBlockAt((int)Math.floor(x),(int)Math.floor(y-.001),(int)Math.floor(z));
        double t=top(b);
        return t>=0&&Math.abs(b.getY()+t-y)<.02;
    }
}
