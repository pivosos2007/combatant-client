/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.sound;

import net.minecraft.resources.Identifier;
import combatant.client.runtime.discovery.CombatantIndex;
import combatant.client.util.logging.DebugLog;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Process-wide registry of immutable sound definitions declared by annotated enums.
 * Resolving an uncached enum constant registers its declaring catalog. Lookup by identifier
 * does not trigger discovery. Keys are compared by identity; identifiers by equality.
 *
 * <p>Catalog registration and discovery serialize on this registry. Individual map accesses
 * are synchronized, but an entire catalog is not published atomically: a failing registration
 * can leave earlier constants registered, and concurrent lookups can observe those entries.
 * Equal definitions with the same identifier share the first registered definition. There is
 * no unregister operation or resource-file existence check.</p>
 */
public final class SoundRegistry {
    private static final Pattern PATH_EDGE_SLASHES = Pattern.compile("^/+|/+$");
    private static final SoundRegistry INSTANCE = new SoundRegistry();

    private final Map<SoundKey, SoundDefinition> byKey = Collections.synchronizedMap(new IdentityHashMap<>());
    private final Map<Identifier, SoundDefinition> byId = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Set<String> discoveredScopes = new HashSet<>();

    private SoundRegistry() {
    }

    public static SoundRegistry get() {
        return INSTANCE;
    }

    /**
     * Resolves a constant, registering its declaring enum when the key is not cached.
     * @param key constant from an enum annotated with {@link SoundCatalog}
     * @return the registered immutable definition, possibly shared with another key
     * @throws IllegalArgumentException if the key is null or its catalog metadata is invalid
     * @throws IllegalStateException if registration encounters a conflicting definition for an existing id
     */
    public SoundDefinition resolve(SoundKey key) {
        if (key == null) throw new IllegalArgumentException("Sound key cannot be null");
        SoundDefinition found = byKey.get(key);
        if (found != null) return found;
        Class<?> catalogType = key instanceof Enum<?> enumKey
                ? enumKey.getDeclaringClass()
                : key.getClass();
        registerCatalog(catalogType);
        found = byKey.get(key);
        if (found == null) throw new IllegalArgumentException("Unregistered sound key: " + key);
        return found;
    }

    /**
     * Looks up an already registered identifier without loading a catalog.
     * @param id the logical sound identifier; may be null
     * @return the definition, or null if absent or the identifier is null
     */
    public SoundDefinition find(Identifier id) {
        return id == null ? null : byId.get(id);
    }

    /** Registers previously unknown constants in declaration order without rolling back earlier entries on failure. */
    private synchronized void registerCatalog(Class<?> type) {
        if (type == null || !type.isEnum() || !SoundKey.class.isAssignableFrom(type)) {
            throw new IllegalArgumentException("Sound catalog must be an enum implementing SoundKey");
        }

        SoundCatalog catalog = type.getAnnotation(SoundCatalog.class);
        if (catalog == null) {
            throw new IllegalArgumentException(type.getName() + " must be annotated with @SoundCatalog");
        }

        Object[] constants = type.getEnumConstants();
        if (constants == null) return;
        for (Object constant : constants) {
            SoundKey key = (SoundKey) constant;
            if (byKey.containsKey(key)) continue;
            String name = ((Enum<?>) constant).name();
            SoundAsset asset = annotation(type, name);
            SoundDefinition definition = definition(catalog, asset, name);
            SoundDefinition duplicate = byId.putIfAbsent(definition.id(), definition);
            if (duplicate != null && !duplicate.equals(definition)) {
                throw new IllegalStateException("Duplicate sound id " + definition.id());
            }
            byKey.put(key, duplicate == null ? definition : duplicate);
        }
    }

    /**
     * Registers matching catalogs listed by the generated sound index. Null and blank
     * scope entries are ignored; an empty effective scope selects the entire index.
     * A nonblank scope matches an exact class name or a dot-delimited prefix.
     *
     * <p>A completed scope is not scanned again. Individual catalog failures are logged
     * and do not invalidate the scope; a failure escaping the scan removes its scope marker
     * for a subsequent attempt. Previously registered entries are not rolled back.</p>
     * @param basePackages package prefixes or exact class names, or null for all indexed catalogs
     * @throws IllegalStateException if an error escapes the discovery scan
     */
    public synchronized void discover(String... basePackages) {
        String[] packages = basePackages == null ? new String[0] : Arrays.stream(basePackages)
                .filter(value -> value != null && !value.isBlank())
                .sorted()
                .toArray(String[]::new);
        String scope = packages.length == 0 ? "*" : String.join(";", packages);
        if (discoveredScopes.contains("*") || !discoveredScopes.add(scope)) return;
        try {
            for (String className : CombatantIndex.classNames(CombatantIndex.Kind.SOUND)) {
                if (!matchesScope(className, packages)) {
                    continue;
                }
                try {
                    Class<?> type = Class.forName(className, false, SoundRegistry.class.getClassLoader());
                    registerCatalog(type);
                } catch (Throwable error) {
                    DebugLog.error("Failed to register sound catalog: %s", error, className);
                }
            }
        } catch (Throwable error) {
            discoveredScopes.remove(scope);
            throw new IllegalStateException("Sound catalog discovery failed for " + scope, error);
        }
    }

    /** Matches a class name against the filtered, nonblank scope prefixes; an empty scope matches all. */
    static boolean matchesScope(String className, String[] packages) {
        if (packages.length == 0) return true;
        for (String prefix : packages) {
            if (className.startsWith(prefix)
                    && (className.length() == prefix.length() || className.charAt(prefix.length()) == '.')) {
                return true;
            }
        }
        return false;
    }

    /**
     * Copies the registered identifier mapping at the time of the call.
     * @return an unmodifiable snapshot with no iteration-order guarantee; values are immutable definitions
     */
    public Map<Identifier, SoundDefinition> snapshot() {
        synchronized (byId) {
            return Map.copyOf(byId);
        }
    }

    /** Reads the required runtime annotation from the enum's public constant field. */
    private static SoundAsset annotation(Class<?> type, String fieldName) {
        try {
            Field field = type.getField(fieldName);
            SoundAsset asset = field.getAnnotation(SoundAsset.class);
            if (asset == null) {
                throw new IllegalArgumentException(type.getName() + "." + fieldName + " must be annotated with @SoundAsset");
            }
            return asset;
        } catch (NoSuchFieldException e) {
            throw new IllegalArgumentException("Cannot inspect sound constant " + type.getName() + "." + fieldName, e);
        }
    }

    /** Constructs logical and resource identifiers independently and applies the definition's parameter normalization. */
    private static SoundDefinition definition(SoundCatalog catalog, SoundAsset asset, String fieldName) {
        String localId = asset.id().isBlank() ? fieldName.toLowerCase(Locale.ROOT) : asset.id();
        String idPath = join(catalog.idPrefix(), localId);
        String resourcePath = join(catalog.root(), asset.value());
        Identifier id = Identifier.fromNamespaceAndPath(catalog.namespace(), idPath);
        Identifier resource = Identifier.fromNamespaceAndPath(catalog.namespace(), resourcePath);
        return new SoundDefinition(id, resource, asset.gain(), asset.pitch(), asset.looping(), asset.spatial(),
                asset.rolloff(), asset.referenceDistance(), asset.maxDistance());
    }

    /** Normalizes separators and joins nonempty path fragments without collapsing internal slashes. */
    static String join(String left, String right) {
        String a = normalizePathFragment(left);
        String b = normalizePathFragment(right);
        return a.isEmpty() ? b : b.isEmpty() ? a : a + "/" + b;
    }

    private static String normalizePathFragment(String value) {
        return value == null ? "" : PATH_EDGE_SLASHES.matcher(value.replace('\\', '/')).replaceAll("");
    }
}
