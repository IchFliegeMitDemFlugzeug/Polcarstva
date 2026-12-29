package quest;

import org.bukkit.Location;
import org.bukkit.World;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Общий неизменяемый граф; A* вызывается только при смене задания, не каждый тик. */
final class NavGraph {
    static final int CITY=1,FORT=2,CITY_WALL=4,FORT_WALL=8,BRIDGE=16;
    static final int CHURCH=1,GRAVE=2,INDOOR=4,STREET=8,LADDER=16;
    record Node(int x,int y16,int z,int mask,int flags) {
        double y(){return y16/16.;}
        Location loc(World w){return new Location(w,x+.5,y(),z+.5);}
    }
    record QueueNode(int id,float score){}
    final Node[] nodes;
    final int[][] edges;
    final Map<Integer,int[]> groups=new HashMap<>();
    final Map<Integer,List<int[]>> components=new HashMap<>();
    record Pool(int mask,int group,int flag){}
    final Map<Pool,int[]> pools=new HashMap<>();
    final float[] distance;
    final int[] previous,seen;
    int serial;
    NavGraph(Path path)throws IOException {
        try(var in=new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path))))){
            if(in.readInt()!=0x4e415631)throw new IOException("nav magic");
            int n=in.readInt();if(n<1||n>250000)throw new IOException("nav count");
            nodes=new Node[n];edges=new int[n][];
            for(int i=0;i<n;i++)nodes[i]=new Node(in.readShort(),in.readShort(),in.readShort(),in.readUnsignedByte(),in.readUnsignedByte());
            for(int i=0;i<n;i++){
                int k=in.readUnsignedByte();if(k>20)throw new IOException("nav degree");
                edges[i]=new int[k];for(int j=0;j<k;j++){int id=in.readInt();if(id<0||id>=n)throw new IOException("nav edge");edges[i][j]=id;}
            }
            if(in.read()!=-1)throw new IOException("nav trailing data");
        }
        distance=new float[nodes.length];previous=new int[nodes.length];seen=new int[nodes.length];
        // Связные компоненты вычисляем один раз для каждого типа маршрута.
        for(int mask:new int[]{CITY,FORT,CITY_WALL,FORT_WALL,BRIDGE}){
            int[] g=new int[nodes.length];Arrays.fill(g,-1);List<int[]> parts=new ArrayList<>();
            int[] queue=new int[nodes.length];
            for(int start=0;start<nodes.length;start++)if((nodes[start].mask&mask)!=0&&g[start]<0){
                int len=1;queue[0]=start;g[start]=parts.size();
                for(int at=0;at<len;at++)for(int j:edges[queue[at]])
                    if((nodes[j].mask&mask)!=0&&g[j]<0){g[j]=parts.size();queue[len++]=j;}
                parts.add(Arrays.copyOf(queue,len));
            }
            groups.put(mask,g);components.put(mask,parts);
        }
    }
    int[] component(int id,int mask){return components.get(mask).get(groups.get(mask)[id]);}
    int[] pool(int id,int mask,int flag){
        var key=new Pool(mask,groups.get(mask)[id],flag);
        return pools.computeIfAbsent(key,k->Arrays.stream(component(id,mask))
            .filter(i->(nodes[i].flags&LADDER)==0&&(flag==0||(nodes[i].flags&flag)!=0)).toArray());
    }
    int nearest(Location l,int mask,boolean watch){
        double best=Double.POSITIVE_INFINITY;int id=-1;
        for(int i=0;i<nodes.length;i++){
            Node n=nodes[i];if((n.mask&mask)==0||(n.flags&LADDER)!=0)continue;
            double d=sq(n.x+.5-l.getX())+sq(n.z+.5-l.getZ())+4*sq(n.y()-l.getY());
            // Патруль не должен начинаться на одиночной площадке.
            if(!watch&&component(i,mask).length<8)continue;
            if(d<best){best=d;id=i;}
        }
        return id;
    }
    private static double sq(double x){return x*x;}
    static float heuristic(Node a,Node b){return Math.abs(a.x-b.x)+Math.abs(a.z-b.z)+.12f*Math.abs(a.y16-b.y16)/16;}
    /** Возвращает путь без стартового узла. Ограничение расширений защищает главный поток. */
    int[] path(int start,int goal,int mask,Set<Long> blocked){
        if(start==goal||groups.get(mask)[start]!=groups.get(mask)[goal])return new int[0];
        serial++;if(serial==0){Arrays.fill(seen,0);serial=1;}
        var pq=new PriorityQueue<QueueNode>(Comparator.comparingDouble(QueueNode::score));
        seen[start]=serial;distance[start]=0;previous[start]=-1;pq.add(new QueueNode(start,heuristic(nodes[start],nodes[goal])));
        int expansions=0;
        while(!pq.isEmpty()&&expansions++<12000){
            QueueNode q=pq.poll();int id=q.id;
            if(q.score>distance[id]+heuristic(nodes[id],nodes[goal])+.001)continue;
            if(id==goal){
                int len=0;for(int a=goal;a!=start;a=previous[a])len++;
                int[] out=new int[len];int i=len;for(int a=goal;a!=start;a=previous[a])out[--i]=a;return out;
            }
            for(int j:edges[id]){
                if((nodes[j].mask&mask)==0||blocked.contains(edgeKey(id,j)))continue;
                float cost=distance[id]+1+.15f*Math.abs(nodes[j].y16-nodes[id].y16)/16;
                if(seen[j]!=serial||cost<distance[j]){
                    seen[j]=serial;distance[j]=cost;previous[j]=id;pq.add(new QueueNode(j,cost+heuristic(nodes[j],nodes[goal])));
                }
            }
        }
        return new int[0];
    }
    static long edgeKey(int a,int b){return ((long)Math.min(a,b)<<32)|(Math.max(a,b)&0xffffffffL);}
}
