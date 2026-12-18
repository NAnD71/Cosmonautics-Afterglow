package dev.afterglow.flight;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.devce.rocketnautics.api.orbit.AtmosphereFlags;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.DeepSpacePosition;
import dev.devce.rocketnautics.content.orbit.universe.UniverseDefinition;
import dev.devce.rocketnautics.content.orbit.universe.builder.PlanetDefinitionBuilder;
import dev.devce.rocketnautics.content.orbit.universe.builder.UniverseDefinitionBuilder;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.utils.TimeStampedPVCoordinates;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysics;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;

public class FlightCheck {
    private static void forecast() {
        assert ApproachWindow.altitude(3, 4, 0, 2, true) == 3;
        assert ApproachWindow.altitude(13, -14, 5, 10, false) == 5;
        assert ApproachWindow.altitude(8, 6, -10, 10, false) == 0;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 40 - t) == 20;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 20 - t) == 0;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 79.5 - t) == 59;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 80 - t) == -1;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 21 + t) == -1;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> 19 - t) == -1;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> Double.NaN) == -1;
        assert ApproachWindow.lastOutsideTick(1, 20, t -> t == 0 ? Double.POSITIVE_INFINITY : 1) == -1;
        assert ApproachWindow.lastOutsideTick(60, 20, t -> 23 - t) == 3;
        assert ApproachWindow.lastOutsideTick(60, 20, t -> 24 - t) == -1;
        assert ApproachWindow.lastOutsideTick(61, 20, t -> 20 - t) == -1;
        assert ApproachWindow.lastOutsideTick(0, 20, t -> 20 - t) == -1;
        System.out.println("ApproachWindow OK");
    }

    private static void replay(UniverseDefinition universe, CubePlanet planet, boolean sphere, int rate) {
        long start = 1_234_567;
        var date = DeepSpaceHelper.getDateByTicks(start);
        var rotation = planet.getRotationAtTime(date);
        int target = planet.linkedDimension().transitionHeight();
        var incoming = new TimeStampedPVCoordinates(date,
            rotation.applyTo(new Vector3D(planet.radius() + target + 500, 12000, -10000)),
            rotation.applyTo(new Vector3D(-650, 175, 350)));
        var orbit = new DeepSpacePosition();
        orbit.setLocalUniverseTicks(start);
        orbit.setTimescale(rate);
        orbit.init(universe, planet.orekitFrame(), incoming);
        assert orbit.getFrame() == planet.orekitFrame();
        assert ApproachTrajectory.mayIntersect(orbit, planet, sphere);
        int forecast = ApproachTrajectory.predict(orbit, planet, sphere);
        assert forecast >= 0;
        assert orbit.getLocalUniverseTicks() == start;
        // Compare the read-only forecast with the actual release's full propagation.
        for (int i = 0; i <= forecast; i++) {
            orbit.propagate(universe);
            var p = planet.getRotationAtTime(orbit.getLocalUniverseTime()).applyInverseTo(orbit.getCurrentPosition());
            double r = planet.radius();
            double dx = Math.max(0, Math.abs(p.getX()) - r);
            double dy = Math.max(0, Math.abs(p.getY()) - r);
            double dz = Math.max(0, Math.abs(p.getZ()) - r);
            double distance = sphere ? p.getNorm() - r : Math.sqrt(dx * dx + dy * dy + dz * dz);
            assert (distance < target) == (i == forecast);
        }
    }

    private static void assistReplay(UniverseDefinition universe, CubePlanet planet, boolean sphere) {
        long start=1_234_567;
        var date=DeepSpaceHelper.getDateByTicks(start);
        var rot=planet.getRotationAtTime(date);
        double radius=planet.radius();
        var incoming=new TimeStampedPVCoordinates(date,
            rot.applyTo(new Vector3D(radius+planet.linkedDimension().transitionHeight()+1180,12000,-10000)),
            rot.applyTo(new Vector3D(-650,175,350)));
        var orbit=new DeepSpacePosition();
        orbit.setLocalUniverseTicks(start);
        orbit.setTimescale(1);
        orbit.init(universe,planet.orekitFrame(),incoming);
        int eta=ApproachTrajectory.predict(orbit,planet,sphere);
        assert eta>0;
        var end=date.shiftedBy(eta*.05);
        var initial=planet.getRotationAtTime(end).applyInverseTo(orbit.getPosition(end));
        double scale=2*radius/59999968.;
        double targetX=-initial.getZ()+150*scale,targetZ=-initial.getY()-80*scale;
        double remaining=170;
        for(int i=0;i<=60;i++){
            int t=ApproachTrajectory.predict(orbit,planet,sphere);
            assert t>=0;
            var now=orbit.getLocalUniverseTime();
            var then=now.shiftedBy(t*.05);
            var turn=planet.getRotationAtTime(then);
            var point=turn.applyInverseTo(orbit.getPosition(then));
            double dx=(targetX+point.getZ())/scale,dz=(targetZ+point.getY())/scale;
            remaining=Math.hypot(dx,dz);
            if(t==0)break;
            if(i%2==0){
                var burn=BeaconCourse.steer(point.getX(),point.getY(),point.getZ(),dx,dz,t*.05,scale,sphere,0,0);
                if(burn!=null){
                    var dv=turn.applyTo(new Vector3D(burn.x(),burn.y(),burn.z()));
                    assert dv.getNorm()<=.800001;
                    var pv=orbit.getCurrentPVCoords();
                    orbit.init(universe,planet.orekitFrame(),new TimeStampedPVCoordinates(now,pv.getPosition(),pv.getVelocity().add(dv)));
                }
            }
            orbit.propagate(universe);
        }
        System.out.printf("Beacon %s sphere=%s, 170 -> %.3f blocks%n",planet.frame().getName(),sphere,remaining);
        assert remaining<2;
    }

    private static PlanetDefinitionBuilder decode(String json) {
        return PlanetDefinitionBuilder.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    private static void orbitSpacing(UniverseDefinition universe) {
        var sol = universe.getFrameByName("sol").orElseThrow();
        var host = universe.getGravitySourceById(universe.getIDByFrameName("verdigris").orElseThrow());
        var moon = universe.getGravitySourceById(universe.getIDByFrameName("cinnabar").orElseThrow());
        double r = host.getPosition(DeepSpaceHelper.EPOCH, sol).getNorm();
        // All four stock planets orbit sol on circular paths, so radial distance
        // between orbits is a lower bound on the separation at any phase.
        for (var name : List.of("overworld", "mars", "gas_giant", "ice_world")) {
            var other = universe.getGravitySourceById(universe.getIDByFrameName(name).orElseThrow());
            double gap = Math.abs(r - other.getPosition(DeepSpaceHelper.EPOCH, sol).getNorm());
            assert gap > host.roi() + other.roi() : name;
        }
        double separation = moon.getPosition(DeepSpaceHelper.EPOCH, host.orekitFrame()).getNorm();
        assert separation + moon.roi() < host.roi();
        assert separation - moon.roi() > universe.getPlanetById(host.id()).radius() * 2.32;
        assert separation - moon.roi() > 2_352_000 && moon.roi() > 450_000;
        System.out.printf("Orbit spacing OK, host radius %.2f, moon distance %.2f%n", r, separation);
    }

    public static void main(String[] args) throws Exception {
        if (!FlightCheck.class.desiredAssertionStatus()) throw new IllegalStateException("Use java -ea");
        forecast();
        Path data = Path.of(args[1]);
        var builder = new UniverseDefinitionBuilder();
        try (var jar = new JarFile(args[0])) {
            for (var file : List.of("sol", "overworld", "moon", "mars", "gas_giant", "ice_world")) {
                var entry = jar.getJarEntry("data/rocketnautics/universe_planets/" + file + ".json");
                try (var input = jar.getInputStream(entry)) {
                    decode(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).build(builder);
                }
            }
        }
        for (String name : List.of("verdigris", "cinnabar")) {
            var physics = DimensionPhysics.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(
                    Files.readString(data.resolve("dimension_physics/" + name + ".json")))).getOrThrow();
            var body = decode(Files.readString(data.resolve("universe_planets/" + name + ".json")));
            var planet = body.build(builder);
            var link = planet.linkedDimension();
            var gravity = builder.getGravitySource(planet.frame(), false);
            assert name.equals(body.name);
            assert Math.abs(physics.baseGravity().orElseThrow().y + body.accelerationAtSurface.orElseThrow()) < 1e-5;
            assert physics.pressureFunction().isPresent() && physics.basePressure().orElseThrow() > 0;
            assert link != null && link.key().location().equals(physics.dimension());
            var pressure = physics.pressureFunction().orElseThrow();
            assert pressure.evaluateFunction(290) == 1 && pressure.evaluateFunction(19000) == 0;
            assert link.entityDragMultiplier().getPoints().equals(pressure.getPoints());
            assert link.key().location().toString().equals("afterglow:" + name);
            assert link.allowedTransfer().allowToSpace() && link.allowedTransfer().allowToDimension();
            assert link.renderUniverseInDimension() && link.controlsDimensionDayTime();
            assert !link.atmosphere().tailMap(320).values().iterator().next().contains(AtmosphereFlags.DROWNING);
            assert gravity.roi() > planet.radius() * Math.sqrt(3) + link.transitionHeight();
            System.out.printf("%s OK, influence radius %.2f%n", name, gravity.roi());
        }
        var universe = builder.build();
        assert universe.getPlanets().size() == 8;
        assert universe.getIDByFrameName("verdigris").isPresent();
        assert universe.getIDByFrameName("cinnabar").isPresent();
        orbitSpacing(universe);
        for (var name : List.of("verdigris", "cinnabar")) {
            var planet = universe.getPlanetById(universe.getIDByFrameName(name).orElseThrow());
            assistReplay(universe,planet,true);
            assistReplay(universe,planet,false);
            for (int scale : new int[] {1, 4}) {
                replay(universe, planet, true, scale);
                replay(universe, planet, false, scale);
            }
        }
        System.out.println("8 arrival forecasts matched full orbit propagation.");
        System.out.println("Cosmonautics and Sable OK, 8 bodies in one universe.");
    }
}
