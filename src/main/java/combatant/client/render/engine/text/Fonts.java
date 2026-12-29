/*
 * This file is part of the Combatant Client distribution.
 * Combatant modifications copyright (c) 2026 pivosos2007.
 *
 * Portions of this file are based on, adapted from, or implemented
 * with reference to Meteor Client
 * (https://github.com/MeteorDevelopment/meteor-client).
 * Copyright (c) Meteor Development.
 *
 * Licensed under the GNU General Public License v3.0.
 * See THIRD_PARTY_NOTICES.md for details.
 */

package combatant.client.render.engine.text;

import combatant.client.config.subsystem.VisualConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.AssetAutoLoader;
import combatant.client.util.logging.DebugLog;

import java.io.File;
import java.util.*;

public enum Fonts {
    ;
    public static final String PACK_DEFAULT = "pack";
    public static final String FROM_FILE = "file";
    private static Map<FontFace.Source, TextRenderer> renderers = new HashMap<>();
    private record FallbackContext(FontFace.Source primary, FontFace.Source authored) { }
    private static final LinkedHashMap<FallbackContext, LanguageFallbackTextRenderer> contextualRenderers =
            new LinkedHashMap<>(32, 0.75f, true);
    // Cheap coverage preflight before allocating five bitmap atlases for an alternate system face.
    private static final LinkedHashMap<FontFace.Source, Optional<java.awt.Font>> fallbackCoverage =
            new LinkedHashMap<>(32, 0.75f, true);
    private static final Set<FontFace.Source> failedRenderers = new HashSet<>();
    private static final int RESOLUTION_CACHE_LIMIT = 4096;
    private static final LinkedHashMap<FontInfo, FontFace> resolvedFaces = new LinkedHashMap<>(128, 0.75f, true);
    private record TextSelection(TextRole role, FontInfo request, FontFace preferred) { }
    private static final LinkedHashMap<TextSelection, FontFace> textFaces = new LinkedHashMap<>(128, 0.75f, true);
    private static long resolvedTypographyRevision = Long.MIN_VALUE;
    private static volatile Catalog catalog = new Catalog(0, List.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(PACK_DEFAULT, FROM_FILE), Map.of());
    private static FontFace selectedFace;
    private static FontFace defaultFace;
    private static TextRenderer defaultRenderer;
    private static FontFace cachedDefaultFace;
    private static long cachedDefaultStamp = Long.MIN_VALUE;
    private static TextRenderer cachedDefaultRenderer;
    private static volatile long generation;
    private static final int RENDERER_CACHE_SLOTS = 64;
    private static final int RENDERER_CACHE_MASK = RENDERER_CACHE_SLOTS - 1;
    private record EnumRendererEntry(long stamp, TextRole role, Enum<?> asset, TextRenderer fallback,
                                     TextRenderer renderer) { }
    private record InfoRendererEntry(long stamp, TextRole role, FontInfo request, TextRenderer fallback,
                                     TextRenderer renderer) { }
    private static final EnumRendererEntry[] ENUM_RENDERERS = new EnumRendererEntry[RENDERER_CACHE_SLOTS];
    private static final InfoRendererEntry[] INFO_RENDERERS = new InfoRendererEntry[RENDERER_CACHE_SLOTS];
    private static long rendererStamp() { return generation + typographyRevision(); }

    private record Catalog(long revision, List<FontFamily> families, Map<FontFamily.Id, FontFamily> byId,
                           Map<String, FontFamily> byName,
                           Map<Enum<?>, FontFace> assets, Map<FontFace.Source, FontFace> sources,
                           Map<String, FontFamily> selectable, List<String> familyOptions,
                           Map<String, FontFace> fileFaces) { }

    @AssetLoad(order = 100)
    public static void refresh() {
        Map<FontFace.Source, FontFace> sources = new LinkedHashMap<>();
        Map<Enum<?>, FontFace> assets = new HashMap<>();
        FontFace primary = null;
        FontFace first = null;
        for (AssetAutoLoader.FontDefinition definition : AssetAutoLoader.fontAssets()) {
            FontFace face = new BuiltinFontFace(definition.info(), definition.resource(), definition.atlasOnly(), definition.purpose());
            FontFace existing = sources.putIfAbsent(face.source(), face);
            if (existing != null) {
                if (!existing.info.equals(face.info) || existing.purpose() != face.purpose()
                        || existing.isAtlasOnly() != face.isAtlasOnly()) {
                    throw new IllegalStateException("Conflicting metadata for font resource " + face.source());
                }
                face = existing;
            }
            assets.put(definition.declaration(), face);
            if (face.purpose() == FontFace.Purpose.TEXT) {
                if (first == null) first = face;
                if (definition.primary()) {
                    if (primary != null && primary != face) throw new IllegalStateException("Multiple primary fonts");
                    primary = face;
                }
            }
        }
        for (String root : FontUtils.getSearchPaths()) {
            for (FontFace face : FontUtils.loadSystem(new File(root), catalog.sources())) sources.putIfAbsent(face.source(), face);
        }
        for (FontFace face : catalog.sources().values()) {
            if (face.source() instanceof FontFace.ExternalFile) sources.putIfAbsent(face.source(), face);
        }
        Catalog next = buildCatalog(sources, assets, catalog.fileFaces());
        FontFace nextDefault = primary != null ? primary : first;
        if (nextDefault == null) throw new IllegalStateException("No builtin text font discovered");

        FontFace nextSelected = selectedFace == null ? nextDefault : next.sources().get(selectedFace.source());
        if (nextSelected == null || nextSelected.purpose() != FontFace.Purpose.TEXT) nextSelected = nextDefault;
        TextRenderer nextRenderer;
        try {
            nextRenderer = createRenderer(nextSelected);
        } catch (RuntimeException failure) {
            if (nextSelected == nextDefault) throw failure;
            DebugLog.warnOnce("font-refresh:" + nextSelected.source(), "Failed to restore font %s; using default", nextSelected, failure);
            nextSelected = nextDefault;
            nextRenderer = createRenderer(nextDefault);
        }

        Map<FontFace.Source, TextRenderer> old = renderers;
        renderers = new HashMap<>();
        renderers.put(nextSelected.source(), nextRenderer);
        resolvedFaces.clear();
        textFaces.clear();
        contextualRenderers.clear();
        fallbackCoverage.clear();
        failedRenderers.clear();
        resolvedTypographyRevision = Long.MIN_VALUE;
        selectedFace = nextSelected;
        defaultFace = nextDefault;
        defaultRenderer = nextRenderer;
        catalog = next;
        generation++;
        for (TextRenderer renderer : old.values()) {
            CustomTextRenderer custom = LanguageFallbackTextRenderer.customPrimary(renderer);
            if (custom != null) {
                try { custom.destroy(); } catch (RuntimeException ignored) { }
            }
        }
        FontPaths.onCatalogReload();
    }

    private static Catalog buildCatalog(Map<FontFace.Source, FontFace> sources, Map<Enum<?>, FontFace> assets,
                                        Map<String, FontFace> fileFaces) {
        Map<FontFamily.Id, List<FontFace>> grouped = new LinkedHashMap<>();
        for (FontFace face : sources.values()) {
            grouped.computeIfAbsent(FontFamily.Id.of(face), ignored -> new ArrayList<>()).add(face);
        }
        Map<FontFamily.Id, FontFamily> byId = new HashMap<>();
        for (var entry : grouped.entrySet()) byId.put(entry.getKey(), new FontFamily(entry.getKey(), entry.getValue()));
        List<FontFamily> families = byId.values().stream().sorted(Comparator
                .comparing((FontFamily family) -> family.id().family())
                .thenComparing(family -> family.id().origin())
                .thenComparing(family -> family.id().namespace())).toList();
        Map<String, FontFamily> byName = new HashMap<>();
        for (FontFamily family : families) {
            FontFamily.Id id = family.id();
            if (id.origin() == FontFamily.Origin.FILE) continue;
            if (id.origin() == FontFamily.Origin.RESOURCE && "combatant".equals(id.namespace())) {
                byName.put(id.family(), family);
            } else {
                byName.putIfAbsent(id.family(), family);
            }
        }
        Map<String, FontFamily> selectable = new LinkedHashMap<>();
        List<String> familyOptions = new ArrayList<>();
        familyOptions.add(PACK_DEFAULT);
        familyOptions.add(FROM_FILE);
        for (FontFamily family : families) {
            if (family.id().origin() == FontFamily.Origin.FILE) continue;
            if (family.faces().stream().noneMatch(face -> face.purpose() == FontFace.Purpose.TEXT)) continue;
            String id = family.id().persistentId();
            selectable.put(id, family);
            familyOptions.add(id);
        }
        return new Catalog(catalog.revision() + 1, families, Map.copyOf(byId), Map.copyOf(byName),
                Map.copyOf(assets), Map.copyOf(sources), Map.copyOf(selectable), List.copyOf(familyOptions), Map.copyOf(fileFaces));
    }

    static Map<String, FontFace> fileFaces() { return catalog.fileFaces(); }

    static void publishFileFaces(Map<String, FontFace> files) {
        if (!RenderSystem.isOnRenderThread()) throw new IllegalStateException("Render owner required");
        Catalog current = catalog;
        if (current.revision() == 0) throw new IllegalStateException("Font catalog not initialized");
        Map<FontFace.Source, FontFace> sources = new LinkedHashMap<>();
        for (FontFace face : current.sources().values()) {
            if (!(face.source() instanceof FontFace.ExternalFile)) sources.put(face.source(), face);
        }
        Map<String, FontFace> selected = new LinkedHashMap<>();
        for (var entry : files.entrySet()) {
            FontFace face = entry.getValue();
            if (!(face.source() instanceof FontFace.ExternalFile)) throw new IllegalArgumentException("Expected external file face");
            FontFace existing = current.sources().get(face.source());
            if (existing != null) face = existing;
            sources.putIfAbsent(face.source(), face);
            selected.put(entry.getKey(), sources.get(face.source()));
        }
        if (current.fileFaces().equals(selected)) return;
        Catalog next = buildCatalog(sources, current.assets(), selected);
        if (selectedFace != null && !sources.containsKey(selectedFace.source())) {
            TextRenderer replacement = rendererExact(defaultFace);
            selectedFace = defaultFace;
            defaultRenderer = replacement;
        }
        resolvedFaces.clear();
        textFaces.clear();
        contextualRenderers.clear();
        fallbackCoverage.keySet().retainAll(sources.keySet());
        failedRenderers.retainAll(sources.keySet());
        catalog = next;
        generation++;
        // This is a client-lane commit between frames. Unchanged physical faces keep their atlases.
        for (var entry : new ArrayList<>(renderers.entrySet())) {
            if (sources.containsKey(entry.getKey())) continue;
            renderers.remove(entry.getKey());
            CustomTextRenderer custom = LanguageFallbackTextRenderer.customPrimary(entry.getValue());
            if (custom != null) {
                try { custom.destroy(); } catch (RuntimeException failure) {
                    DebugLog.warnOnce("font-file-dispose:" + entry.getKey(), "Failed to dispose font %s", entry.getKey(), failure);
                }
            }
        }
    }

    /** Catalog metadata may be read from a published snapshot; renderer access remains render-thread-owned. */
    public static List<FontFamily> families() { return catalog.families(); }
    public static long generation() { return generation + typographyRevision(); }
    /**
     * Drops every renderer created against the previous backend generation.
     * Glyph atlas pages never migrate between registries, so cached renderers
     * would keep drawing textures owned by the retired device. Physical
     * textures and meshes remain owned by the old backend teardown; this
     * method only prevents stale handles from crossing into the new backend.
     * Renderers are recreated lazily by {@link #rendererExact} on the new backend.
     */
    public static void onBackendChanged() {
        renderers.clear();
        contextualRenderers.clear();
        fallbackCoverage.clear();
        failedRenderers.clear();
        resolvedFaces.clear();
        textFaces.clear();
        defaultRenderer = null;
        generation++;
    }
    public static long typographyRevision() {
        if (selectedFace == null) return 0;
        VisualConfig config = VisualConfig.get();
        return config != null ? config.typographyRevision() : 0;
    }
    public static List<String> familyOptions() { return catalog.familyOptions(); }
    public static String familyLabel(String id) {
        if (id == null) return null;
        FontFamily family = catalog.selectable().get(id);
        if (family == null) return null;
        FontFamily.Id key = family.id();
        if (key.origin() == FontFamily.Origin.SYSTEM) return family.getName() + " (" + net.minecraft.client.resources.language.I18n.get("typography.source.system") + ")";
        return "combatant".equals(key.namespace()) ? family.getName() : family.getName() + " (" + key.namespace() + ")";
    }
    public static long catalogRevision() { return catalog.revision(); }
    public static FontFace selectedFace() { return selectedFace; }

    public static void load(FontFace face) {
        if (face == null) return;
        FontFace current = catalog.sources().get(face.source());
        if (current == null || current.purpose() != FontFace.Purpose.TEXT || current == selectedFace) return;
        try {
            TextRenderer renderer = rendererExact(current);
            selectedFace = current;
            defaultRenderer = renderer;
            generation++;
        } catch (RuntimeException failure) {
            DebugLog.warnOnce("font-load:" + current.source(), "Failed to load font %s; retaining selection", current, failure);
        }
    }

    public static int prewarmRenderers(Collection<FontInfo> requests, Collection<Enum<?>> assets) {
        Set<FontFace> faces = new LinkedHashSet<>();
        for (FontInfo info : requests) {
            FontFace face = resolveFace(info);
            if (face != null) faces.add(face);
            FontFace effective = resolveTextFace(TextRole.BODY, info, face);
            if (effective != null) faces.add(effective);
        }
        for (Enum<?> asset : assets) {
            FontFace face = catalog.assets().get(asset);
            if (face != null) faces.add(face);
        }
        int warmed = 0;
        for (FontFace face : faces) {
            try {
                CustomTextRenderer custom = LanguageFallbackTextRenderer.customPrimary(rendererExact(face));
                if (custom != null) {
                    custom.prewarmBuffers();
                    warmed++;
                }
            } catch (RuntimeException failure) {
                DebugLog.warnOnce("font-prewarm:" + face.source(), "Failed to prewarm font %s", face, failure);
            }
        }
        return warmed;
    }

    public static FontFamily getFamily(FontFamily.Id id) { return catalog.byId().get(id); }

    public static FontFamily getFamily(String name) {
        if (name == null || name.isBlank()) return null;
        return catalog.byName().get(name.trim().toLowerCase(Locale.ROOT));
    }

    public static FontFace resolveFace(FontFamily.Id family, FontInfo request) {
        FontFamily entry = getFamily(family);
        return entry == null ? null : entry.get(request);
    }

    public static FontFace resolveFace(FontInfo info) {
        if (info == null || info.family() == null || info.family().isBlank()) return null;
        FontFace cached = resolvedFaces.get(info);
        if (cached != null) return cached;
        FontFamily family = getFamily(info.family());
        if (family == null) return null;
        FontFace face = family.get(info);
        if (face != null) {
            resolvedFaces.put(info, face);
            if (resolvedFaces.size() > RESOLUTION_CACHE_LIMIT) resolvedFaces.pollFirstEntry();
        }
        return face;
    }

    public static TextRenderer renderer(String family) {
        return renderer(new FontInfo(family), TextRenderer.get());
    }

    public static TextRenderer renderer(FontInfo info, TextRenderer fallback) {
        return renderer(null, info, fallback);
    }

    public static TextRenderer renderer(TextRole role, TextRenderer fallback) {
        return renderer(Objects.requireNonNull(role), role.defaultFont(), fallback);
    }

    public static TextRenderer renderer(TextRole role, FontInfo request, TextRenderer fallback) {
        long stamp = rendererStamp();
        int slot = ((role != null ? role.ordinal() * 31 : 17) * 31
                + (request != null ? request.hashCode() : 0)) & RENDERER_CACHE_MASK;
        InfoRendererEntry entry = INFO_RENDERERS[slot];
        if (entry != null && entry.stamp == stamp && entry.role == role
                && java.util.Objects.equals(entry.request, request) && entry.fallback == fallback) {
            return entry.renderer;
        }
        FontInfo authored = request != null ? request : (role != null ? role : TextRole.BODY).defaultFont();
        FontFace preferred = resolveFace(authored);
        TextRenderer resolved = rendererSelected(resolveTextFace(role, authored, preferred), preferred, fallback);
        INFO_RENDERERS[slot] = new InfoRendererEntry(stamp, role, request, fallback, resolved);
        return resolved;
    }

    public static TextRenderer renderer(Enum<?> asset, TextRenderer fallback) {
        return renderer(null, asset, fallback);
    }

    public static TextRenderer renderer(TextRole role, Enum<?> asset, TextRenderer fallback) {
        long stamp = rendererStamp();
        int slot = ((role != null ? role.ordinal() * 31 : 17) * 31
                + System.identityHashCode(asset) * 17 + System.identityHashCode(fallback)) & RENDERER_CACHE_MASK;
        EnumRendererEntry entry = ENUM_RENDERERS[slot];
        if (entry != null && entry.stamp == stamp && entry.role == role
                && entry.asset == asset && entry.fallback == fallback) {
            return entry.renderer;
        }
        FontFace preferred = catalog.assets().get(asset);
        if (preferred == null) return fallback != null ? fallback : TextRenderer.get();
        TextRenderer resolved = rendererSelected(resolveTextFace(role, preferred.info, preferred), preferred, fallback);
        ENUM_RENDERERS[slot] = new EnumRendererEntry(stamp, role, asset, fallback, resolved);
        return resolved;
    }

    private static FontFace resolveTextFace(TextRole role, FontInfo request, FontFace preferred) {
        if (preferred != null && preferred.purpose() == FontFace.Purpose.SYMBOL) return preferred;
        if (catalog.revision() == 0) return preferred;
        VisualConfig config = VisualConfig.get();
        if (config == null) return preferred;
        Catalog current = catalog;
        String roleSelection = role == null ? PACK_DEFAULT : config.textFamily(role);
        if (role != null && FROM_FILE.equals(roleSelection)) {
            FontFace file = current.fileFaces().get(config.textPath(role));
            if (file != null) return file;
        }
        FontFamily chosen = current.selectable().get(roleSelection);
        boolean fixedTechnical = role == TextRole.TECHNICAL && TextRole.TECHNICAL.defaultFont().family().equalsIgnoreCase(request.family());
        if (chosen == null && !fixedTechnical) {
            if (FROM_FILE.equals(config.primaryTextFamily())) {
                FontFace file = current.fileFaces().get(config.primaryTextPath());
                if (file != null) return file;
            }
            chosen = current.selectable().get(config.primaryTextFamily());
        }
        boolean bold = config.boldText() && request.weight() < 600;
        if (!bold && chosen == null) return preferred;

        long revision = config.typographyRevision();
        if (resolvedTypographyRevision != revision) {
            textFaces.clear();
            resolvedTypographyRevision = revision;
        }
        TextSelection key = new TextSelection(role, request, preferred);
        if (textFaces.containsKey(key)) return textFaces.get(key);
        FontFace face = chosen == null ? preferred : chosen.get(request, FontFace.Purpose.TEXT);
        if (face == null) face = preferred;
        if (bold && face != null && face.purpose() == FontFace.Purpose.TEXT) {
            FontFamily family = current.byId().get(FontFamily.Id.of(face));
            if (family != null) face = family.accessibleFace(face, request.weight());
        }
        textFaces.put(key, face);
        if (textFaces.size() > RESOLUTION_CACHE_LIMIT) textFaces.pollFirstEntry();
        return face;
    }

    // Fallback is resolved from the actual and authored faces, never by applying the user's
    // family override or Bold policy recursively to another font.
    static List<FontFace> languageFallbackFaces(FontFace primary, FontFace authored) {
        if (primary.purpose() != FontFace.Purpose.TEXT) return List.of();
        Map<FontFace.Source, FontFace> candidates = new LinkedHashMap<>();
        addFamilyFallbacks(candidates, primary, primary.info);
        FontInfo reference = primary.info;
        if (authored != null && authored.purpose() == FontFace.Purpose.TEXT) {
            reference = new FontInfo(authored.info.family(), Math.max(authored.info.weight(), primary.info.weight()),
                    authored.info.style(), authored.info.width());
            addFamilyFallbacks(candidates, authored, reference);
            candidates.putIfAbsent(authored.source(), authored);
        }
        // The effective face already includes accessibility weight; do not apply it again.
        for (Enum<?> declaration : List.<Enum<?>>of(BuiltinFontCatalog.INTER_REGULAR,
                BuiltinFontCatalog.ONEST_REGULAR, BuiltinFontCatalog.MONTSERRAT_REGULAR,
                BuiltinFontCatalog.COMFORTAA, AdobeSpectrumFonts.SOURCE_SANS_3_REGULAR)) {
            FontFace anchor = catalog.assets().get(declaration);
            if (anchor == null) continue;
            FontFamily family = getFamily(FontFamily.Id.of(anchor));
            if (family == null) continue;
            FontFace face = family.get(reference, FontFace.Purpose.TEXT);
            if (face != null) candidates.putIfAbsent(face.source(), face);
        }
        candidates.remove(primary.source());
        return List.copyOf(candidates.values());
    }

    private static void addFamilyFallbacks(Map<FontFace.Source, FontFace> candidates, FontFace face, FontInfo request) {
        FontFamily family = getFamily(FontFamily.Id.of(face));
        if (family == null) return;
        for (FontFace candidate : family.matchingTextFaces(request)) {
            candidates.putIfAbsent(candidate.source(), candidate);
        }
    }

    static CustomTextRenderer languageFallback(FontFace face, String cluster) {
        if (!RenderSystem.isOnRenderThread() || failedRenderers.contains(face.source())) return null;
        TextRenderer existing = renderers.get(face.source());
        if (existing != null) return LanguageFallbackTextRenderer.customPrimary(existing);
        if (!face.isAtlasOnly() && !outlinesMayCover(face, cluster)) return null;
        return LanguageFallbackTextRenderer.customPrimary(tryRenderer(face));
    }

    static boolean outlinesMayCover(FontFace face, String text) {
        Optional<java.awt.Font> coverage = fallbackCoverage.computeIfAbsent(face.source(), source -> {
            try (var stream = face.toStream()) {
                return stream == null ? Optional.empty()
                        : Optional.of(java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, stream));
            } catch (Exception | LinkageError failure) {
                return Optional.empty();
            }
        });
        if (fallbackCoverage.size() > 64) fallbackCoverage.pollFirstEntry();
        return coverage.isEmpty() || coverage.get().canDisplayUpTo(text) < 0;
    }

    private static TextRenderer rendererSelected(FontFace selected, FontFace preferred, TextRenderer fallback) {
        TextRenderer renderer = tryRenderer(selected);
        if (renderer == null && selected != preferred) renderer = tryRenderer(preferred);
        if (renderer == null) return fallback != null ? fallback : TextRenderer.get();
        CustomTextRenderer custom = LanguageFallbackTextRenderer.customPrimary(renderer);
        if (custom == null || preferred == null || preferred.source().equals(custom.fontFace.source())
                || preferred.purpose() != FontFace.Purpose.TEXT || custom.fontFace.purpose() != FontFace.Purpose.TEXT) return renderer;
        FallbackContext key = new FallbackContext(custom.fontFace.source(), preferred.source());
        LanguageFallbackTextRenderer context = contextualRenderers.computeIfAbsent(key,
                ignored -> new LanguageFallbackTextRenderer(custom, preferred));
        if (contextualRenderers.size() > 256) contextualRenderers.pollFirstEntry();
        return context;
    }

    public static TextRenderer renderer(FontFace face, TextRenderer fallback) {
        TextRenderer renderer = tryRenderer(face);
        return renderer != null ? renderer : fallback != null ? fallback : TextRenderer.get();
    }

    private static TextRenderer tryRenderer(FontFace face) {
        FontFace current = face == null ? null : catalog.sources().get(face.source());
        if (current != null && !failedRenderers.contains(current.source())) {
            try {
                return rendererExact(current);
            } catch (RuntimeException failure) {
                failedRenderers.add(current.source());
                DebugLog.warnOnce("font-renderer-create:" + current.source(), "Failed to create renderer for font %s", current, failure);
            }
        }
        return null;
    }

    private static TextRenderer createRenderer(FontFace face) {
        return new LanguageFallbackTextRenderer(new CustomTextRenderer(face));
    }

    private static TextRenderer rendererExact(FontFace face) {
        return renderers.computeIfAbsent(face.source(), ignored -> createRenderer(face));
    }

    static TextRenderer defaultRenderer() {
        FontFace selected = selectedFace;
        if (selected == null) return defaultRenderer != null ? defaultRenderer : VanillaTextRenderer.INSTANCE;
        long stamp = rendererStamp();
        if (cachedDefaultRenderer != null && cachedDefaultStamp == stamp && cachedDefaultFace == selected) {
            return cachedDefaultRenderer;
        }
        TextRenderer fallback = defaultRenderer != null ? defaultRenderer : VanillaTextRenderer.INSTANCE;
        FontFace face = resolveTextFace(TextRole.BODY, selected.info, selected);
        TextRenderer resolved = rendererSelected(face, selected, fallback);
        cachedDefaultFace = selected;
        cachedDefaultStamp = stamp;
        cachedDefaultRenderer = resolved;
        return resolved;
    }
}
