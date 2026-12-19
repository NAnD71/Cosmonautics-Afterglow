package dev.afterglowbliss;

import dev.afterglowbliss.EntryGeometry.Point;
import java.util.Random;

/** Exercise all dominant faces and the previous-tick exit convention without a game runtime. */
public final class EntryGeometryTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static void equal(double a,double b){check(Math.abs(a-b)<1.e-5);}
    public static void main(String[] args){
        var random=new Random(656);
        Point[] axes={new Point(0,0,1),new Point(0,0,-1),new Point(1,0,0),new Point(-1,0,0),
                      new Point(0,1,0),new Point(0,-1,0)};
        for(boolean sphere:new boolean[]{true,false}){
            for(Point axis:axes)for(int i=0;i<1024;i++){
                double x=random.nextDouble(-40,40),z=random.nextDouble(-40,40);
                Point eye=axis.times(120);
                Point p=EntryGeometry.target(x,z,100,5,sphere,eye);
                equal(EntryGeometry.height(p,100,sphere),5);
                equal(p.dot(axis),p.major());
                if(axis.x()!=0){equal(x,-axis.x()*p.z());equal(z,-p.y());}
                if(axis.z()!=0){equal(x,axis.z()*p.x());equal(z,-p.y());}
                if(axis.y()!=0){equal(x,p.x());equal(z,p.z());}
                Point q=EntryGeometry.footprint(p.times(2.6),100,5,sphere);
                equal(q.x(),p.x());equal(q.y(),p.y());equal(q.z(),p.z());
                Point foot=axis.times(100);
                check(EntryGeometry.visible(foot,eye,100,sphere));
                check(!EntryGeometry.visible(foot,eye.times(-1),100,sphere));
            }
        }
        check(EntryGeometry.target(90,95,100,5,true,axes[0])==null);
        check(EntryGeometry.forecast(1,t->10-t)==10);
        check(EntryGeometry.forecast(1,t->0.5-t)==0);
        check(EntryGeometry.forecast(1,t->60-t)==-1);
        check(EntryGeometry.forecast(1,true,t->239.5-t)==239);
        check(EntryGeometry.forecast(1,true,t->320-t)==-1);
        check(EntryGeometry.forecast(2,true,t->90-t)==-1);
        check(EntryGeometry.forecast(0,t->1-t)==-1);
        check(EntryGeometry.forecast(60,t->5-t)==-1);
        System.out.println("12288 inverse projections, visibility, invalid corners and approach timing OK");
    }
}
