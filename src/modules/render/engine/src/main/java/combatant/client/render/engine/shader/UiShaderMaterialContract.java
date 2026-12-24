/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import net.minecraft.resources.Identifier;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Resource ABI for pure content shading functions. Shader code is trusted resource-pack code,
 * not a sandbox. The engine owns geometry coverage, clip, output, resource bindings and main. */
public final class UiShaderMaterialContract {
    private static final String MARKER = "__ui_material_";
    private static final Pattern VARIANT = Pattern.compile("(.+)" + MARKER + "([012])_([st])(?:_g([st]))?_([0-9a-f]{64})\\.frag");
    private static final Pattern PARAMETERS = Pattern.compile("(?m)^[ \\t]*//[ \\t]*@ui-material-parameters(?:[ \\t]+([^\\r\\n]*))?[ \\t]*$");
    private static final Pattern COMMENTS = Pattern.compile("/\\*[\\s\\S]*?\\*/|//[^\\r\\n]*");
    private static final Pattern FORBIDDEN = Pattern.compile("(?m)^\\s*#|\\b(?:uniform|buffer|layout|shared|attribute|varying|sampler\\w*|[iu]sampler\\w*|[iu]?image\\w*|atomic_uint|subroutine|discard|main|gl_\\w*)\\b");
    /** Slots below this binding are reserved for batch/clip/paint/response. */
    public static final int FIRST_TEXTURE_SLOT = 10;
    public static int textureBinding(int index) {
        if (index < 0) throw new IllegalArgumentException("Negative material texture index");
        return Math.addExact(FIRST_TEXTURE_SLOT, index);
    }
    private UiShaderMaterialContract() {}

    public enum Kind {
        FLOAT("float", "float", "uiMaterialFloat", 1),
        INT("int", "int", "uiMaterialInt", 1),
        ARGB("argb", "vec4", "uiMaterialColor", 1),
        BOOL("bool", "bool", "uiMaterialBool", 1),
        VEC2("vec2", "vec2", "uiMaterialVec2", 2),
        VEC3("vec3", "vec3", "uiMaterialVec3", 3),
        VEC4("vec4", "vec4", "uiMaterialVec4", 4),
        TEXTURE("texture", "vec4", null, 0),
        SCENE("scene", "vec4", null, 0);
        boolean sampled() { return this == TEXTURE || this == SCENE; }
        private final String token, glsl, reader;
        private final int words;
        Kind(String token, String glsl, String reader, int words) {
            this.token = token; this.glsl = glsl; this.reader = reader; this.words = words;
        }
        static Kind parse(String token) {
            for (Kind kind : values()) if (kind.token.equals(token)) return kind;
            throw new IllegalArgumentException("Unsupported shader material parameter type: " + token);
        }
    }

    public record Slot(String name, Kind kind) {
        public Slot {
            if (name == null || !name.matches("[A-Za-z][A-Za-z0-9_]*"))
                throw new IllegalArgumentException("Invalid shader material parameter name: " + name);
            Objects.requireNonNull(kind, "kind");
        }
    }

    public static String signature(List<Slot> slots) {
        var names = new HashSet<String>();
        var canonical = new StringBuilder("ui-material-v1\n");
        for (Slot slot : slots) {
            if (!names.add(slot.name())) throw new IllegalArgumentException("Duplicate shader material parameter: " + slot.name());
            canonical.append(slot.kind().token).append(' ').append(slot.name()).append('\n');
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    public static void requireResource(Identifier resource) {
        Objects.requireNonNull(resource, "shader material resource");
        String path = resource.getPath();
        if (!path.startsWith("shaders/") || !path.endsWith(".glsl") || path.contains("__"))
            throw new IllegalArgumentException("Expected unspecialized shader material .glsl resource: " + resource);
    }

    public static Identifier variantId(Identifier resource, String signature, int clipMode, boolean storage) {
        return variantId(resource, signature, clipMode, storage, -1);
    }

    /** gradientMode: -1 absent, 0 sampled, 1 storage. Material storage is independent. */
    public static Identifier variantId(Identifier resource, String signature, int clipMode, boolean storage, int gradientMode) {
        requireResource(resource);
        if (gradientMode < -1 || gradientMode > 1) throw new IllegalArgumentException("Invalid gradient mode");
        if (clipMode < 0 || clipMode > 2 || signature == null || !signature.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Invalid shader material variant");
        String path = resource.getPath();
        return resource.withPath(path.substring(0, path.length() - 5) + MARKER + clipMode
                + "_" + (storage ? "s" : "t") + (gradientMode < 0 ? "" : gradientMode == 1 ? "_gs" : "_gt")
                + "_" + signature + ".frag");
    }

    public record Variant(Identifier resource, int clipMode, boolean storage, int gradientMode, String signature) {}

    /** Call on the base ID after removing the existing surface-response suffix. */
    public static Variant variant(Identifier id) {
        String path = id.getPath();
        if (!path.contains(MARKER)) return null;
        var matcher = VARIANT.matcher(path);
        if (!matcher.matches()) throw new IllegalArgumentException("Malformed shader material variant: " + id);
        var resource = id.withPath(matcher.group(1) + ".glsl");
        requireResource(resource);
        return new Variant(resource, Integer.parseInt(matcher.group(2)), matcher.group(3).equals("s"),
                matcher.group(4) == null ? -1 : matcher.group(4).equals("s") ? 1 : 0, matcher.group(5));
    }

    static List<Slot> parseSlots(String source) {
        var matcher = PARAMETERS.matcher(source);
        if (!matcher.find()) throw new IllegalArgumentException("Missing @ui-material-parameters declaration");
        String declaration = matcher.group(1);
        if (matcher.find()) throw new IllegalArgumentException("Duplicate @ui-material-parameters declaration");
        var slots = new ArrayList<Slot>();
        if (declaration != null && !declaration.isBlank()) {
            for (String item : declaration.split(",", -1)) {
                String[] pair = item.strip().split("\\s+");
                if (pair.length != 2) throw new IllegalArgumentException("Invalid shader material parameter: " + item);
                slots.add(new Slot(pair[1], Kind.parse(pair[0])));
            }
        }
        return List.copyOf(slots);
    }

    public static String wrap(Variant variant, String source) {
        var slots = parseSlots(source);
        if (!signature(slots).equals(variant.signature()))
            throw new IllegalArgumentException("Shader material parameter layout mismatch: " + variant.resource());
        // The restricted resource interface intentionally does not allow author-owned
        // preprocessor directives, GPU resources, stage outputs or control of fragment discard.
        if (FORBIDDEN.matcher(COMMENTS.matcher(source).replaceAll(" ")).find())
            throw new IllegalArgumentException("Shader material contains unsupported stage or resource declarations: " + variant.resource());
        var out = new StringBuilder(2048 + source.length());
        out.append(variant.storage() || variant.clipMode() == 1 || variant.gradientMode() == 1 ? "#version 430 core\n" : "#version 420 core\n");
        out.append("#define COMBATANT_SHADER_MATERIAL 1\n#define COMBATANT_CLIP_NATIVE_COORDS 1\n");
        int wordCount = 0;
        for (Slot slot : slots) if (!slot.kind().sampled()) wordCount = Math.addExact(wordCount, slot.kind().words);
        out.append("#define COMBATANT_MATERIAL_PARAMETER_COUNT ").append(wordCount).append('\n');
        if (variant.gradientMode() >= 0) {
            out.append("#define COMBATANT_GRADIENT_TABLE 1\n#define COMBATANT_MATERIAL_COMBINED 1\n");
            if (variant.gradientMode() == 1) out.append("#define COMBATANT_GRADIENT_STORAGE 1\n");
        }
        if (variant.storage()) out.append("#define COMBATANT_MATERIAL_STORAGE 1\n");
        if (variant.clipMode() == 1) out.append("#define COMBATANT_READ_TABLE_SSBO 1\n");
        include(out, variant.clipMode() == 0 ? "ui/native/clip_batch.glsl" : "ui/native/clip_geometry_fragment.glsl");
        include(out, "ui/includes/ui_logical_coords.glsl");
        include(out, "ui/includes/ui_shader_material_table.glsl");
        int word = 0, texture = 0;
        for (Slot slot : slots) {
            if (slot.kind().sampled()) {
                int binding = textureBinding(texture);
                String sampler = "uiMaterialTexture" + texture++;
                out.append("layout(binding = ").append(binding).append(") uniform sampler2D ").append(sampler).append(";\n");
                if (slot.kind() == Kind.SCENE) {
                    // Full-size native attachment coordinates. Offset is in framebuffer pixels,
                    // positive down on both backends; source and destination have matching extents.
                    out.append("vec4 uiSample_").append(slot.name()).append("(vec2 offsetPx) {\n")
                            .append("#ifdef VULKAN\n#else\n    offsetPx.y = -offsetPx.y;\n#endif\n")
                            .append("    vec2 uv = (gl_FragCoord.xy + offsetPx) / vec2(textureSize(")
                            .append(sampler).append(", 0));\n    return texture(").append(sampler).append(", clamp(uv, 0.0, 1.0));\n}\n");
                } else {
                    out.append("vec4 uiSample_").append(slot.name()).append("(vec2 uv) { return texture(")
                            .append(sampler).append(", uv); }\n");
                }
            } else {
                out.append(slot.kind().glsl).append(" uiParam_").append(slot.name()).append("() { return ")
                        .append(slot.kind().reader).append('(').append(word).append("); }\n");
                word += slot.kind().words;
            }
        }
        out.append('\n').append(source).append('\n');
        include(out, "ui/primitives/ui_primitive_body.glsl");
        return out.toString();
    }

    private static void include(StringBuilder out, String path) {
        out.append("#include <combatant:shaders/").append(path).append(">\n");
    }
}
