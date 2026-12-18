package dev.afterglowprobe;

import java.util.List;
import java.util.Arrays;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/** Read the pinned, unmodified upstream bytecode as data. Never load it into the JVM. */
public final class MixinChecks {
    private static final String CALLBACK = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";

    public static void main(String[] args) throws Exception {
        if (args.length < 3) throw new IllegalArgumentException("Expected extension, upstream and at least one Mixin");
        try (var extension = new ZipFile(args[0]); var upstream = new ZipFile(args[1])) {
            for (int i = 2; i < args.length; ++i) {
                var mixin = read(extension, args[i].replace('.', '/'));
                var header = mixin.invisibleAnnotations.stream()
                        .filter(a -> a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")).findFirst().orElseThrow();
                var targetNames = list(header, "targets");
                if (targetNames.size() != 1) throw new IllegalStateException("Expected one target for " + mixin.name);
                var target = read(upstream, targetNames.getFirst().toString().replace('.', '/'));
                int hooks = 0;
                for (var method : mixin.methods) {
                    if (method.visibleAnnotations == null) continue;
                    for (var annotation : method.visibleAnnotations) {
                        boolean variable = annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/ModifyVariable;");
                        boolean wrap = annotation.desc.endsWith("/WrapOperation;");
                        if (!wrap && !variable && !annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) continue;
                        for (var selector : list(annotation, "method")) {
                            String text = selector.toString();
                            var matches = target.methods.stream().filter(m ->
                                    (m.name + m.desc).equals(text) || m.name.equals(text)).toList();
                            if (matches.size() != 1) throw new IllegalStateException(text + ": no unique target in " + target.name);
                            var original = matches.getFirst();
                            if (variable) validateVariable(method, original, annotation);
                            else if (!wrap) validateCallback(method, original);
                            var atSpec = value(annotation, "at");
                            var points = atSpec instanceof List<?> group ? group : List.of(atSpec);
                            for (var point : points) {
                                var at = (AnnotationNode) point;
                                verifySite(original, at);
                                System.out.println("Mixin verified " + mixin.name + " -> " + target.name + "."
                                        + original.name + original.desc + " @" + value(at, "value"));
                                ++hooks;
                            }
                        }
                    }
                }
                if (hooks == 0) throw new IllegalStateException("Missing injections in " + mixin.name);
            }
        }
    }

    private static ClassNode read(ZipFile file, String className) throws Exception {
        var entry = file.getEntry(className + ".class");
        if (entry == null) throw new IllegalArgumentException("Missing " + className + " in " + file.getName());
        ClassNode result = new ClassNode();
        try (var stream = file.getInputStream(entry)) {
            new ClassReader(stream).accept(result, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
        }
        return result;
    }

    private static Object value(AnnotationNode annotation, String name) {
        for (int i = 0; i < annotation.values.size(); i += 2)
            if (name.equals(annotation.values.get(i))) return annotation.values.get(i + 1);
        throw new IllegalArgumentException("Missing " + name + " on " + annotation.desc);
    }

    private static List<?> list(AnnotationNode annotation, String key) {
        return (List<?>) value(annotation, key);
    }

    private static void verifySite(MethodNode target, AnnotationNode point) {
        if ("HEAD".equals(value(point, "value"))) return;
        if ("TAIL".equals(value(point, "value"))) {
            int expected = Type.getReturnType(target.desc).getOpcode(Opcodes.IRETURN);
            for (var op : target.instructions)
                if (op.getOpcode() == expected) return;
            throw new IllegalStateException("No return opcode in " + target.name);
        }
        if (!"INVOKE".equals(value(point, "value"))) throw new IllegalArgumentException("Unverified injection type");
        String callee = value(point, "target").toString();
        int count = 0;
        for (var op : target.instructions)
            if (op instanceof MethodInsnNode call && callee.equals("L" + call.owner + ";" + call.name + call.desc)) ++count;
        int ordinal = point.values.contains("ordinal") ? (int)value(point, "ordinal") : -1;
        int required = target.name.equals("WarpSubLevels") && callee.contains(";getCenterBlock(") ? 2 : 1;
        if (ordinal < 0 ? count != required : count <= ordinal)
            throw new IllegalStateException("No unique injection site for " + callee + " in " + target.name + ", got " + count);
    }

    private static void validateVariable(MethodNode callback, MethodNode target, AnnotationNode annotation) {
        if (((callback.access ^ target.access) & Opcodes.ACC_STATIC) != 0 || !(boolean) value(annotation, "argsOnly"))
            throw new IllegalStateException("Expected argsOnly and matching static modifier " + callback.name);
        var type = Type.getReturnType(callback.desc);
        int ordinal = (int) value(annotation, "ordinal");
        long count = Arrays.stream(Type.getArgumentTypes(target.desc)).filter(type::equals).count();
        if (!callback.desc.equals(Type.getMethodDescriptor(type, type)) || ordinal < 0 || ordinal >= count)
            throw new IllegalStateException("Invalid ModifyVariable argument " + callback.name + " ordinal " + ordinal);
    }

    private static void validateCallback(MethodNode callback, MethodNode target) {
        if (((callback.access ^ target.access) & Opcodes.ACC_STATIC) != 0)
            throw new IllegalStateException("Callback static modifier mismatch " + callback.name);
        String callbackType = CALLBACK + (Type.getReturnType(target.desc).equals(Type.VOID_TYPE) ? "" : "Returnable");
        var actual = Type.getArgumentTypes(callback.desc);
        var expected = Type.getArgumentTypes(target.desc);
        if (!callback.desc.endsWith("L" + callbackType + ";)V") || actual.length != 1 && actual.length != expected.length + 1)
            throw new IllegalStateException("Callback signature mismatch " + callback.name + callback.desc);
        for (int i = 0; i + 1 < actual.length; i++) {
            if (actual[i].equals(expected[i])) continue;
            if (actual[i].equals(Type.getType(Object.class)) && callback.invisibleParameterAnnotations != null
                    && callback.invisibleParameterAnnotations[i] != null
                    && callback.invisibleParameterAnnotations[i].stream().anyMatch(a -> a.desc.endsWith("/Coerce;"))) continue;
            throw new IllegalStateException("Mismatched callback parameter " + callback.name + "[" + i + "]");
        }
    }
}
