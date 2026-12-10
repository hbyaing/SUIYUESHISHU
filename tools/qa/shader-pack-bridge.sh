#!/usr/bin/env bash
# Exercises optional Iris discovery and live toggle decisions without booting Minecraft or OpenGL.
set -euo pipefail
repo="$(cd "$(dirname "$0")/../.." && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf -- "$tmp"' EXIT
javac=javac
java=java
if printenv JAVA_HOME >/dev/null; then
    javac="$JAVA_HOME/bin/javac"
    java="$JAVA_HOME/bin/java"
fi

mkdir -p "$tmp/src/dev/starcrown" "$tmp/src/net/minecraftforge/fml" "$tmp/src/com/mojang/blaze3d/systems"
mkdir -p "$tmp/stubs" "$tmp/current" "$tmp/legacy"
cat > "$tmp/src/net/minecraftforge/fml/ModList.java" <<'JAVA'
package net.minecraftforge.fml;
public final class ModList {
    public static ModList get() { return new ModList(); }
    public boolean isLoaded(String mod) { return mod.equals(System.getProperty("fixture.loader")); }
}
JAVA
cat > "$tmp/src/com/mojang/blaze3d/systems/RenderSystem.java" <<'JAVA'
package com.mojang.blaze3d.systems;
public final class RenderSystem {
    public static float m33;
    public record Projection(float m33) {}
    public static Projection getProjectionMatrix() { return new Projection(m33); }
}
JAVA
cat > "$tmp/src/dev/starcrown/ShaderPackCheck.java" <<'JAVA'
package dev.starcrown;

import com.mojang.blaze3d.systems.RenderSystem;

public final class ShaderPackCheck {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("absent")) {
            check(false, false, false);
        } else if (args[0].equals("unknown")) {
            check(true, false, true);
        } else {
            var api = Class.forName(args[0]);
            var state = api.getField("STATE").get(null);
            var active = state.getClass().getField("active");
            var shadow = state.getClass().getField("shadow");
            var broken = state.getClass().getField("broken");

            check(false, false, false);
            active.setBoolean(state, true);
            check(true, false, true);
            RenderSystem.m33 = 1f; // GUI portrait
            check(true, false, false);
            shadow.setBoolean(state, true); // pack shadow pass is also orthographic
            check(true, true, true);
            shadow.setBoolean(state, false);
            active.setBoolean(state, false);
            check(false, false, false);

            broken.setBoolean(state, true); // no raw framebuffer work after a driver error
            check(true, false, false);
            broken.setBoolean(state, false);
            check(false, false, false);
        }
    }

    private static void check(boolean active, boolean shadow, boolean worldGeometry) {
        if (ShaderPackCompat.active() != active || ShaderPackCompat.shadowPass() != shadow
                || ShaderPackCompat.worldGeometry() != worldGeometry) {
            throw new AssertionError("Unexpected shader route: expected " + active + "/" + shadow + "/" + worldGeometry);
        }
    }
}
JAVA
"$javac" --release 17 -d "$tmp/stubs" "$repo/src/main/java/dev/starcrown/ShaderPackCompat.java" \
    "$tmp/src/dev/starcrown/ShaderPackCheck.java" "$tmp/src/net/minecraftforge/fml/ModList.java" \
    "$tmp/src/com/mojang/blaze3d/systems/RenderSystem.java"

cat > "$tmp/src/IrisApi.java" <<'JAVA'
package net.irisshaders.iris.api.v0;

public interface IrisApi {
    State STATE = new State();
    static IrisApi getInstance() { return STATE; }
    boolean isShaderPackInUse();
    boolean isRenderingShadowPass();

    final class State implements IrisApi {
        public boolean active, shadow, broken;
        public boolean isShaderPackInUse() {
            if (broken) throw new IllegalStateException("simulated driver failure");
            return active;
        }
        public boolean isRenderingShadowPass() {
            if (broken) throw new IllegalStateException("simulated driver failure");
            return shadow;
        }
    }
}
JAVA

"$javac" --release 17 -d "$tmp/current" "$tmp/src/IrisApi.java"
sed 's/net\.irisshaders/net.coderbot/' "$tmp/src/IrisApi.java" > "$tmp/IrisApi.java"
"$javac" --release 17 -d "$tmp/legacy" "$tmp/IrisApi.java"

main=dev.starcrown.ShaderPackCheck
"$java" -cp "$tmp/stubs" "$main" absent
"$java" -Dfixture.loader=embeddium -cp "$tmp/stubs" "$main" absent
"$java" -Dfixture.loader=oculus -cp "$tmp/stubs" "$main" unknown
"$java" -Dfixture.loader=oculus -cp "$tmp/stubs:$tmp/current" "$main" net.irisshaders.iris.api.v0.IrisApi
"$java" -Dfixture.loader=oculus -cp "$tmp/stubs:$tmp/legacy" "$main" net.coderbot.iris.api.v0.IrisApi
echo "Shader bridge passed: no loader, Embeddium alone, unknown API, modern/legacy live toggles and failure recovery."
