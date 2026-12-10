package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraftforge.fml.ModList;

/** Client-only bridge. Pack selection can change at runtime, even within the same level. */
public final class ShaderPackCompat {
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private ShaderPackCompat() {}

    /** True when native world rendering must leave the shader pack's framebuffers alone. */
    public static boolean active() {
        var api = Hooks.API;
        return api == null ? Hooks.IRIS_LOADER : api.read(api.packInUse(), true);
    }

    public static boolean shadowPass() {
        var api = Hooks.API;
        return api != null && api.read(api.shadowPass(), false);
    }

    /** Ordinary inventory portraits are orthographic, as is the pack's real shadow pass. */
    static boolean worldGeometry() {
        return active() && (shadowPass() || Math.abs(RenderSystem.getProjectionMatrix().m33()) < .001f);
    }

    private static final class Hooks {
        static final boolean IRIS_LOADER = ModList.get().isLoaded("oculus") || ModList.get().isLoaded("iris");
        static final Api API = find();

        private static Api find() {
            for (var name : new String[]{"net.irisshaders.iris.api.v0.IrisApi", "net.coderbot.iris.api.v0.IrisApi"}) {
                try {
                    var type = Class.forName(name, false, ShaderPackCompat.class.getClassLoader());
                    return new Api(type.getMethod("getInstance"), type.getMethod("isShaderPackInUse"),
                            type.getMethod("isRenderingShadowPass"));
                } catch (ClassNotFoundException ignored) {
                    // The normal path on plain Forge/Embeddium; also try the legacy Oculus namespace.
                } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                    warn(error);
                }
            }
            if (IRIS_LOADER) warn(new IllegalStateException("IrisApi is unavailable"));
            return null;
        }
    }

    private record Api(Method instance, Method packInUse, Method shadowPass) {
        boolean read(Method query, boolean fallback) {
            try {
                return (boolean) query.invoke(instance.invoke(null));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                // Never risk writing to an unknown pipeline; do not hide real meshes if shadow detection fails.
                warn(error);
                return fallback;
            }
        }
    }

    private static void warn(Throwable error) {
        if (WARNED.compareAndSet(false, true)) {
            System.getLogger("starcrowndoll").log(System.Logger.Level.WARNING,
                    "Cannot query the Iris/Oculus shader pack; using conservative render compatibility.", error);
        }
    }
}
