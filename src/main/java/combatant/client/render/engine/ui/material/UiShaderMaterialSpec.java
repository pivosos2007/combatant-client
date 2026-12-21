/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.ui.material;

import combatant.client.render.engine.shader.UiShaderMaterialContract;
import combatant.client.render.engine.shader.UiShaderMaterialContract.Kind;
import combatant.client.render.engine.shader.UiShaderMaterialContract.Slot;
import net.minecraft.resources.Identifier;
import java.util.ArrayList;
import java.util.Arrays;
import combatant.client.render.engine.renderer.ui.runtime.asset.UiAssetRegistry;
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import java.util.List;
import java.util.Objects;

/** Code-defined shader content material; CPU data only. Parameter words and the validated layout
 * are immutable, so the same instance may safely be retained in a deferred UI command. */
public final class UiShaderMaterialSpec implements UiMaterialSpec.Content {
    public sealed interface Parameter permits Scalar, Int, Color, Toggle, Vector2, Vector3, Vector4 {
        Slot slot();
        int words();
        void writeDefault(int[] words, int offset);
        UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset);
        void resolve(UiMaterialContract.Values values, int[] words, int offset);
    }

    public record Scalar(String name, UiMaterialContract.Unit unit, float min, float max, float defaultValue)
            implements Parameter {
        public Scalar {
            new Slot(name, Kind.FLOAT);
            Objects.requireNonNull(unit, "unit");
            if (!Float.isFinite(defaultValue) || !Float.isFinite(min) || !Float.isFinite(max)
                    || min > max || defaultValue < min || defaultValue > max)
                throw new IllegalArgumentException("Invalid shader scalar parameter: " + name);
        }
        public Slot slot() { return new Slot(name, Kind.FLOAT); }
        public int words() { return 1; }
        public void writeDefault(int[] words, int offset) { words[offset] = Float.floatToRawIntBits(defaultValue); }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableFloating(name, unit, min, max,
                    value -> Float.intBitsToFloat(value.word(offset)));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            words[offset] = Float.floatToRawIntBits(values.floating(name));
        }
    }

    public record Int(String name, UiMaterialContract.Unit unit, int min, int max, int defaultValue)
            implements Parameter {
        public Int {
            new Slot(name, Kind.INT);
            Objects.requireNonNull(unit, "unit");
            if (min > max || defaultValue < min || defaultValue > max)
                throw new IllegalArgumentException("Invalid shader integer parameter: " + name);
        }
        public Slot slot() { return new Slot(name, Kind.INT); }
        public int words() { return 1; }
        public void writeDefault(int[] words, int offset) { words[offset] = defaultValue; }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableInt(name, unit, min, max, value -> value.word(offset));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            words[offset] = values.integer(name);
        }
    }

    public record Color(String name, int defaultArgb) implements Parameter {
        public Color { new Slot(name, Kind.ARGB); }
        public Slot slot() { return new Slot(name, Kind.ARGB); }
        public int words() { return 1; }
        public void writeDefault(int[] words, int offset) { words[offset] = defaultArgb; }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableValue(name, Integer.class, UiMaterialContract.Unit.ARGB,
                    value -> value.word(offset));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            words[offset] = values.get(name, Integer.class);
        }
    }

    public record Toggle(String name, boolean defaultValue) implements Parameter {
        public Toggle { new Slot(name, Kind.BOOL); }
        public Slot slot() { return new Slot(name, Kind.BOOL); }
        public int words() { return 1; }
        public void writeDefault(int[] words, int offset) { words[offset] = defaultValue ? 1 : 0; }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableValue(name, Boolean.class, UiMaterialContract.Unit.VALUE,
                    value -> value.word(offset) != 0);
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            words[offset] = values.get(name, Boolean.class) ? 1 : 0;
        }
    }

    private static void requireComponents(float min, float max, String name, float... components) {
        if (!Float.isFinite(min) || !Float.isFinite(max) || min > max)
            throw new IllegalArgumentException("Invalid shader vector parameter range: " + name);
        for (float component : components) {
            if (!Float.isFinite(component) || component < min || component > max)
                throw new IllegalArgumentException("Invalid shader vector parameter default: " + name);
        }
    }

    public record Vector2(String name, UiMaterialContract.Unit unit, float min, float max,
                          UiMaterialContract.Vector2 defaultValue) implements Parameter {
        public Vector2 {
            new Slot(name, Kind.VEC2);
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(defaultValue, "defaultValue");
            requireComponents(min, max, name, defaultValue.x(), defaultValue.y());
        }
        public Slot slot() { return new Slot(name, Kind.VEC2); }
        public int words() { return 2; }
        public void writeDefault(int[] words, int offset) {
            words[offset] = Float.floatToRawIntBits(defaultValue.x());
            words[offset + 1] = Float.floatToRawIntBits(defaultValue.y());
        }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableVector2(name, unit, min, max,
                    value -> new UiMaterialContract.Vector2(Float.intBitsToFloat(value.word(offset)),
                            Float.intBitsToFloat(value.word(offset + 1))));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            var value = values.vector2(name);
            words[offset] = Float.floatToRawIntBits(value.x());
            words[offset + 1] = Float.floatToRawIntBits(value.y());
        }
    }

    public record Vector3(String name, UiMaterialContract.Unit unit, float min, float max,
                          UiMaterialContract.Vector3 defaultValue) implements Parameter {
        public Vector3 {
            new Slot(name, Kind.VEC3);
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(defaultValue, "defaultValue");
            requireComponents(min, max, name, defaultValue.x(), defaultValue.y(), defaultValue.z());
        }
        public Slot slot() { return new Slot(name, Kind.VEC3); }
        public int words() { return 3; }
        public void writeDefault(int[] words, int offset) {
            words[offset] = Float.floatToRawIntBits(defaultValue.x());
            words[offset + 1] = Float.floatToRawIntBits(defaultValue.y());
            words[offset + 2] = Float.floatToRawIntBits(defaultValue.z());
        }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableVector3(name, unit, min, max,
                    value -> new UiMaterialContract.Vector3(Float.intBitsToFloat(value.word(offset)),
                            Float.intBitsToFloat(value.word(offset + 1)),
                            Float.intBitsToFloat(value.word(offset + 2))));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            var value = values.vector3(name);
            words[offset] = Float.floatToRawIntBits(value.x());
            words[offset + 1] = Float.floatToRawIntBits(value.y());
            words[offset + 2] = Float.floatToRawIntBits(value.z());
        }
    }

    public record Vector4(String name, UiMaterialContract.Unit unit, float min, float max,
                          UiMaterialContract.Vector4 defaultValue) implements Parameter {
        public Vector4 {
            new Slot(name, Kind.VEC4);
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(defaultValue, "defaultValue");
            requireComponents(min, max, name, defaultValue.x(), defaultValue.y(), defaultValue.z(), defaultValue.w());
        }
        public Slot slot() { return new Slot(name, Kind.VEC4); }
        public int words() { return 4; }
        public void writeDefault(int[] words, int offset) {
            words[offset] = Float.floatToRawIntBits(defaultValue.x());
            words[offset + 1] = Float.floatToRawIntBits(defaultValue.y());
            words[offset + 2] = Float.floatToRawIntBits(defaultValue.z());
            words[offset + 3] = Float.floatToRawIntBits(defaultValue.w());
        }
        public UiMaterialContract.Parameter<UiShaderMaterialSpec, ?> schema(int offset) {
            return UiMaterialContract.Parameter.writableVector4(name, unit, min, max,
                    value -> new UiMaterialContract.Vector4(Float.intBitsToFloat(value.word(offset)),
                            Float.intBitsToFloat(value.word(offset + 1)),
                            Float.intBitsToFloat(value.word(offset + 2)),
                            Float.intBitsToFloat(value.word(offset + 3))));
        }
        public void resolve(UiMaterialContract.Values values, int[] words, int offset) {
            var value = values.vector4(name);
            words[offset] = Float.floatToRawIntBits(value.x());
            words[offset + 1] = Float.floatToRawIntBits(value.y());
            words[offset + 2] = Float.floatToRawIntBits(value.z());
            words[offset + 3] = Float.floatToRawIntBits(value.w());
        }
    }

    /** Named sampled input; schema order determines its generated accessor and binding. */
    public record Texture(String name, UiMaterialTextureInput defaultInput) {
        public Texture {
            new Slot(name, Kind.TEXTURE);
            Objects.requireNonNull(defaultInput, "default texture input");
        }
        Slot slot() { return new Slot(name, Kind.TEXTURE); }
    }

    /** One ordered scene input. The source is definition metadata, not a mutable GPU binding. */
    public record Scene(String name, UiMaterialLightingSpec.Source source) {
        public Scene {
            new Slot(name, Kind.SCENE);
            if (source == null || source == UiMaterialLightingSpec.Source.NONE)
                throw new IllegalArgumentException("Scene input requires an explicit capture source");
        }
        Slot slot() { return new Slot(name, Kind.SCENE); }
    }

    private record Program(Identifier shader, String signature, List<Identifier> variants) {
        static Program create(Identifier shader, String signature) {
            var variants = new ArrayList<Identifier>(18);
            for (int gradient = -1; gradient <= 1; gradient++) for (int clip = 0; clip < 3; clip++) {
                variants.add(UiShaderMaterialContract.variantId(shader, signature, clip, false, gradient));
                variants.add(UiShaderMaterialContract.variantId(shader, signature, clip, true, gradient));
            }
            return new Program(shader, signature, List.copyOf(variants));
        }
    }
    /** Immutable numeric payload shared by document bindings; also the table arena identity. */
    public static final class ParameterWords {
        private final int[] words;
        private ParameterWords(int[] ownedWords) { words = ownedWords; }
        public int count() { return words.length; }
        public int word(int index) { return words[index]; }
    }

    private final Program program;
    private final ParameterWords words;
    private final List<UiMaterialTextureInput> textures;
    private final Scene scene;
    private final boolean texturesBound;

    private UiShaderMaterialSpec(Program program, ParameterWords words, List<UiMaterialTextureInput> textures, Scene scene) {
        this.program = program;
        this.words = words;
        this.textures = List.copyOf(textures);
        this.scene = scene;
        boolean bound = true;
        for (var input : this.textures) bound &= input.isBound();
        this.texturesBound = bound;
    }

    public boolean texturesBound() { return texturesBound; }

    /** Resolve all named texture requests at the document recording boundary. Returns null if
     * any input is unavailable or belongs to another document. No partial instance or GPU lease
     * escapes. Retain the original deferred spec for the next presentation, not this snapshot. */
    public UiShaderMaterialSpec bindTextures(UiAssetTextureAccess access) {
        return bindTextures(access, null);
    }

    /**
     * Binds each deferred texture to the exact scoped registration admitted by the document
     * owner, in the shader's texture slot order. No replacement provider is resolved when
     * a registration has changed. Readiness and content revisions still resolve per recording;
     * this acquires no GPU lease. A null registration list retains ordinary binding.
     *
     * @param access native document texture access
     * @param registrations exact borrowed registrations in texture order, or null
     * @return bound CPU material or null on rejection, without a partial result
     * @throws IllegalArgumentException for a registration count mismatch
     */
    public UiShaderMaterialSpec bindTextures(UiAssetTextureAccess access,
                                             List<UiAssetRegistry.Registration> registrations) {
        Objects.requireNonNull(access, "texture access");
        if (registrations != null && registrations.size() != textures.size())
            throw new IllegalArgumentException("Material texture registration count mismatch");
        if (textures.isEmpty()) return this;
        var registry = Objects.requireNonNull(access.registry(), "texture registry");
        // Reject foreign bound inputs before invoking any deferred metadata provider.
        for (var input : textures) {
            if (input.isBound() && (registrations != null || input.access() != access || input.registry() != registry)) return null;
        }
        if (texturesBound) return access.registry() == registry ? this : null;

        ArrayList<UiMaterialTextureInput> resolved = null;
        for (int i = 0; i < textures.size(); i++) {
            var original = textures.get(i);
            var registration = registrations == null ? null : Objects.requireNonNull(registrations.get(i), "registration");
            var bound = original.bind(access, registry, registration);
            if (bound == null) return null;
            if (bound != original && resolved == null) resolved = new ArrayList<>(textures);
            if (resolved != null) resolved.set(i, bound);
        }
        if (access.registry() != registry) return null;
        return resolved == null ? this : new UiShaderMaterialSpec(program, words, resolved, scene);
    }

    /** Only identical immutable numeric data and document request/version bindings may merge. */
    public static boolean sameBatchBinding(UiShaderMaterialSpec first, UiShaderMaterialSpec second) {
        if (first == second) return true;
        if (first == null || second == null || first.program != second.program || first.words != second.words
                || !first.texturesBound || !second.texturesBound || first.textures.size() != second.textures.size()) return false;
        for (int i = 0; i < first.textures.size(); i++) {
            if (!first.textures.get(i).sameBinding(second.textures.get(i))) return false;
        }
        return true;
    }

    public List<UiMaterialTextureInput> textures() { return textures; }
    public Scene scene() { return scene; }
    public int sampledInputCount() { return textures.size() + (scene == null ? 0 : 1); }
    public UiMaterialLightingSpec.Source sceneSource() {
        return scene == null ? UiMaterialLightingSpec.Source.NONE : scene.source();
    }

    public Identifier shader() { return program.shader(); }
    public String signature() { return program.signature(); }
    public ParameterWords parameterWords() { return words; }
    public int wordCount() { return words.count(); }
    public int word(int index) { return words.word(index); }
    public Identifier fragmentVariant(int clipMode, boolean storage) {
        return fragmentVariant(clipMode, storage, -1);
    }

    public Identifier fragmentVariant(int clipMode, boolean storage, int gradientMode) {
        if (clipMode < 0 || clipMode > 2 || gradientMode < -1 || gradientMode > 1)
            throw new IllegalArgumentException("Invalid material transport mode");
        return program.variants().get((gradientMode + 1) * 6 + clipMode * 2 + (storage ? 1 : 0));
    }

    /** Creates a code-owned definition with generated typed accessors
     * and factory. Resource ABI validation occurs when the current RHI compiles the variant. */
    public static UiMaterialContract.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters) {
        return definition(id, shader, parameters, List.of());
    }

    public static UiMaterialContract.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters, List<Texture> textures) {
        return definition(id, shader, parameters, textures, null);
    }

    public static UiMaterialContract.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters, List<Texture> textures, Scene scene) {
        UiShaderMaterialContract.requireResource(shader);
        var list = List.copyOf(parameters);
        var inputs = List.copyOf(textures);
        var slots = new ArrayList<Slot>(list.size() + inputs.size());
        for (Parameter parameter : list) slots.add(parameter.slot());
        for (Texture input : inputs) slots.add(input.slot());
        if (scene != null) slots.add(scene.slot());
        var program = Program.create(shader, UiShaderMaterialContract.signature(slots));
        var schema = new ArrayList<UiMaterialContract.Parameter<UiShaderMaterialSpec, ?>>(list.size());
        int parameterWords = 0;
        for (Parameter parameter : list) parameterWords = Math.addExact(parameterWords, parameter.words());
        final int totalWords = parameterWords;
        int[] words = new int[totalWords];
        int offset = 0;
        for (Parameter parameter : list) {
            parameter.writeDefault(words, offset);
            schema.add(parameter.schema(offset));
            offset += parameter.words();
        }
        var defaultInputs = new ArrayList<UiMaterialTextureInput>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            Texture input = inputs.get(i);
            int index = i;
            schema.add(UiMaterialContract.Parameter.writableValue(input.name(), UiMaterialTextureInput.class,
                    UiMaterialContract.Unit.VALUE, value -> value.textures.get(index)));
            defaultInputs.add(input.defaultInput());
        }
        if (scene != null) schema.add(UiMaterialContract.Parameter.value(scene.name(), UiMaterialLightingSpec.Source.class,
                UiMaterialContract.Unit.VALUE, UiShaderMaterialSpec::sceneSource));
        var defaults = new UiShaderMaterialSpec(program, new ParameterWords(words), defaultInputs, scene);
        return new UiMaterialContract.Definition<>(new UiMaterialContract.Key<>(id, UiShaderMaterialSpec.class),
                defaults, schema, value -> value.sampledInputCount() == 0 ? UiMaterialContract.Inputs.NONE
                        : new UiMaterialContract.Inputs(value.sceneSource(), false, !value.textures.isEmpty()),
                (base, values) -> {
                    int[] resolved = new int[totalWords];
                    int word = 0;
                    for (Parameter parameter : list) {
                        parameter.resolve(values, resolved, word);
                        word += parameter.words();
                    }
                    var resolvedInputs = new ArrayList<UiMaterialTextureInput>(inputs.size());
                    for (Texture input : inputs) resolvedInputs.add(values.get(input.name(), UiMaterialTextureInput.class));
                    var numeric = Arrays.equals(base.words.words, resolved) ? base.words : new ParameterWords(resolved);
                    return new UiShaderMaterialSpec(program, numeric, resolvedInputs, scene);
                });
    }
}
