package quest;

import java.io.*;
import java.util.*;
import java.util.zip.GZIPOutputStream;
import org.bukkit.*;
import org.bukkit.plugin.java.JavaPlugin;

/** Однократное построение графа на копии карты. Не устанавливать на игровой сервер. */
public final class ExportNav extends JavaPlugin {
    record Node(int x,int y16,int z,int mask,int flags) { double y(){return y16/16.;} }
    record Col(int x,int z) {}
    static final int CITY=1, FORT=2, CITY_WALL=4,FORT_WALL=8,BRIDGE=16;
    static final int CHURCH=1,GRAVE=2,INDOOR=4,STREET=8,LADDER=16;
    final List<Node> nodes=new ArrayList<>();
    final Map<Col,List<Integer>> columns=new HashMap<>();
    private boolean roof(World w,int x,int y,int z){
        for(int i=y+2;i<y+9;i++){
            var b=w.getBlockAt(x,i,z);String s=b.getType().name();
            if(b.getType().isSolid()&&!s.endsWith("_LEAVES")&&!s.endsWith("_LOG")&&!s.contains("FENCE"))return true;
        }
        return false;
    }
    private void scan(World w,int x0,int x1,int z0,int z1,int y0,int y1,int region){
        for(int cx=x0>>4;cx<=x1>>4;cx++)for(int cz=z0>>4;cz<=z1>>4;cz++)w.getChunkAt(cx,cz).addPluginChunkTicket(this);
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++)for(int by=y0;by<=y1;by++){
            var b=w.getBlockAt(x,by,z);
            boolean climb=b.getType()==Material.LADDER||b.getType()==Material.SCAFFOLDING;
            double t=climb?0:NavGeometry.top(b);
            if(t<0)continue;
            double y=by+t;
            int mask=0, flags=0;
            if(region==CITY){
                // Городу не позволяем выбираться на внешние стены; военным — сходить с них.
                boolean wall=(Math.abs(x)>=93||Math.abs(z)>=147)&&y>=73.5&&y<=79;
                if(wall)mask=CITY_WALL;
                if(!wall&&Math.abs(x)<=93&&Math.abs(z)<=148&&y>=67.5&&y<=77.5)mask=CITY;
                if(x>=-60&&x<=-52&&z>=-104&&z<=-92&&y<71)flags|=CHURCH;
                if(x>=-53&&x<=-42&&z>=-135&&z<=-116&&y<71)flags|=GRAVE;
            }else if(region==FORT){
                // Общая пехотная сеть: все доступные этажи, включая лестницы.
                if(y>=69&&y<=114)mask=FORT;
                if(y>=87.75&&y<=94.1&&(z<=1421||z>=1450||x<=-32||x>=21))mask|=FORT_WALL;
            }else mask=BRIDGE;
            if(mask==0||!NavGeometry.clear(w,x+.5,y,z+.5,true,climb))continue;
            if(climb)flags|=LADDER;
            flags|=roof(w,x,(int)Math.floor(y),z)?INDOOR:STREET;
            Node n=new Node(x,(int)Math.round(y*16),z,mask,flags);
            columns.computeIfAbsent(new Col(x,z),k->new ArrayList<>()).add(nodes.size());
            nodes.add(n);
        }
    }
    public void onEnable(){
        Bukkit.getScheduler().runTaskLater(this,()->{
            try{
                World w=Bukkit.getWorlds().getFirst();
                scan(w,-99,98,-153,153,66,81,CITY);
                scan(w,-59,36,1406,1463,68,114,FORT);
                scan(w,-125,-115,1455,1461,72,77,BRIDGE);
                int edges=0;
                try(var out=new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(new FileOutputStream("nav.bin.gz"))))){
                    out.writeInt(0x4e415631);out.writeInt(nodes.size());
                    for(Node n:nodes){
                        out.writeShort(n.x);out.writeShort(n.y16);out.writeShort(n.z);out.writeByte(n.mask);out.writeByte(n.flags);
                    }
                    for(int i=0;i<nodes.size();i++){
                        Node n=nodes.get(i);var list=new ArrayList<Integer>();
                        for(int[] d:new int[][]{{1,0},{-1,0},{0,1},{0,-1},{0,0}})
                            for(int j:columns.getOrDefault(new Col(n.x+d[0],n.z+d[1]),List.of())){
                                Node m=nodes.get(j);
                                boolean climb=((n.flags|m.flags)&LADDER)!=0;
                                if(j!=i&&(d[0]!=0||d[1]!=0||climb&&n.y16!=m.y16)
                                  &&(n.mask&m.mask)!=0&&Math.abs(n.y16-m.y16)<=16
                                  &&NavGeometry.edge(w,n.x+.5,n.y(),n.z+.5,m.x+.5,m.y(),m.z+.5,climb))list.add(j);
                            }
                        out.writeByte(list.size());for(int j:list)out.writeInt(j);edges+=list.size();
                    }
                }
                getLogger().info("NAV EXPORT PASSED nodes="+nodes.size()+" edges="+edges);
            }catch(Throwable e){e.printStackTrace();}
            finally{Bukkit.shutdown();}
        },20);
    }
}
