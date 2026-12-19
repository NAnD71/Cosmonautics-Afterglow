package dev.afterglow.flight;

public final class SurfaceRegionTest {
    public static void main(String[] args) {
        if(!SurfaceRegionTest.class.desiredAssertionStatus())throw new AssertionError("use -ea");
        assert SurfaceRegion.index(-32768)==0;
        assert SurfaceRegion.index(-32768.01)==-1;
        assert SurfaceRegion.index(32768)==1;
        assert SurfaceRegion.project(65648.5,112)==112.5;
        assert SurfaceRegion.project(-145.5,-65682)==-65681.5;
        for(int x=-29999984;x<29999984;x+=397){
            double local=SurfaceRegion.local(x+.5);
            assert local>=-32768 && local<32768;
            assert SurfaceRegion.project(local,x)==x+.5;
            assert SurfaceRegion.project(x+.5,x)==x+.5;
        }
        System.out.println("Region boundaries, negative axes and round trips OK");
    }
}
