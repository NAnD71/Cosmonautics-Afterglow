package dev.afterglow.flight;

public final class BeaconCourseTest {
    public static void main(String[] args) {
        if(!BeaconCourseTest.class.desiredAssertionStatus())throw new AssertionError("use -ea");
        assert ApproachWindow.lastOutsideTick(1,100,t->339.5-t)==-1;
        assert ApproachWindow.lastOutsideTick(1,100,320,t->339.5-t)==239;
        assert ApproachWindow.lastOutsideTick(1,100,320,t->420-t)==-1;
        assert BeaconCourse.inRange(84000,840000,false);
        assert !BeaconCourse.inRange(84001,840000,false);
        assert BeaconCourse.inRange(104000,840000,true);
        assert !BeaconCourse.inRange(110000,840000,true);
        assert !BeaconCourse.inRange(Double.NaN,840000,false);
        assert !BeaconCourse.captures(1600,1600);
        assert BeaconCourse.captures(2048,0);
        assert BeaconCourse.steer(0,0,100,2049,0,1,.01,true,0,0)==null;
        assert BeaconCourse.steer(0,0,100,0,0,1,.01,true,0,0)==null;
        assert BeaconCourse.steer(0,0,100,10,0,0,.01,true,0,0)==null;
        assert BeaconCourse.steer(100,100,0,15,20,1,.01,false,0,0)==null;
        for(int face=0;face<3;face++)for(int s:new int[]{-1,1})for(boolean sphere:new boolean[]{false,true}){
            double[] p={1,2,3}; p[face]=s*100;
            var dv=BeaconCourse.steer(p[0],p[1],p[2],1800,-900,1,.01,sphere,0,0);
            double x=dv.x(),y=dv.y(),z=dv.z();
            assert Math.sqrt(x*x+y*y+z*z)<=.8000001;
            assert (face==0?-s*z:face==1?x:s*x)>0;
            assert (face==1?z:-y)<0;
            if(sphere)assert Math.abs(x*p[0]+y*p[1]+z*p[2])<1e-9;
            else assert new double[]{x,y,z}[face]==0;
        }
        double x=0,v=0;
        for(int i=0;i<170;i++){
            var dv=BeaconCourse.steer(x,0,1000,500-x/.01,0,2,.01,false,v/.01,0);
            if(dv!=null)v+=dv.x();
            x+=v*.1;
        }
        assert Math.abs(500-x/.01)<1;
        System.out.println("Capture, hysteresis, all 12 face/shape cases, drift damping and delta-v cap OK");
    }
}
