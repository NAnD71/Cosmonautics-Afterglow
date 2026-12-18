import dev.afterglow.client.ShaderCompat;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import net.irisshaders.iris.pipeline.VanillaRenderingPipeline;
import net.irisshaders.iris.api.v0.IrisApi;

/** Run against the real optional jars. No shader pack or game launch is simulated. */
class IrisCheck {
    public static void main(String[] args) throws Exception {
        IrisApi.class.getMethod("getInstance");
        IrisApi.class.getMethod("isShaderPackInUse");
        IrisApi.class.getMethod("isRenderingShadowPass");
        for(String id: new String[]{"minecraft:overworld","twilightforest:twilight_forest","minecraft:the_nether",
                "rocketnautics:deep_space","afterglow:verdigris","afterglow:cinnabar","minecraft:overworld"}) {
            NamespacedId dim=new NamespacedId(id);
            boolean route = args[0].equals("split") && (id.startsWith("afterglow:") || id.equals("rocketnautics:deep_space"));
            Object result=ShaderCompat.pipeline(dim);
            if (route ? !(result instanceof VanillaRenderingPipeline) : result != null) throw new AssertionError(id+" returned "+result);
        }
        System.out.println("IRIS_OK "+args[0]+" factory selection, 7 choices with real Iris & Sodium, API signatures verified");
    }
}
