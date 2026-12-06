/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import combatant.client.util.player.PlayerHealthResolver;
import combatant.client.util.text.TextJsonUtil;
import net.minecraft.network.chat.Component;

import java.util.List;

import static combatant.client.util.world.observation.WorldEntitySnapshot.*;

/** Detached semantic observations; all revisions are scoped to the world epoch and entity identity. */
public final class WorldVisualFacts {
    private WorldVisualFacts() { }

    /**
     * Covers the selected client observations only. An untruncated batch does not establish
     * coverage of unobserved chunks or server-only entities.
     */
    public record Batch<T>(WorldObservationStamp stamp, List<T> entities, boolean truncated) {
        public Batch {
            entities = List.copyOf(entities);
        }
    }

    public record Region<T>(Batch<T> batch, Coverage coverage, int loadedChunks, long requestedChunks) { }

    /** A revision changes when a different value is observed, not when a capture is requested. */
    public record Revisioned<T>(long revision, T value) { }

    /** JSON is null on encoding failure; plain text is retained as a fallback. */
    public record Text(String plain, String json) {
        static Text capture(Component component) {
            if (component == null) return null;
            return new Text(component.getString(), TextJsonUtil.tryToJson(component));
        }
    }

    public record Enchantment(String id, int level, int maxLevel, boolean invalidLevel) { }

    /** Semantic metadata, not a complete item-component or native-model cache key. */
    public record ItemMetadata(ItemState item, String rarity, boolean enchanted, Text hoverName,
                               List<Enchantment> enchantments) {
        public ItemMetadata {
            enchantments = List.copyOf(enchantments);
        }
    }

    public record Drop(EntityState entity, Revisioned<ItemMetadata> metadata) { }

    public record Relations(boolean friend, boolean enemy, boolean staff, boolean bedwarsSelf, boolean bedwarsEnemy) { }

    /** Display and tab-list names are kept independently; neither is sanitized for presentation. */
    public record PlayerMetadata(String profileName, Text displayName, Text tabListName, int latencyMs,
                                 String gameMode, boolean creative, boolean inPvp, Relations relations) { }

    public record PlayerHealth(PlayerHealthResolver.HealthSnapshot resolved, float entityMaxHealth) { }

    public record PlayerLabel(EntityState entity, Revisioned<PlayerMetadata> metadata,
                              Revisioned<PlayerHealth> health) { }

    /** Null item denotes an empty slot. */
    public record Equipment(String slot, ItemMetadata item) { }

    /** Amplifier is zero-based; duration is in ticks and may use vanilla sentinel values. */
    public record Effect(String id, String descriptionId, int amplifier, int durationTicks, boolean hideDuration) { }

    public record PlayerDetails(WorldObservationStamp stamp, EntityIdentity identity,
                                Revisioned<List<Equipment>> equipment, Revisioned<List<Effect>> effects) { }

    public record Tnt(EntityState entity, Revisioned<Integer> fuseTicks, float height) { }
}
