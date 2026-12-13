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
import combatant.client.render.engine.renderer.ui.runtime.render.UiAssetTextureAccess;
import java.util.List;
import java.util.Objects;

/** Resource-backed content material; CPU data only. Parameter words and the validated layout
 * are immutable, so the same instance may safely be retained in a deferred UI command. */
public final class UiShaderMaterialSpec implements UiMaterialSpec.Content {
    public sealed interface Parameter permits Scalar, Color, Toggle {
        Slot slot();
        int defaultWord();
        UiMaterialRegistry.Parameter<UiShaderMaterialSpec, ?> schema(int index);
        int resolve(UiMaterialRegistry.Values values);
    }

    public record Scalar(String name, UiMaterialRegistry.Unit unit, float min, float max, float defaultValue)
            implements Parameter {
        public Scalar {
            new Slot(name, Kind.FLOAT);
            Objects.requireNonNull(unit, "unit");
            if (!Float.isFinite(defaultValue) || !Float.isFinite(min) || !Float.isFinite(max)
                    || min > max || defaultValue < min || defaultValue > max)
                throw new IllegalArgumentException("Invalid shader scalar parameter: " + name);
        }
        public Slot slot() { return new Slot(name, Kind.FLOAT); }
        public int defaultWord() { return Float.floatToRawIntBits(defaultValue); }
        public UiMaterialRegistry.Parameter<UiShaderMaterialSpec, ?> schema(int index) {
            return UiMaterialRegistry.Parameter.writableFloating(name, unit, min, max,
                    value -> Float.intBitsToFloat(value.word(index)));
        }
        public int resolve(UiMaterialRegistry.Values values) { return Float.floatToRawIntBits(values.floating(name)); }
    }

    public record Color(String name, int defaultArgb) implements Parameter {
        public Color { new Slot(name, Kind.ARGB); }
        public Slot slot() { return new Slot(name, Kind.ARGB); }
        public int defaultWord() { return defaultArgb; }
        public UiMaterialRegistry.Parameter<UiShaderMaterialSpec, ?> schema(int index) {
            return UiMaterialRegistry.Parameter.writableValue(name, Integer.class, UiMaterialRegistry.Unit.ARGB,
                    value -> value.word(index));
        }
        public int resolve(UiMaterialRegistry.Values values) { return values.get(name, Integer.class); }
    }

    public record Toggle(String name, boolean defaultValue) implements Parameter {
        public Toggle { new Slot(name, Kind.BOOL); }
        public Slot slot() { return new Slot(name, Kind.BOOL); }
        public int defaultWord() { return defaultValue ? 1 : 0; }
        public UiMaterialRegistry.Parameter<UiShaderMaterialSpec, ?> schema(int index) {
            return UiMaterialRegistry.Parameter.writableValue(name, Boolean.class, UiMaterialRegistry.Unit.VALUE,
                    value -> value.word(index) != 0);
        }
        public int resolve(UiMaterialRegistry.Values values) { return values.get(name, Boolean.class) ? 1 : 0; }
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

    private record ResourceOrigin(UiMaterialRegistry registry, Identifier id) {}

    private record Program(Identifier shader, String signature, List<Identifier> variants, ResourceOrigin origin) {
        static Program create(Identifier shader, String signature, ResourceOrigin origin) {
            var variants = new ArrayList<Identifier>(18);
            for (int gradient = -1; gradient <= 1; gradient++) for (int clip = 0; clip < 3; clip++) {
                variants.add(UiShaderMaterialContract.variantId(shader, signature, clip, false, gradient));
                variants.add(UiShaderMaterialContract.variantId(shader, signature, clip, true, gradient));
            }
            return new Program(shader, signature, List.copyOf(variants), origin);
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
        Objects.requireNonNull(access, "texture access");
        if (!isCurrentDefinition()) return null;
        if (textures.isEmpty()) return this;
        ArrayList<UiMaterialTextureInput> resolved = null;
        for (int i = 0; i < textures.size(); i++) {
            var original = textures.get(i);
            var bound = original.bind(access);
            if (bound == null) return null;
            if (bound != original && resolved == null) resolved = new ArrayList<>(textures);
            if (resolved != null) resolved.set(i, bound);
        }
        // Metadata callbacks may cause a resource generation or provider change.
        if (!isCurrentDefinition()) return null;
        var result = resolved == null ? this : new UiShaderMaterialSpec(program, words, resolved, scene);
        var registry = access.registry();
        for (var input : result.textures) {
            if (input.access() != access || input.registry() != registry) return null;
        }
        return result;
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

    /** A resource-derived value is valid only for the published definition that created it.
     * Derived values share that immutable program identity; a reused shader ID is not authority. */
    public boolean isCurrentDefinition() {
        var origin = program.origin();
        if (origin == null) return true;
        var definition = origin.registry().find(origin.id(), UiShaderMaterialSpec.class);
        return definition != null && definition.defaults().program == program;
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

    /** Creates a normal definition for the existing registry, with generated typed accessors
     * and factory. Resource ABI validation occurs when the current RHI compiles the variant. */
    public static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters) {
        return definition(id, shader, parameters, List.of());
    }

    public static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters, List<Texture> textures) {
        return definition(id, shader, parameters, textures, null);
    }

    public static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters, List<Texture> textures, Scene scene) {
        return definition(id, shader, parameters, textures, scene, null);
    }

    static UiMaterialRegistry.Definition<UiShaderMaterialSpec> resourceDefinition(
            UiMaterialRegistry registry, Identifier id, Identifier shader, List<Parameter> parameters,
            List<Texture> textures, Scene scene) {
        for (var texture : textures) if (texture.defaultInput().isBound())
            throw new IllegalArgumentException("Resource definitions cannot own document bindings");
        return definition(id, shader, parameters, textures, scene,
                new ResourceOrigin(Objects.requireNonNull(registry, "registry"), id));
    }

    private static UiMaterialRegistry.Definition<UiShaderMaterialSpec> definition(
            Identifier id, Identifier shader, List<Parameter> parameters, List<Texture> textures, Scene scene,
            ResourceOrigin origin) {
        UiShaderMaterialContract.requireResource(shader);
        var list = List.copyOf(parameters);
        var inputs = List.copyOf(textures);
        var slots = new ArrayList<Slot>(list.size() + inputs.size());
        for (Parameter parameter : list) slots.add(parameter.slot());
        for (Texture input : inputs) slots.add(input.slot());
        if (scene != null) slots.add(scene.slot());
        var program = Program.create(shader, UiShaderMaterialContract.signature(slots), origin);
        var schema = new ArrayList<UiMaterialRegistry.Parameter<UiShaderMaterialSpec, ?>>(list.size());
        int[] words = new int[list.size()];
        for (int i = 0; i < list.size(); i++) {
            words[i] = list.get(i).defaultWord();
            schema.add(list.get(i).schema(i));
        }
        var defaultInputs = new ArrayList<UiMaterialTextureInput>(inputs.size());
        for (int i = 0; i < inputs.size(); i++) {
            Texture input = inputs.get(i);
            int index = i;
            schema.add(UiMaterialRegistry.Parameter.writableValue(input.name(), UiMaterialTextureInput.class,
                    UiMaterialRegistry.Unit.VALUE, value -> value.textures.get(index)));
            defaultInputs.add(input.defaultInput());
        }
        if (scene != null) schema.add(UiMaterialRegistry.Parameter.value(scene.name(), UiMaterialLightingSpec.Source.class,
                UiMaterialRegistry.Unit.VALUE, UiShaderMaterialSpec::sceneSource));
        var defaults = new UiShaderMaterialSpec(program, new ParameterWords(words), defaultInputs, scene);
        return new UiMaterialRegistry.Definition<>(new UiMaterialRegistry.Key<>(id, UiShaderMaterialSpec.class),
                defaults, schema, value -> value.sampledInputCount() == 0 ? UiMaterialRegistry.Inputs.NONE
                        : new UiMaterialRegistry.Inputs(value.sceneSource(), false, !value.textures.isEmpty()),
                (base, values) -> {
                    int[] resolved = new int[list.size()];
                    for (int i = 0; i < resolved.length; i++) resolved[i] = list.get(i).resolve(values);
                    var resolvedInputs = new ArrayList<UiMaterialTextureInput>(inputs.size());
                    for (Texture input : inputs) resolvedInputs.add(values.get(input.name(), UiMaterialTextureInput.class));
                    var numeric = Arrays.equals(base.words.words, resolved) ? base.words : new ParameterWords(resolved);
                    return new UiShaderMaterialSpec(program, numeric, resolvedInputs, scene);
                });
    }
}
