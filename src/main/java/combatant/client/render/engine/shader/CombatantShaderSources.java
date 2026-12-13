/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.shader;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.IdentifierException;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FileUtil;
import org.apache.commons.io.IOUtils;
import combatant.client.util.logging.DebugLog;
import java.io.Reader;
import java.io.IOException;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps Combatant's RenderPipeline shader source names stable while still feeding Mojang's
 * shader reload/compilation cache with already-preprocessed GLSL source.
 */
public enum CombatantShaderSources {
    ;
    public static final String COMBATANT_NAMESPACE = "combatant";
    public static final String SHADER_PREFIX = "shaders/";
    public static final String VERT_EXTENSION = ".vert";
    public static final String FRAG_EXTENSION = ".frag";
    public static final String COMPUTE_EXTENSION = ".comp";
    public static final String TESS_CONTROL_EXTENSION = ".tesc";
    public static final String TESS_EVALUATION_EXTENSION = ".tese";
    public static final String GEOMETRY_EXTENSION = ".geom";
    public static final String ANALYTIC_CLIP_SUFFIX = "__analytic_clip";
    public static final String UI_UNDERLAY_SUFFIX = "__ui_underlay";
    private static final String ANALYTIC_CLIP_DEFINE = "#define COMBATANT_ANALYTIC_CLIP 1\n";
    private static final String UI_UNDERLAY_DEFINE = "#define COMBATANT_UI_UNDERLAY 1\n";
    private static final Pattern INCLUDE_DIRECTIVE = Pattern.compile("(?m)^[ \t]*#include[ \t]+([\"<])([^\"<>\r\n]+)[\">][ \t]*(?:\r?\n|$)");

    public static boolean isCombatantExtendedSource(Identifier id) {
        return COMBATANT_NAMESPACE.equals(id.getNamespace()) && isExtendedSourcePath(id.getPath());
    }

    public static boolean isShaderSourceOrInclude(Identifier id) {
        String path = id.getPath();
        return ShaderType.byLocation(id) != null
                || path.endsWith(".glsl")
                || path.endsWith(VERT_EXTENSION)
                || path.endsWith(FRAG_EXTENSION)
                || path.endsWith(COMPUTE_EXTENSION)
                || path.endsWith(TESS_CONTROL_EXTENSION)
                || path.endsWith(TESS_EVALUATION_EXTENSION)
                || path.endsWith(GEOMETRY_EXTENSION);
    }

    public static ShaderType typeByLocation(Identifier id) {
        ShaderType vanilla = ShaderType.byLocation(id);
        if (vanilla != null) return vanilla;

        String path = id.getPath();
        if (path.endsWith(VERT_EXTENSION)) return ShaderType.VERTEX;
        if (path.endsWith(FRAG_EXTENSION)) return ShaderType.FRAGMENT;
        return null;
    }

    public static Identifier canonicalShaderId(Identifier resourceId) {
        String path = resourceId.getPath();
        if (path.startsWith(SHADER_PREFIX)) {
            path = path.substring(SHADER_PREFIX.length());
        }
        if (path.endsWith(VERT_EXTENSION) || path.endsWith(FRAG_EXTENSION)) {
            path = path.substring(0, path.length() - 5);
        } else if (path.endsWith(".vsh") || path.endsWith(".fsh")) {
            path = path.substring(0, path.length() - 4);
        }
        return resourceId.withPath(path);
    }

    /** Deterministic, single-axis shader permutation used by analytic UI clip pipelines. */
    public static Identifier analyticClipVariantId(Identifier baseId) {
        String path = baseId.getPath();
        int extension = shaderExtensionStart(path);
        return baseId.withPath(extension >= 0
                ? path.substring(0, extension) + ANALYTIC_CLIP_SUFFIX + path.substring(extension)
                : path + ANALYTIC_CLIP_SUFFIX);
    }

    public static boolean isAnalyticClipVariant(Identifier id) {
        return id != null && id.getPath().contains(ANALYTIC_CLIP_SUFFIX);
    }

    public static Identifier analyticClipBaseId(Identifier variantId) {
        if (!isAnalyticClipVariant(variantId)) return variantId;
        return variantId.withPath(variantId.getPath().replace(ANALYTIC_CLIP_SUFFIX, ""));
    }

    /** Independent shader axis used only by glass draws that consume accumulated UI. */
    public static Identifier uiUnderlayVariantId(Identifier baseId) {
        String path = baseId.getPath();
        int extension = shaderExtensionStart(path);
        return baseId.withPath(extension >= 0
                ? path.substring(0, extension) + UI_UNDERLAY_SUFFIX + path.substring(extension)
                : path + UI_UNDERLAY_SUFFIX);
    }

    public static boolean isUiUnderlayVariant(Identifier id) {
        return id != null && id.getPath().contains(UI_UNDERLAY_SUFFIX);
    }

    public static Identifier uiUnderlayBaseId(Identifier variantId) {
        if (!isUiUnderlayVariant(variantId)) return variantId;
        return variantId.withPath(variantId.getPath().replace(UI_UNDERLAY_SUFFIX, ""));
    }

    private static final String NATIVE_CLIP_STORAGE = "__native_clip_storage";
    private static final String NATIVE_CLIP_SAMPLED = "__native_clip_sampled";

    /** Native clip entry point for shaders declaring the shared native binding contract. */
    public static Identifier nativeClipVariantId(Identifier base, boolean storage) {
        String path = base.getPath();
        int extension = shaderExtensionStart(path);
        String suffix = storage ? NATIVE_CLIP_STORAGE : NATIVE_CLIP_SAMPLED;
        if (nativeClipBaseId(base) != base || extension < 0)
            throw new IllegalArgumentException("Expected an unspecialized shader with an extension");
        return base.withPath(path.substring(0, extension) + suffix + path.substring(extension));
    }

    private static Identifier nativeClipBaseId(Identifier id) {
        String path = id.getPath();
        String base = path.replace(NATIVE_CLIP_STORAGE, "").replace(NATIVE_CLIP_SAMPLED, "");
        return path.equals(base) ? id : id.withPath(base);
    }

    /** Explicit single-color output contract for the independent surface-response permutation. */
    public enum SurfaceOutput {
        COLOR("color", "__surface_effect_color"),
        FRAG_COLOR("fragColor", "__surface_effect_frag_color"),
        PREMULTIPLIED_COLOR("color", "__surface_effect_premultiplied_color"),
        ALPHA_ADDITIVE_FRAG_COLOR("fragColor", "__surface_effect_alpha_additive_frag_color");

        public boolean premultiplied() { return this == PREMULTIPLIED_COLOR; }

        private final String variable;
        private final String suffix;
        SurfaceOutput(String variable, String suffix) {
            this.variable = variable;
            this.suffix = suffix;
        }
    }

    private static final Identifier SURFACE_EFFECT_INCLUDE = Identifier.fromNamespaceAndPath(
            "combatant", "shaders/ui/includes/ui_surface_effect.glsl");

    public static Identifier surfaceEffectVariantId(Identifier base, SurfaceOutput output) {
        String path = base.getPath();
        int extension = shaderExtensionStart(path);
        if (surfaceOutput(base) != null) throw new IllegalArgumentException("Already specialized surface shader");
        return base.withPath(extension >= 0
                ? path.substring(0, extension) + output.suffix + path.substring(extension)
                : path + output.suffix);
    }

    private static final String SURFACE_STORAGE_SUFFIX = "__response_storage";

    /** Native response storage is independent of the clip table transport. */
    public static Identifier nativeStorageSurfaceEffectVariantId(Identifier base, SurfaceOutput output) {
        Identifier variant = surfaceEffectVariantId(base, output);
        String path = variant.getPath();
        int extension = shaderExtensionStart(path);
        if (extension < 0 || path.contains(SURFACE_STORAGE_SUFFIX))
            throw new IllegalArgumentException("Expected an unspecialized native fragment stage");
        return variant.withPath(path.substring(0, extension) + SURFACE_STORAGE_SUFFIX + path.substring(extension));
    }

    private static SurfaceOutput surfaceOutput(Identifier id) {
        for (SurfaceOutput output : SurfaceOutput.values()) {
            if (id.getPath().contains(output.suffix)) return output;
        }
        return null;
    }

    private static Identifier surfaceEffectBaseId(Identifier id) {
        SurfaceOutput output = surfaceOutput(id);
        return output == null ? id : id.withPath(id.getPath().replace(output.suffix, "")
                .replace(SURFACE_STORAGE_SUFFIX, ""));
    }

    public static Identifier extendedResourceId(Identifier id, ShaderType type) {
        String path = id.getPath();
        if (!path.startsWith(SHADER_PREFIX)) {
            path = SHADER_PREFIX + path;
        }
        if (!path.endsWith(VERT_EXTENSION) && !path.endsWith(FRAG_EXTENSION)
                && !path.endsWith(".vsh") && !path.endsWith(".fsh")) {
            path += type == ShaderType.VERTEX ? VERT_EXTENSION : FRAG_EXTENSION;
        }
        return id.withPath(path);
    }

    public static Identifier vanillaResourceId(Identifier id, ShaderType type) {
        String path = id.getPath();
        if (!path.startsWith(SHADER_PREFIX)) {
            path = SHADER_PREFIX + path;
        }
        if (!path.endsWith(VERT_EXTENSION) && !path.endsWith(FRAG_EXTENSION)
                && !path.endsWith(".vsh") && !path.endsWith(".fsh")) {
            path += type == ShaderType.VERTEX ? ".vsh" : ".fsh";
        }
        return id.withPath(path);
    }

    /**
     * Loads native compute/tessellation/geometry stages through Combatant's include resolver.
     * These stages remain outside ShaderManager: RenderPearl handles only vertex/fragment stages.
     */
    public static String loadNativeStage(ResourceManager resourceManager, Identifier id, String extension) {
        if (resourceManager == null) throw new IllegalArgumentException("resourceManager");
        if (id == null) throw new IllegalArgumentException("id");
        if (!isNativeStageExtension(extension)) throw new IllegalArgumentException("Unsupported native shader extension: " + extension);

        Identifier resourceId = nativeStageResourceId(id, extension);
        Resource resource = resourceManager.getResource(resourceId)
                .orElseThrow(() -> new IllegalStateException("Missing native shader resource: " + resourceId));
        return load(resourceManager, resourceId, resource);
    }

    public static Identifier nativeStageResourceId(Identifier id, String extension) {
        String path = id.getPath();
        if (!path.startsWith(SHADER_PREFIX)) path = SHADER_PREFIX + path;
        if (!path.endsWith(extension)) path += extension;
        return id.withPath(path);
    }

    private static boolean isNativeStageExtension(String extension) {
        return COMPUTE_EXTENSION.equals(extension)
                || TESS_CONTROL_EXTENSION.equals(extension)
                || TESS_EVALUATION_EXTENSION.equals(extension)
                || GEOMETRY_EXTENSION.equals(extension);
    }

    public static String load(ResourceManager resourceManager, Identifier id) {
        if (UiShaderMaterialContract.variant(surfaceEffectBaseId(id)) != null)
            return load(resourceManager, id, ShaderType.FRAGMENT);
        Optional<Resource> resource = resourceManager.getResource(id);
        if (resource.isPresent()) {
            return load(resourceManager, id, resource.get());
        }

        ShaderType inferred = typeByLocation(id);
        if (inferred != null) {
            return load(resourceManager, id, inferred);
        }

        throw new IllegalStateException("Missing shader resource: " + id);
    }

    public static String load(ResourceManager resourceManager, Identifier id, ShaderType type) {
        boolean analyticClip = isAnalyticClipVariant(id);
        boolean uiUnderlay = isUiUnderlayVariant(id);
        Identifier sourceId = nativeClipBaseId(surfaceEffectBaseId(uiUnderlayBaseId(analyticClipBaseId(id))));
        var material = UiShaderMaterialContract.variant(sourceId);
        if (material != null) {
            if (type != ShaderType.FRAGMENT || analyticClip || uiUnderlay)
                throw new IllegalArgumentException("Invalid shader material stage: " + id);
            Resource resource = resourceManager.getResource(material.resource())
                    .orElseThrow(() -> new IllegalStateException("Missing shader material resource: " + material.resource()));
            return load(resourceManager, id, material.resource(), resource, false, false);
        }
        Optional<Resource> direct = resourceManager.getResource(sourceId);
        if (direct.isPresent()) {
            return load(resourceManager, id, sourceId, direct.get(), analyticClip, uiUnderlay);
        }

        Identifier extendedId = extendedResourceId(sourceId, type);
        Optional<Resource> extended = resourceManager.getResource(extendedId);
        if (extended.isPresent()) {
            return load(resourceManager, id, extendedId, extended.get(), analyticClip, uiUnderlay);
        }

        Identifier vanillaId = vanillaResourceId(sourceId, type);
        Optional<Resource> vanilla = resourceManager.getResource(vanillaId);
        if (vanilla.isPresent()) {
            return load(resourceManager, id, vanillaId, vanilla.get(), analyticClip, uiUnderlay);
        }

        throw new IllegalStateException("Missing shader resource: " + id + " (also tried " + extendedId + " and " + vanillaId + ")");
    }

    public static String load(ResourceManager resourceManager, Identifier id, Resource resource) {
        return load(resourceManager, id, id, resource, false, false);
    }

    private static String load(ResourceManager resourceManager, Identifier requestedId, Identifier sourceId,
                               Resource resource, boolean analyticClip, boolean uiUnderlay) {
        try (Reader reader = resource.openAsReader()) {
            String raw = IOUtils.toString(reader);
            var material = UiShaderMaterialContract.variant(surfaceEffectBaseId(requestedId));
            if (material != null) raw = UiShaderMaterialContract.wrap(material, raw);
            if (sourceId.getPath().endsWith("common/geometry/asset_compat_instanced.vert")) {
                var device = com.mojang.blaze3d.systems.RenderSystem.tryGetDevice();
                if (device != null && device.getDeviceInfo().backendName() != null
                        && device.getDeviceInfo().backendName().toLowerCase(java.util.Locale.ROOT).contains("vulkan")) {
                    raw = ensureVulkanMacro(raw);
                }
            }
            boolean nativeStorage = requestedId.getPath().contains(NATIVE_CLIP_STORAGE);
            boolean nativeSampled = requestedId.getPath().contains(NATIVE_CLIP_SAMPLED);
            if (nativeStorage || nativeSampled) {
                if (nativeStorage && nativeSampled || analyticClip || uiUnderlay
                        || (surfaceOutput(requestedId) != null && surfaceOutput(requestedId) != SurfaceOutput.COLOR)
                        || !raw.startsWith("#version 330 core")
                        || !raw.contains("ui_glass_text_bindings.glsl")) {
                    throw new IllegalArgumentException("Unsupported native clip permutation: " + requestedId);
                }
                raw = raw.replaceFirst("#version 330 core", nativeStorage ? "#version 430 core" : "#version 420 core");
                raw = injectDefineAfterVersion(raw, "#define COMBATANT_GLASS_TEXT_NATIVE 1\n"
                        + (nativeStorage ? "#define COMBATANT_READ_TABLE_SSBO 1\n" : ""));
            }
            if (analyticClip) raw = injectDefineAfterVersion(raw, ANALYTIC_CLIP_DEFINE);
            if (uiUnderlay) raw = injectDefineAfterVersion(raw, UI_UNDERLAY_DEFINE);
            SurfaceOutput surface = surfaceOutput(requestedId);
            boolean responseStorage = requestedId.getPath().contains(SURFACE_STORAGE_SUFFIX);
            if (responseStorage) {
                if (surface == null || analyticClip || uiUnderlay
                        || !(raw.startsWith("#version 420 core") || raw.startsWith("#version 430 core")))
                    throw new IllegalArgumentException("Native storage response requires a native clip fragment");
                // Even a sampled clip can be paired with a storage response.
                raw = raw.replaceFirst("#version 420 core", "#version 430 core");
                raw = injectDefineAfterVersion(raw, "#define COMBATANT_SURFACE_EFFECT_SSBO 1\n");
            }
            if (surface == null) return expandIncludes(resourceManager, sourceId, raw, new HashSet<>());
            if (surface.premultiplied())
                raw = injectDefineAfterVersion(raw, "#define COMBATANT_SURFACE_EFFECT_PREMULTIPLIED 1\n");
            // Wrap the original entry point so early returns and all shape/glyph coverage survive.
            // Expand the response as a separate guarded include root: an earlier conditional clip
            // include must not consume the read-table helper when the clip define is absent.
            raw = injectDefineAfterVersion(raw, "#define main combatantSurfaceBaseMain\n");
            String original = expandIncludes(resourceManager, sourceId, raw, new HashSet<>());
            if (responseStorage && !original.contains("#define COMBATANT_CLIP_NATIVE_COORDS 1"))
                throw new IllegalArgumentException("Storage response requires the native logical-coordinate contract");
            Resource response = resourceManager.getResource(SURFACE_EFFECT_INCLUDE)
                    .orElseThrow(() -> new IOException("Missing surface effect include"));
            try (Reader effectReader = response.openAsReader()) {
                String effect = expandIncludes(resourceManager, SURFACE_EFFECT_INCLUDE,
                        IOUtils.toString(effectReader), new HashSet<>());
                return original + "\n#undef main\n" + effect
                        + "\nvoid main() { combatantSurfaceBaseMain(); " + surface.variable
                        + " = combatantApplySurfaceEffect(" + surface.variable + "); }\n";
            }
        } catch (Exception e) {
            DebugLog.error("[ShaderSource] failed to read shader source: " + requestedId + " (base " + sourceId + ")", e);
            throw new RuntimeException("Failed to read shader source: " + requestedId + " (base " + sourceId + ")", e);
        }
    }

    private static int shaderExtensionStart(String path) {
        if (path.endsWith(VERT_EXTENSION) || path.endsWith(FRAG_EXTENSION)) return path.length() - 5;
        if (path.endsWith(".vsh") || path.endsWith(".fsh")) return path.length() - 4;
        return -1;
    }

    /**
     * Vulkan shaderc may predefine VULKAN with its own value. Never redefine that
     * builtin; the custom fallback is only needed when the source has no such macro.
     * The marker check also prevents duplicate injection when a shader passes
     * through both the resource loader and native stage compiler.
     */
    public static String ensureVulkanMacro(String source) {
        if (source == null || !source.contains("#ifdef VULKAN")) return source;
        String guardedDefine = "#ifndef VULKAN\n#define VULKAN 1\n#endif\n";
        if (source.contains(guardedDefine)) return source;
        return injectDefineAfterVersion(source, guardedDefine);
    }

    static String injectDefineAfterVersion(String source, String define) {
        if (source == null || source.isEmpty()) return define + (source == null ? "" : source);
        int version = source.indexOf("#version");
        if (version < 0) return define + source;
        int lineEnd = source.indexOf('\n', version);
        if (lineEnd < 0) return source + "\n" + define;
        return source.substring(0, lineEnd + 1) + define + source.substring(lineEnd + 1);
    }

    private static boolean isExtendedSourcePath(String path) {
        return path.endsWith(VERT_EXTENSION) || path.endsWith(FRAG_EXTENSION);
    }

    /**
     * Deterministic expansion for Combatant shader variants and native stages. Resolve directly
     * through ResourceManager to preserve pack priority. RenderPearl/ShaderC owns final VS/FS
     * compilation; this layer only resolves Combatant includes and injected feature defines.
     *
     * Only GLSL #include is supported; paths resolve from the active ResourceManager.
     */
    public static String expandIncludes(ResourceManager resources, Identifier sourceId,
                                         String source, Set<Identifier> included) throws IOException {
        Matcher matches = INCLUDE_DIRECTIVE.matcher(source);
        StringBuilder output = new StringBuilder(source.length());
        int cursor = 0;
        int currentLine = 1;
        while (matches.find()) {
            output.append(source, cursor, matches.start());
            currentLine += countNewlines(source, cursor, matches.start());
            boolean relative = "\"".equals(matches.group(1));
            String name = matches.group(2).trim();
            Identifier includeId;
            try {
                if (relative) {
                    Identifier parent = sourceId.withPath(FileUtil::getFullResourcePath);
                    includeId = parent.withPath(path -> FileUtil.normalizeResourcePath(path + name));
                } else {
                    Identifier absolute = Identifier.parse(name);
                    includeId = absolute.getPath().startsWith(SHADER_PREFIX)
                            ? absolute : absolute.withPrefix("shaders/include/");
                }
            } catch (IdentifierException error) {
                throw new IOException("Invalid shader include '" + name + "' in " + sourceId, error);
            }
            if (!isShaderSourceOrInclude(includeId)) {
                throw new IOException("Unsupported shader include " + includeId + " in " + sourceId);
            }
            if (included.add(includeId)) {
                Resource include = resources.getResource(includeId)
                        .orElseThrow(() -> new IOException("Missing shader include " + includeId + " in " + sourceId));
                try (Reader reader = include.openAsReader()) {
                    String content = IOUtils.toString(reader);
                    output.append("\n#line 1\n");
                    output.append(expandIncludes(resources, includeId, content, included));
                    output.append("\n#line ").append(currentLine + 1).append('\n');
                }
            } else {
                output.append('\n'); // Deduplicate common include dependencies within the same shader stage.
            }
            currentLine += countNewlines(source, matches.start(), matches.end());
            cursor = matches.end();
        }
        return output.append(source, cursor, source.length()).toString();
    }

    private static int countNewlines(String value, int start, int end) {
        int result = 0;
        for (int i = start; i < end; i++) if (value.charAt(i) == '\n') result++;
        return result;
    }
}
