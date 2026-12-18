package dev.afterglow.flight;

/** All offsets are in destination blocks. Corrections are in orbital units/s. */
public final class BeaconCourse {
    private BeaconCourse() {}
    public static final double CAPTURE=2048;
    public static boolean inRange(double clearance,double radius,boolean already) {
        double enter=Math.clamp(radius*.1,4000,96000);
        return radius>0 && Double.isFinite(clearance) && clearance<=enter*(already?1.30:1);
    }
    public static boolean captures(double x,double z) {
        return Math.hypot(x,z)<=CAPTURE;
    }

    // Invert the dominant-axis projection without introducing a radial burn.
    // Pole and side faces have different signs; never extrapolate through a seam.
    public record Burn(double x,double y,double z) {}
    // Before the crossing can be predicted, subtract measured ground-track drift
    // from the required closing velocity. The capture test always uses real error.
    public static Burn steer(double x,double y,double z,double dx,double dz,double seconds,
                             double unitsPerBlock,boolean sphere,double driftX,double driftZ) {
        if(!Double.isFinite(x+y+z+dx+dz+seconds+unitsPerBlock+driftX+driftZ) || !captures(dx,dz)
            || seconds<=0 || unitsPerBlock<=0)return null;
        double a=Math.abs(x),b=Math.abs(y),c=Math.abs(z);
        if(Math.hypot(dx,dz)<.75 && Math.hypot(driftX,driftZ)<.5)return null;
        double u=(dx-seconds*driftX)*unitsPerBlock,v=(dz-seconds*driftZ)*unitsPerBlock;
        double i,j,k;
        if(c>Math.max(a,b)){
            i=Math.signum(z)*u;j=-v;k=sphere?-(i*x+j*y)/z:0;
            if(Math.max(Math.abs(x+i),Math.abs(y+j))>=Math.abs(z+k))return null;
        }else if(a>Math.max(b,c)){
            k=-Math.signum(x)*u;j=-v;i=sphere?-(k*z+j*y)/x:0;
            if(Math.max(Math.abs(z+k),Math.abs(y+j))>=Math.abs(x+i))return null;
        }else if(b>Math.max(a,c)){
            i=u;k=v;j=sphere?-(i*x+k*z)/y:0;
            if(Math.max(Math.abs(x+i),Math.abs(z+k))>=Math.abs(y+j))return null;
        }else return null;
        double length=Math.sqrt(i*i+j*j+k*k);
        if(!Double.isFinite(length) || length<=0)return null;
        // At most 0.8 m/s per pulse. No position snaps, even on the last tick.
        double gain=Math.min(.68/Math.max(.10,seconds),.8/length);
        return new Burn(i*gain,j*gain,k*gain);
    }
}
