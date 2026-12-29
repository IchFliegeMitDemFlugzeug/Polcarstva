package quest;
import java.util.*;

final class Mix {
    record Point(int x,int z){}
    static final List<Point> route=new ArrayList<>();
    static double fade(double value){
        double t=Math.clamp(value,0,1);return t*t*(3-2*t);
    }
    static double trail(double x,double z){
        int start=z<724?0:17, end=start==0?17:route.size();
        double best=1e6,length=0,s=0;
        for(int i=start+1;i<end;i++){
            Point p=route.get(i-1),q=route.get(i);
            double dx=q.x-p.x,dz=q.z-p.z,len=Math.hypot(dx,dz);
            double t=Math.clamp(((x-p.x)*dx+(z-p.z)*dz)/(len*len),0,1);
            double d=Math.hypot(x-p.x-t*dx,z-p.z-t*dz);
            if(d<best){best=d;s=length+t*len;}
            length+=len;
        }
        return fade(s/(length*.5))*fade((42-best)/22);
    }
    final double forest,birds,cave,city,metro,capital,palace,fort,ruins,waste,road;
    final boolean church;
    Mix(double x,double y,double z){
        boolean hall=(Math.abs(x-224)<14||y<72&&Math.abs(x-224)<80)&&z>=588&&z<=860&&y<102;
        cave=hall?fade((99-y)/37):0;
        double trees=hall?1:(x>3&&z>500&&z<935?trail(x,z):0);
        forest=trees*(1-cave);
        double bank=1498+15*Math.sin(x/63)+10*Math.sin(x/29);
        double light=fade((bank-z)/150);
        capital=fade((128-Math.abs(x))/36)*fade((179-Math.abs(z))/40);
        // Ряды скамей, синий проход и алтарь в церкви у кладбища.
        church=x>=-61&&x< -50&&z>=-108&&z< -88&&y>=68&&y<79;
        palace=fade((57-Math.hypot(x+40,z-80))/22);
        fort=fade((130-Math.hypot(x-15,z-1403))/48)*fade((bank-z)/18);
        birds=(1-trees)*fade((1360-z)/230)*(1-palace*.8);
        road=light*(1-trees)*(1-capital)*(1-fort);
        metro=fade((75-y)/22)*fade((120-Math.abs(x+145))/24)*fade((130-Math.abs(z-2230))/30);
        city=fade((320-Math.abs(x+155))/60)*fade((280-Math.abs(z-2100))/58)*(1-metro);
        waste=fade((z-bank)/65)*fade((2560-z)/200)*(1-city)*(1-metro);
        ruins=fade((210-Math.hypot(x-40,z-2830))/95);
    }
}
