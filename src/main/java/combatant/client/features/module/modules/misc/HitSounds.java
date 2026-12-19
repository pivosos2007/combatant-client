/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.misc;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanGroupValue;
import java.util.List;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import combatant.client.config.DisableSettingI18n;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.relations.CategoryRules;
import combatant.client.features.relations.CategoryType;
import combatant.client.features.relations.EntityFilters;
import combatant.client.util.sound.SoundAsset;
import combatant.client.util.sound.SoundCatalog;
import combatant.client.util.sound.SoundKey;
import combatant.client.util.sound.SoundOptions;

@ModuleInfo(
        id = "hitsounds",
        displayName = "HitSounds",
        category = ModuleCategory.MISC, subcategory = ModuleSubcategory.CLIENT,
        description = "module.hitsounds.description")
public class HitSounds extends Module {
    private static final BooleanGroupValue.Member OPTION_PLAYERS = BooleanGroupValue.Member.of("players", true);
    private static final BooleanGroupValue.Member OPTION_ENTITIES = BooleanGroupValue.Member.of("entities", true);

    private static final String SETTING_SOURCES = "sources";
    private static final String SETTING_VOLUME = "volume";
    private static final String SETTING_DEFAULT_SOUND = "default_sound";
    private static final String SETTING_GROUP_OVERRIDES = "group_overrides";
    private static final String SETTING_FRIEND_SOUND = "friend_sound";
    private static final String SETTING_ENEMY_SOUND = "enemy_sound";
    private static final String SETTING_STAFF_SOUND = "staff_sound";
    private static final String SETTING_ENTITY_SOUND = "entity_sound";
    private static final String SETTING_OVERRIDE_IGNORED = "override_ignored";
    private static final String SETTING_IGNORED_ENTITY_SOUND = "ignored_entity_sound";

    @SettingId(SETTING_SOURCES) private final BooleanGroupValue sources = new BooleanGroupValue("hitsounds_sources", List.of(OPTION_PLAYERS, OPTION_ENTITIES));
    @SettingId(SETTING_VOLUME) private final NumberValue<Float> volumeValue =
            new NumberValue<Float>("hitsounds_volume", 1.0f, 0.0f, 1.0f);
    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_DEFAULT_SOUND) private final EnumValue<SoundType> playersSound = new EnumValue<>("hitsounds_players_sound", SoundType.BELL, SoundType.values());
    @SettingId(SETTING_GROUP_OVERRIDES) private final BooleanValue groupsEnabled =
            new BooleanValue("hitsounds_groups_enabled", true);
    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_FRIEND_SOUND) private final EnumValue<SoundType> friendSound = new EnumValue<>("hitsounds_friend_sound", SoundType.BUBBLE, SoundType.values());
    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_ENEMY_SOUND) private final EnumValue<SoundType> enemySound = new EnumValue<>("hitsounds_enemy_sound", SoundType.CRITICAL, SoundType.values());
    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_STAFF_SOUND) private final EnumValue<SoundType> staffSound = new EnumValue<>("hitsounds_staff_sound", SoundType.CRIME, SoundType.values());

    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_ENTITY_SOUND) private final EnumValue<SoundType> entitiesSound = new EnumValue<>("hitsounds_entities_sound", SoundType.BONK, SoundType.values());
    @SettingId(SETTING_OVERRIDE_IGNORED) private final BooleanValue entitiesOverrideIgnored =
            new BooleanValue("hitsounds_entities_override_ignored", false);
    @DisableSettingI18n(name = false, options = true)
    @SettingId(SETTING_IGNORED_ENTITY_SOUND) private final EnumValue<SoundType> entitiesIgnoredSound = new EnumValue<>("hitsounds_entities_ignored_sound", SoundType.BUBBLE, SoundType.values());

    public void handleHit(Entity target) {
        if (!isEnabled() || target == null) return;

        if (target instanceof Player p) {
            if (!sources.get(OPTION_PLAYERS)) return;
            playForPlayer(p);
        } else {
            if (!sources.get(OPTION_ENTITIES)) return;
            playForEntity(target);
        }
    }


    private void playForPlayer(Player p) {
        if (!groupsEnabled.get()) {
            playSoundKey(playersSound.get());
            return;
        }

        CategoryType type = CategoryRules.determine(p.getGameProfile().name());
        switch (type) {
            case FRIEND -> playSoundKey(friendSound.get());
            case BEDWARS_SELF -> playSoundKey(friendSound.get());
            case ENEMY -> playSoundKey(enemySound.get());
            case BEDWARS_ENEMY -> playSoundKey(enemySound.get());
            case STAFF -> playSoundKey(staffSound.get());
            default -> playSoundKey(playersSound.get());
        }
    }

    private void playForEntity(Entity e) {
        if (entitiesOverrideIgnored.get()) {
            var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            if (id != null && EntityFilters.get().isMarkedEntity(id.toString())) {
                playSoundKey(entitiesIgnoredSound.get());
                return;
            }
        }
        playSoundKey(entitiesSound.get());
    }

    private void playSoundKey(SoundType key) {
        if (key == null) return;
        double vol = Math.min(1.0, volumeValue.get());
        key.play(SoundOptions.gain(vol));
    }

    @SoundCatalog(namespace = "combatant", root = "sounds/hitsounds", idPrefix = "hitsounds")
    private enum SoundType implements EnumValue.IdProvider, SoundKey {
        @SoundAsset("bell.wav")
        BELL("bell"),
        @SoundAsset("bonk.wav")
        BONK("bonk"),
        @SoundAsset("bubble.wav")
        BUBBLE("bubble"),
        @SoundAsset("crime.wav")
        CRIME("crime"),
        @SoundAsset("critical.wav")
        CRITICAL("critical");

        private final String id;

        SoundType(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }
}
