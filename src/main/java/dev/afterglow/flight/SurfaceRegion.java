package dev.afterglow.flight;

/** Centered 65536-block tiles, with the native orbital scale preserved in each tile. */
public final class SurfaceRegion {
    private SurfaceRegion() {}
    public static final int SIZE=65536;
    public static int index(double position) {
        return (int)Math.floor(position/SIZE+.5);
    }
    public static double local(double position){
        return position-SIZE*(double)index(position);
    }
    public static double project(double raw,int destination) {
        return local(raw)+SIZE*(double)index(destination);
    }
    public static String label(int x,int z){
        return "R["+index(x)+","+index(z)+"]";
    }
}
