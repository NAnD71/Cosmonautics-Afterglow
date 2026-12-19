package dev.afterglow.flight;

import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.content.orbit.universe.DeepSpacePosition;

/** Read-only evaluation of the current conic. No advance of the actual flight clock. */
final class ApproachTrajectory {
    private ApproachTrajectory() {}

    static boolean mayIntersect(DeepSpacePosition orbit, CubePlanet planet, boolean sphere) {
        // A rotating cube fits in its circumscribed sphere at any point in time.
        var conic = orbit.getOrbit();
        double periapsis = conic.getA() * (1.0 - conic.getE());
        double envelope = planet.radius() * (sphere ? 1.0 : Math.sqrt(3))
                + planet.linkedDimension().transitionHeight();
        return periapsis <= envelope + 1.0;
    }

    static int predict(DeepSpacePosition orbit, CubePlanet planet, boolean sphere) {
        return predict(orbit, planet, sphere, 60);
    }

    static int predict(DeepSpacePosition orbit, CubePlanet planet, boolean sphere, int horizon) {
        long start = orbit.getLocalUniverseTicks();
        int scale = orbit.getTimescale();
        return ApproachWindow.lastOutsideTick(scale, planet.linkedDimension().transitionHeight(), horizon, i -> {
            var date = DeepSpaceHelper.getDateByTicks(start + (long) i * scale);
            var p = planet.getRotationAtTime(date).applyInverseTo(orbit.getPosition(date));
            return ApproachWindow.altitude(p.getX(), p.getY(), p.getZ(), planet.radius(), sphere);
        });
    }
}
