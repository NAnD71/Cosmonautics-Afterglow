package dev.afterglow.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import dev.devce.rocketnautics.api.orbit.DeepSpaceHelper;
import dev.devce.rocketnautics.client.DeepSpaceHandler;
import dev.devce.rocketnautics.content.orbit.universe.CubePlanet;
import dev.devce.rocketnautics.shaded.hipparchus.geometry.euclidean.threed.Vector3D;
import dev.devce.rocketnautics.shaded.orekit.time.AbsoluteDate;
import org.joml.Vector3f;

/** No generated server biome textures are needed for bodies with a client appearance profile. */
public final class PlanetPass {
    private static boolean warned;
    public static void localHorizon(CubePlanet body, Vector3D eye, PoseStack pose, AbsoluteDate date, double altitude) {
        float t=(float)Math.clamp((altitude-1400.0)/3800.0,0.,1.);
        float fade=t*t*(3-2*t);
        if (draw(body,eye,pose,date,fade)) OrbitalRenderer.horizonWeight=fade;
    }

    public static boolean draw(CubePlanet body, Vector3D eye, PoseStack pose, AbsoluteDate date) {
        return draw(body,eye,pose,date,1f);
    }

    private static boolean draw(CubePlanet body, Vector3D eye, PoseStack pose, AbsoluteDate date, float fade) {
        var profile = OrbitalRenderer.bodies.get(body.frame().getName());
        if (profile == null || OrbitalRenderer.shader == null || body.radius() <= 0 || !ShaderCompat.allowEffects()) return false;
        if (fade==0 && profile.ring().y==0) return false;
        try {
            var universe = DeepSpaceHandler.getUniverse();
            if (universe == null) return false;
            // Use the same body-fixed coordinates and ephemeris as the actual flight simulation.
            var lightFrame = universe.getFrameByID(body.extras().shadowLightSourceID());
            if (lightFrame.isEmpty()) return false;
            var light = lightFrame.get().getStaticTransformTo(body.orekitFrame(), date).transformPosition(Vector3D.ZERO);
            if (light.getNormSq() < 1e-6) return false;
            var rotation = body.getRotationAtTime(date);
            var inv = DeepSpaceHelper.adapt(rotation).conjugate();
            var localLight = rotation.applyInverseTo(light.normalize());
            var origin = rotation.applyInverseTo(eye).scalarMultiply(1.0 / body.radius());
            if (origin.getNorm() > 4000) return true;
            var shader = OrbitalRenderer.shader;
            shader.safeGetUniform("Origin").set(vector(origin));
            shader.safeGetUniform("Surface").set(fade);
            shader.safeGetUniform("Sun").set(vector(localLight));
            shader.safeGetUniform("Spin").set((float)inv.x,(float)inv.y,(float)inv.z,(float)inv.w);
            shader.safeGetUniform("Box").set(DeepSpaceHelper.isSphereShape() ? 0 : 1);
            shader.safeGetUniform("Belt").set(profile.ring());
            shader.safeGetUniform("BeltColor").set(profile.color());
            shader.safeGetUniform("Halo").set(profile.halo());
            shader.safeGetUniform("Relief").set(profile.relief());
        } catch (LinkageError | RuntimeException ex) {
            if (!warned) LogUtils.getLogger().warn("Afterglow switched to the native planet renderer", ex);
            warned = true;
            return false;
        }
        OrbitalRenderer.draw(pose, 1, 1, profile.texture(), -1);
        return true;
    }

    private static Vector3f vector(Vector3D v) {
        return new Vector3f((float)v.getX(),(float)v.getY(),(float)v.getZ());
    }
}
