/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.spatial;

import combatant.client.render.engine.scene.SceneDrawClass;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SceneSpatialRegistryTest {
    private static final SceneSpatialPayload PAYLOAD = new SceneSpatialPayload() {};

    /** Invalid replacement bounds must not detach a record from its existing section. */
    @Test
    void rejectedUpdatePreservesSectionMembershipAndAllowsRelocation() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry(1);
        AABB original = new AABB(1, 1, 1, 2, 2, 2);
        long handle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM, original);
        SceneSpatialRecord record = registry.record(handle);
        SceneBoundingSphere sphere = record.sphere();
        assertEquals(List.of(0), sectionXs(registry, record));

        assertRejectedUpdates(registry, handle);

        assertSame(record, registry.record(handle));
        assertSame(original, record.bounds());
        assertSame(sphere, record.sphere());
        assertEquals(1, registry.size());
        assertFalse(record.largeObject());
        assertEquals(1, record.sectionCount());
        assertEquals(List.of(0), sectionXs(registry, record));
        assertEquals(0, registry.largeObjectCount());

        AABB relocated = new AABB(33, 1, 1, 34, 2, 2);
        assertTrue(registry.updateBounds(handle, relocated));
        assertSame(record, registry.record(handle));
        assertSame(relocated, record.bounds());
        assertEquals(SceneBoundingSphere.from(relocated), record.sphere());
        assertEquals(List.of(2), sectionXs(registry, record));
        assertEquals(1, registry.occupiedSectionCount());
        assertTrue(registry.unregister(handle));
        assertEquals(0, registry.occupiedSectionCount());
    }

    /** The large-object route must survive rejection and support subsequent migration into cells. */
    @Test
    void rejectedUpdatePreservesLargeMembershipAndAllowsRelocation() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry(1);
        AABB original = new AABB(1, 1, 1, 34, 2, 2);
        long handle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM, original);
        SceneSpatialRecord record = registry.record(handle);
        SceneBoundingSphere sphere = record.sphere();
        assertTrue(record.largeObject());
        assertEquals(List.of(record), largeRecords(registry));

        assertRejectedUpdates(registry, handle);

        assertSame(record, registry.record(handle));
        assertSame(original, record.bounds());
        assertSame(sphere, record.sphere());
        assertTrue(record.largeObject());
        assertEquals(0, record.sectionCount());
        assertEquals(0, registry.occupiedSectionCount());
        assertEquals(List.of(record), largeRecords(registry));
        assertEquals(1, registry.size());

        AABB relocated = new AABB(33, 1, 1, 34, 2, 2);
        assertTrue(registry.updateBounds(handle, relocated));
        assertSame(record, registry.record(handle));
        assertSame(relocated, record.bounds());
        assertEquals(SceneBoundingSphere.from(relocated), record.sphere());
        assertFalse(record.largeObject());
        assertEquals(0, registry.largeObjectCount());
        assertEquals(List.of(2), sectionXs(registry, record));
        assertTrue(registry.unregister(handle));
        assertEquals(0, registry.size());
        assertEquals(0, registry.occupiedSectionCount());
    }

    @Test
    void groupHierarchyExposesUnionBoundsRefreshesOnRemovalAndStopsEarly() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long first = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(1, 1, 1, 2, 2, 2));
        long second = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(17, 1, 1, 18, 2, 2));
        registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(65, 1, 1, 66, 2, 2));
        assertEquals(2, registry.occupiedGroupCount());
        List<SceneSpatialGroup> groups = new ArrayList<>();
        assertTrue(registry.visitGroups(group -> groups.add(group)));
        SceneSpatialGroup pair = groups.stream().filter(group -> group.sectionCount() == 2).findFirst().orElseThrow();
        assertEquals(new AABB(0, 0, 0, 32, 16, 16), pair.bounds());
        SceneSpatialGroup single = groups.stream().filter(group -> group.sectionCount() == 1).findFirst().orElseThrow();
        assertEquals(new AABB(64, 0, 0, 80, 16, 16), single.bounds());

        List<SceneSpatialSection> sections = new ArrayList<>();
        assertTrue(pair.visitSections(section -> sections.add(section)));
        assertEquals(2, sections.size());
        assertFalse(pair.visitSections(section -> false));
        assertTrue(registry.unregister(first));
        assertEquals(1, pair.sectionCount());
        assertEquals(new AABB(16, 0, 0, 32, 16, 16), pair.bounds());
        assertTrue(registry.unregister(second));
        assertEquals(1, registry.occupiedGroupCount());

        AtomicInteger visited = new AtomicInteger();
        assertFalse(registry.visitGroups(group -> {
            visited.incrementAndGet();
            return false;
        }));
        assertEquals(1, visited.get());
        assertTrue(registry.visitGroups(null));
        registry.clear();
        assertEquals(0, registry.occupiedGroupCount());
    }

    @Test
    void groupBoundsRefreshLazilyAndReuseUnchangedUnion() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long first = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(1, 1, 1, 2, 2, 2));
        long middle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(17, 1, 1, 18, 2, 2));
        List<SceneSpatialGroup> groups = new ArrayList<>();
        assertTrue(registry.visitGroups(group -> groups.add(group)));
        assertEquals(1, groups.size());
        SceneSpatialGroup group = groups.getFirst();

        AABB firstBounds = group.bounds();
        assertEquals(new AABB(0, 0, 0, 32, 16, 16), firstBounds);

        long edge = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(33, 1, 1, 34, 2, 2));
        AABB expanded = group.bounds();
        assertEquals(new AABB(0, 0, 0, 48, 16, 16), expanded);
        assertNotSame(firstBounds, expanded);

        assertTrue(registry.unregister(middle));
        assertSame(expanded, group.bounds());
        assertTrue(registry.unregister(first));
        assertEquals(new AABB(32, 0, 0, 48, 16, 16), group.bounds());
        assertTrue(registry.unregister(edge));
        assertEquals(0, registry.occupiedGroupCount());
    }

    @Test
    void sameSectionRangeUpdatesBoundsWithoutRebuildingBuckets() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry(1);
        long handle = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(1, 1, 1, 2, 2, 2));
        SceneSpatialRecord record = registry.record(handle);
        List<SceneSpatialSection> before = new ArrayList<>();
        assertTrue(registry.visitSections(section -> before.add(section)));
        assertEquals(1, before.size());

        AABB movedWithinSection = new AABB(3, 3, 3, 4, 4, 4);
        assertTrue(registry.updateBounds(handle, movedWithinSection));
        assertSame(record, registry.record(handle));
        assertSame(movedWithinSection, record.bounds());
        List<SceneSpatialSection> after = new ArrayList<>();
        assertTrue(registry.visitSections(section -> after.add(section)));
        assertEquals(1, after.size());
        assertSame(before.getFirst(), after.getFirst());
        assertTrue(registry.updateBounds(handle, new AABB(33, 3, 3, 34, 4, 4)));
        assertTrue(registry.unregister(handle));
        assertEquals(0, registry.occupiedSectionCount());
    }

    @Test
    void missingHandleReturnsFalseWithoutValidatingBounds() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        assertFalse(registry.updateBounds(1L, null));
        assertEquals(0, registry.size());
    }

    private static void assertRejectedUpdates(SceneSpatialRegistry registry, long handle) {
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle, null));
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle,
                new AABB(Double.NaN, 1, 1, 2, 2, 2)));
        // All coordinates are finite, but deriving the sphere center overflows.
        assertThrows(IllegalArgumentException.class, () -> registry.updateBounds(handle,
                new AABB(Double.MAX_VALUE, 1, 1, Double.MAX_VALUE, 2, 2)));
    }

    private static List<Integer> sectionXs(SceneSpatialRegistry registry, SceneSpatialRecord expected) {
        List<Integer> result = new ArrayList<>();
        assertTrue(registry.visitSections(section -> section.visitRecords(record -> {
            assertSame(expected, record);
            result.add(section.sectionX());
            return true;
        })));
        return result;
    }

    private static List<SceneSpatialRecord> largeRecords(SceneSpatialRegistry registry) {
        List<SceneSpatialRecord> result = new ArrayList<>();
        assertTrue(registry.visitLargeRecords(result::add));
        return result;
    }
}
