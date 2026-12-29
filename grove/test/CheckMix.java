package quest;
import java.nio.file.*;
import java.util.*;

public class CheckMix {
    public static void main(String[] args)throws Exception{
        assert new Mix(-56,69,-98).church;
        assert !new Mix(-56,69,-114).church;
        assert !new Mix(-56,82,-98).church;
        assert !new Mix(-33,69,-98).church;
        try(Scanner s=new Scanner(Path.of(args[0]))){
            while(s.hasNextInt())Mix.route.add(new Mix.Point(s.nextInt(),s.nextInt()));
        }
        for(int[] point:new int[][]{{18,81,588},{9,79,790}}){
            Mix m=new Mix(point[0],point[1],point[2]);assert m.forest==0 && m.birds==1;
        }
        for(int[] side:new int[][]{{0,17},{17,37}}){
            double len=0;
            for(int i=side[0]+1;i<side[1];i++){
                var a=Mix.route.get(i-1);var b=Mix.route.get(i);
                len+=Math.hypot(a.x()-b.x(),a.z()-b.z());
            }
            double d=0;
            for(int i=side[0]+1;i<side[1];i++){
                var a=Mix.route.get(i-1);var b=Mix.route.get(i);
                double l=Math.hypot(a.x()-b.x(),a.z()-b.z());
                for(double s=0;s<l;s+=.25){
                    Mix m=new Mix(a.x()+(b.x()-a.x())*s/l,99,a.z()+(b.z()-a.z())*s/l);
                    if(d+s>=len*.5)assert m.birds==0 && m.forest==1;
                }
                d+=l;
            }
        }
        for(int y=25;y<=99;y++){
            for(int z:new int[]{600+99-y,848-99+y}){
                Mix m=new Mix(224,y,z);
                assert m.birds==0;
                if(y<=62)assert m.forest==0 && m.cave==1;
                if(y==99)assert m.forest==1 && m.cave==0;
            }
        }
        Mix forest=new Mix(224,99,577),hall=new Mix(224,25,724);
        assert hall.cave==1 && forest.cave==0 && forest.forest==1;
        assert new Mix(-160,38,2227).metro==1;
        assert new Mix(-160,74,2066).city==1;
        assert new Mix(40,84,2940).ruins==1;
        assert new Mix(23,73,1391).birds==0;
        System.out.println("Location checks OK");
    }
}
