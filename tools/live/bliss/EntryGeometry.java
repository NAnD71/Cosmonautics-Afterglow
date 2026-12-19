package dev.afterglowbliss;

/** Inverse of the six dominant-axis projections in Cosmonautics 26.12.310.
 * Coordinates are planet-fixed. On a sphere some border corners have no inverse. */
final class EntryGeometry {
    record Point(double x,double y,double z) {
        double dot(Point p){return x*p.x+y*p.y+z*p.z;}
        double norm(){return Math.sqrt(dot(this));}
        Point times(double k){return new Point(x*k,y*k,z*k);}
        double major(){return Math.max(Math.abs(x),Math.max(Math.abs(y),Math.abs(z)));}
    }
    static double height(Point p,double r,boolean sphere){
        if(sphere)return p.norm()-r;
        double a=Math.max(0,Math.abs(p.x)-r), b=Math.max(0,Math.abs(p.y)-r), c=Math.max(0,Math.abs(p.z)-r);
        return Math.sqrt(a*a+b*b+c*c);
    }
    static Point footprint(Point eye,double r,double boundary,boolean sphere){
        if(sphere)return eye.times((r+boundary)/eye.norm());
        double lo=0,hi=(r+boundary)/eye.major();
        for(int i=0;i<32;i++){
            double mid=(lo+hi)*.5;
            if(height(eye.times(mid),r,false)<boundary)lo=mid;
            else hi=mid;
        }
        return eye.times(hi);
    }
    static Point target(double x,double z,double radius,double gate,boolean sphere,Point eye){
        double h=radius+gate;
        if(sphere)h=Math.sqrt(h*h-x*x-z*z);
        if(!(h>Math.max(Math.abs(x),Math.abs(z))))return null;
        Point best=null;
        double score=Double.NEGATIVE_INFINITY;
        for(Point p:new Point[]{new Point(x,-z,h),new Point(-x,-z,-h),
                new Point(h,-z,-x),new Point(-h,-z,x),new Point(x,h,z),new Point(x,-h,z)}){
            double d=p.dot(eye);
            if(d>score){score=d;best=p;}
        }
        return best;
    }
    static boolean visible(Point ground,Point eye,double r,boolean sphere){
        if(sphere)return ground.dot(eye)>r*r;
        return Math.abs(ground.x)>=r-1e-6 && eye.x*ground.x>r*r
            || Math.abs(ground.y)>=r-1e-6 && eye.y*ground.y>r*r
            || Math.abs(ground.z)>=r-1e-6 && eye.z*ground.z>r*r;
    }
    // The server tests the next propagated point and transfers the PREVIOUS state.
    static int forecast(int speed,java.util.function.IntToDoubleFunction clearance){
        return forecast(speed,false,clearance);
    }
    static int forecast(int speed,boolean guided,java.util.function.IntToDoubleFunction clearance){
        if(speed<1 || speed>60 || !(clearance.applyAsDouble(0)>=0))return -1;
        int end=guided && speed==1?320:Math.min(60,240/speed);
        for(int lo=0;lo<end;lo+=lo<60?5:20){
            int hi=Math.min(end,lo+(lo<60?5:20));
            if(clearance.applyAsDouble(hi)<0){
                while(hi-lo>1){
                    int mid=(lo+hi)>>>1;
                    if(clearance.applyAsDouble(mid)<0)hi=mid; else lo=mid;
                }
                return lo;
            }
        }
        return -1;
    }
}
