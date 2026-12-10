package dev.starcrown;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import com.eliotlash.mclib.math.IValue;
import com.eliotlash.mclib.math.functions.classic.ASin;
import com.eliotlash.mclib.math.functions.classic.ATan2;
import software.bernie.geckolib.core.molang.MolangParser;

/**
 * Adapts official GeckoLib 4.4.9's Molang parser to the Bedrock expressions in the
 * original Blockbench clips. This does not replace or preprocess the model or animations.
 */
public final class MingGuLongAnimationCompatibility {
    private MingGuLongAnimationCompatibility() {}

    public static void init() {
        String path = "/assets/starcrowndoll/models/entity/minggulong/native-json-manifest.json";
        try (var input = MingGuLongAnimationCompatibility.class.getResourceAsStream(path)) {
            if (input == null) throw new IllegalStateException("Missing native JSON manifest");
            var manifest = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            var parser = MolangParser.INSTANCE;
            // Official GeckoLib's bundled mclib returns radians for these two functions;
            // the wing shear expressions pass their results to Bedrock degree-based sin/cos.
            parser.functions.put("math.asin", ASinDegrees.class);
            parser.functions.put("math.atan2", ATan2Degrees.class);
            // GeckoLib's compound assignment fails to parse an unknown LHS on the first
            // statement. Seed exactly the names authored in the original animation.
            for (var value : manifest.getAsJsonArray("molang_assignment_variables")) {
                parser.getVariable(value.getAsString());
            }
        } catch (Exception error) {
            throw new IllegalStateException("Cannot initialize native BB animation variables", error);
        }
    }

    public static final class ASinDegrees extends ASin {
        public ASinDegrees(IValue[] args, String name) throws Exception { super(args, name); }
        @Override public double get() { return Math.toDegrees(super.get()); }
    }
    public static final class ATan2Degrees extends ATan2 {
        public ATan2Degrees(IValue[] args, String name) throws Exception { super(args, name); }
        @Override public double get() { return Math.toDegrees(super.get()); }
    }
}
