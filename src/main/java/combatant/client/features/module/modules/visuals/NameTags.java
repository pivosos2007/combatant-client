/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.config.CommonSetting;
import combatant.client.config.SettingId;
import combatant.client.render.engine.text.TextRole;
import combatant.client.render.engine.hud.HudRenderContributions;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.config.SettingDef;
import combatant.client.config.values.*;
import combatant.client.render.engine.hud.HudRenderSpace;
import combatant.client.features.module.*;
import combatant.client.features.module.Module;
import combatant.client.features.module.modules.combat.PvpCooldowns;
import combatant.client.features.relations.CategoryService;
import combatant.client.features.relations.PlayerRelations;
import combatant.client.mixininterface.IEntity;
import combatant.client.render.engine.RenderState;
import combatant.client.runtime.animation.easing.Easing;
import combatant.client.runtime.animation.interpolation.ScalarInterpolation;
import combatant.client.util.FastFps;
import combatant.client.render.engine.color.RenderColor;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.Renderer3D;
import combatant.client.render.engine.renderer.RenderWarpStack;
import combatant.client.render.engine.renderer.ui.ItemBatchRenderer;
import combatant.client.render.engine.renderer.ui.context.UiDrawContext;
import combatant.client.render.engine.renderer.ui.primitive.UiBoxComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiItemComponent;
import combatant.client.render.engine.renderer.ui.primitive.UiRectComponent;
import combatant.client.render.engine.text.BuiltinFontCatalog;
import combatant.client.render.engine.text.Fonts;
import combatant.client.render.engine.text.LanguageFallbackTextRenderer;
import combatant.client.render.engine.text.RuntimeTextLayout;
import combatant.client.render.engine.text.TextRenderer;
import combatant.client.render.engine.text.WorldTextRenderer;
import combatant.client.render.engine.world.WorldRenderContributions;
import combatant.client.render.engine.world.WorldBillboardRenderer;
import combatant.client.render.engine.world.WorldUiPresentationService;
import combatant.client.render.helpers.*;
import combatant.client.util.item.EnchantMeta;
import combatant.client.util.item.EnchantRegistry;
import combatant.client.util.item.EnchantUtil;
import combatant.client.util.item.IllegalItemUtil;
import combatant.client.util.item.RarityColorUtil;
import combatant.client.util.item.TopEnchantUtil;
import combatant.client.util.player.HealthColor;
import combatant.client.util.player.PlayerHealthResolver;
import combatant.client.util.player.PlayerSkinResolver;
import combatant.client.util.player.effect.StatusEffectTracker;
import combatant.client.util.player.effect.StatusEffectView;
import combatant.client.util.pvp.CooldownRegistry;
import combatant.client.util.pvp.ItemCooldownSnapshot;
import combatant.client.util.pvp.PvpTargetState;
import combatant.client.util.pvp.opponents.OpponentCooldownManager;
import combatant.client.util.pvp.opponents.TotemPopCounter;
import combatant.client.util.pvp.opponents.TotemPopSnapshot;
import combatant.client.util.text.LegacyTextUtil;
import combatant.client.util.text.TextRenderUtil;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.data.AtlasIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

@ModuleInfo(id = "nametags", displayName = "NameTags", aliases = {"nametag", "tags", "names"}, category = ModuleCategory.VISUALS, subcategory = ModuleSubcategory.ESP,
        description = "module.nametags.description")
@HudPlacement(value = HudAnchor.AFTER_MISC_OVERLAYS, space = HudRenderSpace.UNSCALED_LOGICAL)
public class NameTags extends Module implements WorldRenderContributions.Billboard, HudRenderContributions.Contributor, HudRenderContributions.Foreground {
    private static final BooleanGroupValue.Member OPTION_SHOW_NAMEPLATE = BooleanGroupValue.Member.of("Show nameplate", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_HEALTH = BooleanGroupValue.Member.of("Show health", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_DISTANCE = BooleanGroupValue.Member.of("Show distance", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_ARMOR_ROW = BooleanGroupValue.Member.of("Show armor row", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_MAIN_HAND = BooleanGroupValue.Member.of("Show main hand", true);
    private static final BooleanGroupValue.Member OPTION_ITEM_DURABILITY_BAR = BooleanGroupValue.Member.of("Item durability bar", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_EFFECTS = BooleanGroupValue.Member.of("Show effects", true);
    private static final BooleanGroupValue.Member OPTION_SHOW_SELF_IN_3RD_PERSON = BooleanGroupValue.Member.of("Show self in 3rd person", false);
    private static final BooleanGroupValue.Member OPTION_NAMEPLATE = BooleanGroupValue.Member.of("nameplate", true);
    private static final BooleanGroupValue.Member OPTION_SLOTS = BooleanGroupValue.Member.of("slots", true);
    private static final BooleanGroupValue.Member OPTION_EFFECTS = BooleanGroupValue.Member.of("effects", true);
    private static final BooleanGroupValue.Member OPTION_TAB_NAMES = BooleanGroupValue.Member.of("Tab names", false);
    private static final BooleanGroupValue.Member OPTION_PING = BooleanGroupValue.Member.of("Ping", false);
    private static final BooleanGroupValue.Member OPTION_PROTECTION = BooleanGroupValue.Member.of("protection", true);
    private static final BooleanGroupValue.Member OPTION_FIRE_PROTECTION = BooleanGroupValue.Member.of("fire_protection", false);
    private static final BooleanGroupValue.Member OPTION_FEATHER_FALLING = BooleanGroupValue.Member.of("feather_falling", false);
    private static final BooleanGroupValue.Member OPTION_BLAST_PROTECTION = BooleanGroupValue.Member.of("blast_protection", false);
    private static final BooleanGroupValue.Member OPTION_PROJECTILE_PROTECTION = BooleanGroupValue.Member.of("projectile_protection", false);
    private static final BooleanGroupValue.Member OPTION_RESPIRATION = BooleanGroupValue.Member.of("respiration", false);
    private static final BooleanGroupValue.Member OPTION_AQUA_AFFINITY = BooleanGroupValue.Member.of("aqua_affinity", false);
    private static final BooleanGroupValue.Member OPTION_THORNS = BooleanGroupValue.Member.of("thorns", true);
    private static final BooleanGroupValue.Member OPTION_DEPTH_STRIDER = BooleanGroupValue.Member.of("depth_strider", false);
    private static final BooleanGroupValue.Member OPTION_FROST_WALKER = BooleanGroupValue.Member.of("frost_walker", false);
    private static final BooleanGroupValue.Member OPTION_SOUL_SPEED = BooleanGroupValue.Member.of("soul_speed", false);
    private static final BooleanGroupValue.Member OPTION_SWIFT_SNEAK = BooleanGroupValue.Member.of("swift_sneak", false);
    private static final BooleanGroupValue.Member OPTION_SHARPNESS = BooleanGroupValue.Member.of("sharpness", true);
    private static final BooleanGroupValue.Member OPTION_SMITE = BooleanGroupValue.Member.of("smite", false);
    private static final BooleanGroupValue.Member OPTION_BANE_OF_ARTHROPODS = BooleanGroupValue.Member.of("bane_of_arthropods", false);
    private static final BooleanGroupValue.Member OPTION_KNOCKBACK = BooleanGroupValue.Member.of("knockback", true);
    private static final BooleanGroupValue.Member OPTION_FIRE_ASPECT = BooleanGroupValue.Member.of("fire_aspect", true);
    private static final BooleanGroupValue.Member OPTION_LOOTING = BooleanGroupValue.Member.of("looting", true);
    private static final BooleanGroupValue.Member OPTION_SWEEPING_EDGE = BooleanGroupValue.Member.of("sweeping_edge", false);
    private static final BooleanGroupValue.Member OPTION_EFFICIENCY = BooleanGroupValue.Member.of("efficiency", true);
    private static final BooleanGroupValue.Member OPTION_SILK_TOUCH = BooleanGroupValue.Member.of("silk_touch", true);
    private static final BooleanGroupValue.Member OPTION_FORTUNE = BooleanGroupValue.Member.of("fortune", true);
    private static final BooleanGroupValue.Member OPTION_POWER = BooleanGroupValue.Member.of("power", true);
    private static final BooleanGroupValue.Member OPTION_PUNCH = BooleanGroupValue.Member.of("punch", true);
    private static final BooleanGroupValue.Member OPTION_FLAME = BooleanGroupValue.Member.of("flame", false);
    private static final BooleanGroupValue.Member OPTION_INFINITY = BooleanGroupValue.Member.of("infinity", false);
    private static final BooleanGroupValue.Member OPTION_LUCK_OF_THE_SEA = BooleanGroupValue.Member.of("luck_of_the_sea", false);
    private static final BooleanGroupValue.Member OPTION_LURE = BooleanGroupValue.Member.of("lure", false);
    private static final BooleanGroupValue.Member OPTION_LOYALTY = BooleanGroupValue.Member.of("loyalty", false);
    private static final BooleanGroupValue.Member OPTION_IMPALING = BooleanGroupValue.Member.of("impaling", false);
    private static final BooleanGroupValue.Member OPTION_RIPTIDE = BooleanGroupValue.Member.of("riptide", false);
    private static final BooleanGroupValue.Member OPTION_CHANNELING = BooleanGroupValue.Member.of("channeling", false);
    private static final BooleanGroupValue.Member OPTION_MULTISHOT = BooleanGroupValue.Member.of("multishot", false);
    private static final BooleanGroupValue.Member OPTION_QUICK_CHARGE = BooleanGroupValue.Member.of("quick_charge", false);
    private static final BooleanGroupValue.Member OPTION_PIERCING = BooleanGroupValue.Member.of("piercing", true);
    private static final BooleanGroupValue.Member OPTION_DENSITY = BooleanGroupValue.Member.of("density", true);
    private static final BooleanGroupValue.Member OPTION_BREACH = BooleanGroupValue.Member.of("breach", false);
    private static final BooleanGroupValue.Member OPTION_WIND_BURST = BooleanGroupValue.Member.of("wind_burst", true);
    private static final BooleanGroupValue.Member OPTION_MENDING = BooleanGroupValue.Member.of("mending", false);
    private static final BooleanGroupValue.Member OPTION_UNBREAKING = BooleanGroupValue.Member.of("unbreaking", false);
    private static final BooleanGroupValue.Member OPTION_VANISHING_CURSE = BooleanGroupValue.Member.of("vanishing_curse", false);
    private static final BooleanGroupValue.Member OPTION_LUNGE = BooleanGroupValue.Member.of("lunge", true);

    // Screen-space geometry is authored directly in UNSCALED_LOGICAL units.
    // No GUI-scale/framebuffer multipliers belong in the feature code.
    // rich_src is used only as a visual reference. Its 2x presentation has already
    // been baked into these direct logical-unit constants; there is no runtime GUI-scale math.
    private static final float RICH_TEXT_LOGICAL_HEIGHT = 20.0f;
    private static final float NAMEPLATE_SCALE = 1.06f;
    private static final float SMALL_TEXT_SCALE = 0.88f;

    private static final int ICON_SIZE = 24;
    private static final int ICON_GAP = 5;
    private static final int EQUIP_ICON_SIZE = 28;
    private static final int EQUIP_ICON_GAP = 6;
    private static final int EFFECT_LINE_HEIGHT = 26;
    private static final int EFFECT_X_OFFSET = 6;
    private static final int EFFECT_LEVEL_COLOR = 0xFFBFC6D1;
    private static final int EFFECT_ROW_GAP = 10;
    private static final int EFFECT_ROW_ICON_GAP = 8;
    private static final int EFFECT_ROW_TEXT_GAP = 4;
    private static final int EFFECT_ROW_LEVEL_GAP = 3;
    private static final int EFFECT_ROW_TIME_GAP = 2;
    private static final float EFFECT_ROW_SCALE = 1.15f;

    private static final float NAMEPLATE_PAD_X = 4.4f;
    private static final float NAMEPLATE_PAD_Y = 1.65f;
    private static final float MATTE_NAMEPLATE_RADIUS = 4.4f;
    private static final float MATTE_HEAD_MIN_SIZE = 18.0f;
    private static final float MATTE_HEAD_DIVIDER_GAP = 4.4f;
    private static final float MATTE_HEAD_DIVIDER_WIDTH = 1.1f;
    private static final float MATTE_HEAD_TEXT_GAP = 4.4f;
    private static final float TOTEM_BADGE_GAP = 4.4f;
    private static final float TOTEM_BADGE_DIVIDER_WIDTH = 1.1f;
    private static final float TOTEM_BADGE_DIVIDER_GAP = 4.4f;
    private static final float TOTEM_BADGE_MIN_WIDTH = 24.0f;
    private static final float TOTEM_BADGE_PAD_X = 4.0f;
    private static final float TOTEM_BADGE_ICON_SIZE = 18.0f;
    private static final float TOTEM_BADGE_TEXT_GAP = 3.3f;
    private static final float TOTEM_BADGE_TEXT_SCALE = NAMEPLATE_SCALE;
    private static final float TOTEM_BADGE_ANIM_SPEED = 10.0f;
    private static final float ENCHANT_TEXT_MIN_GAP = 2.0f;
    private static final double ENCHANT_OUTLINE_OFFSET = 1.0;
    private static final float NAMEPLATE_OUTLINE_RADIUS = 0.75f;
    private static final float ENCHANT_OUTLINE_ALPHA = 1.0f;
    private static final int ENCHANT_NAME_MAX_CODEPOINTS = 2;
    private static final WorldUiPresentationService.Policy WORLD_PRESENTATION_POLICY =
            WorldUiPresentationService.Policy.defaults();
    private static final int DIST_TEXT_GAP = 5;
    private static final int PING_TEXT_GAP = 5;
    private static final int STATIC_HP_COLOR = 0xFFFF5555;
    private static final int HEALTH_LAYOUT_CACHE_LIMIT = 256;
    private static final int INFO_COLOR_DEFAULT = 0xFFFF8A8A;
    private static final int EFFECT_LEVEL_STACK_COLOR = 0xFFFF4444;
    private static final int EFFECT_TIME_COLOR = 0xFFCCCCCC;
    private static final int OPP_TIME_COLOR = 0xFFFFFFFF;
    private static final int OPP_TIME_COLOR_GRACE = 0xFF4DA6FF;
    private static final int OPP_STACK_Y_OFFSET = 10;
    private static final int OPPONENT_DISTANCE = 80;
    private static final int EFFECT_CACHE_TICKS = 4;
    private static final int ENCHANT_CACHE_TICKS = 2;
    private static final ItemStack[] EMPTY_SLOTS = new ItemStack[0];
    private static ItemStack totemBadgeStack;

    private static ItemStack totemBadgeStack() {
        if (totemBadgeStack == null || totemBadgeStack.isEmpty()) {
            totemBadgeStack = new ItemStack(Items.TOTEM_OF_UNDYING);
        }
        return totemBadgeStack;
    }
    private static final String SETTING_TOGGLES = "toggles";
    private static final String SETTING_DURABILITY_START = "durability_start_percent";
    private static final String SETTING_LIMIT_DISTANCE = "limit_distance";
    private static final String SETTING_DISTANCE_TOGGLES = "distance_toggles";
    private static final String SETTING_NAMEPLATE_CUTOFF = "nameplate_cutoff";
    private static final String SETTING_SLOTS_CUTOFF = "slots_cutoff";
    private static final String SETTING_EFFECTS_CUTOFF = "effects_cutoff";
    private static final String SETTING_ARMOR_ENCHANTS = "armor_enchants";
    private static final String SETTING_MELEE_ENCHANTS = "melee_enchants";
    private static final String SETTING_TOOLS_ENCHANTS = "tools_enchants";
    private static final String SETTING_BOW_ENCHANTS = "bow_enchants";
    private static final String SETTING_FISHING_ENCHANTS = "fishing_enchants";
    private static final String SETTING_TRIDENT_ENCHANTS = "trident_enchants";
    private static final String SETTING_CROSSBOW_ENCHANTS = "crossbow_enchants";
    private static final String SETTING_MACE_ENCHANTS = "mace_enchants";
    private static final String SETTING_OTHER_ENCHANTS = "other_enchants";
    private static final String SETTING_ILLEGAL_ENCHANT_COLOR = "illegal_enchant_color";
    private static final String SETTING_ILLEGAL_ENCHANTS_ALWAYS = "illegal_enchants_always";
    private static final String SETTING_TOP_ENCHANT_COLOR = "top_enchant_color";
    private static final String SETTING_TOP_ENCHANT_IGNORE_LIST = "top_enchant_ignore_list";
    private static final String SETTING_DEFAULT_NAME_COLOR = "default_name_color";
    private static final String SETTING_FRIEND_NAME_COLOR = "friend_name_color";
    private static final String SETTING_ENEMY_NAME_COLOR = "enemy_name_color";
    private static final String SETTING_STAFF_NAME_COLOR = "staff_name_color";
    private static final String SETTING_HP_DECIMALS = "hp_decimals";
    private static final String SETTING_HP_COLOR_MODE = "hp_color_mode";
    private static final String SETTING_NAMEPLATE_ALPHA = "nameplate_alpha";
    private static final String SETTING_PRESENTATION_MODE = "presentation_mode";
    private static final String SETTING_WORLD_SIZE = "world_size";
    private static final String SETTING_DYNAMIC_WORLD_SCALE = "dynamic_world_scale";
    private static final String SETTING_DYNAMIC_WORLD_SCALE_COEFFICIENT = "dynamic_world_scale_coefficient";
    private static final String SETTING_PLAYER_HEAD = "player_head";
    private static final String SETTING_NAMEPLATE_EXTRAS = "nameplate_extras";

    private static final double ESP_REFERENCE_TOP_OFFSET = 0.18;
    private static final float FRAME_CONTENT_GAP = 3.5f;
    private static final float EQUIPMENT_TO_NAMEPLATE_GAP = 5.0f;
    private static final int REFERENCE_BACKDROP_ALPHA = 148;
    private static final int REFERENCE_BACKDROP_RGB = 0x000000;
    private static final int REFERENCE_DIVIDER_RGB = 0xFFFFFF;
    private static final int REFERENCE_DIVIDER_ALPHA = 72;
    private static final float MAIN_HAND_PAD_X = 4.4f;
    private static final float MAIN_HAND_PAD_Y = 1.65f;
    private static final float MAIN_HAND_ICON_SIZE = 18.0f;
    private static final float MAIN_HAND_ICON_GAP = 4.4f;
    private static final float MAIN_HAND_TEXT_SCALE = NAMEPLATE_SCALE;
    private static final float MAIN_HAND_RADIUS = 4.4f;
    private static final String SETTING_OPPONENT_APPLE_COOLDOWNS = "opponent_apple_cooldowns";
    private static final String SETTING_PVP_PREFIX = "pvp_prefix";
    private static final String SETTING_PVP_PREFIX_COLOR = "pvp_prefix_color";
    private final Minecraft mc = Minecraft.getInstance();
    private final ItemIdSetValue topIgnore = TopEnchantUtil.ignoreValue();
    private final List<RenderEntry> renderQueue = new ArrayList<>();
    private static final Comparator<WorldRenderEntry> WORLD_QUEUE_FAR_FIRST =
            Comparator.comparingDouble(WorldRenderEntry::distance).reversed();
    private final List<WorldRenderEntry> worldRenderQueue = new ArrayList<>();
    private final List<ItemBatchRenderer.WorldItemRow> worldItemRows = new ArrayList<>();
    private final List<Player> playerBuffer = new ArrayList<>();
    private final Map<UUID, ItemStack[]> slotCache = new HashMap<>();
    private final Map<UUID, EffectCache> effectCache = new HashMap<>();
    private final Map<UUID, EnchantCache> enchantCache = new HashMap<>();
    private final Map<UUID, LabelCacheEntry> labelCache = new HashMap<>();
    private final Map<HealthLayoutKey, NameTagHealthLayout> healthLayoutCache = new HashMap<>();
    private final Map<UUID, Float> totemPopAnimations = new HashMap<>();
    private final Map<UUID, Integer> totemPopLastCounts = new HashMap<>();
    private final HashSet<UUID> seenIds = new HashSet<>();
    @SettingId(SETTING_TOGGLES) private final BooleanGroupValue toggles = new BooleanGroupValue("nameTagsToggles", List.of(OPTION_SHOW_NAMEPLATE, OPTION_SHOW_HEALTH, OPTION_SHOW_DISTANCE, OPTION_SHOW_ARMOR_ROW, OPTION_SHOW_MAIN_HAND, OPTION_ITEM_DURABILITY_BAR, OPTION_SHOW_EFFECTS, OPTION_SHOW_SELF_IN_3RD_PERSON));
    @SettingId(SETTING_DURABILITY_START) private final NumberValue<Integer> durabilityStartPercent =
            new NumberValue<Integer>("nameTagsDurabilityStartPercent", 99, 0, 100).visibleWhen(() -> toggles.get(OPTION_ITEM_DURABILITY_BAR));
    @SettingId(SETTING_LIMIT_DISTANCE) private final BooleanValue limitDistance =
            new BooleanValue("nameTagsLimitDistance", false).visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE) || toggles.get(OPTION_SHOW_MAIN_HAND)
                            || toggles.get(OPTION_SHOW_ARMOR_ROW) || toggles.get(OPTION_SHOW_EFFECTS));
    @SettingId(SETTING_DISTANCE_TOGGLES) private final BooleanGroupValue distanceToggles =
            new BooleanGroupValue("nameTagsDistanceToggles", List.of(OPTION_NAMEPLATE, OPTION_SLOTS, OPTION_EFFECTS)).visibleWhen(() -> limitDistance.get() && (toggles.get(OPTION_SHOW_NAMEPLATE) || toggles.get(OPTION_SHOW_MAIN_HAND)
                    || toggles.get(OPTION_SHOW_ARMOR_ROW) || toggles.get(OPTION_SHOW_EFFECTS)));
    @SettingId(SETTING_NAMEPLATE_CUTOFF) private final NumberValue<Integer> plateDistance =
            new NumberValue<Integer>("nameTagsPlateDistance", 80, 5, 256).visibleWhen(() -> usesDistanceCutoff(OPTION_NAMEPLATE) && (toggles.get(OPTION_SHOW_NAMEPLATE) || toggles.get(OPTION_SHOW_MAIN_HAND)));
    @SettingId(SETTING_SLOTS_CUTOFF) private final NumberValue<Integer> slotsDistance =
            new NumberValue<Integer>("nameTagsSlotsDistance", 70, 5, 256).visibleWhen(() -> usesDistanceCutoff(OPTION_SLOTS) && toggles.get(OPTION_SHOW_ARMOR_ROW));
    @SettingId(SETTING_EFFECTS_CUTOFF) private final NumberValue<Integer> effectsDistance =
            new NumberValue<Integer>("nameTagsEffectsDistance", 90, 5, 256).visibleWhen(() -> usesDistanceCutoff(OPTION_EFFECTS) && toggles.get(OPTION_SHOW_EFFECTS));
    @SettingId(SETTING_NAMEPLATE_ALPHA) private final NumberValue<Integer> nameplateAlpha =
            new NumberValue<Integer>("nameTagsNameplateAlpha", REFERENCE_BACKDROP_ALPHA, 0, 255).visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE));
    @SettingId(SETTING_PRESENTATION_MODE) private final EnumValue<PresentationMode> presentationMode =
            new EnumValue<>("nameTagsPresentationMode", PresentationMode.HYBRID, PresentationMode.values());
    @SettingId(SETTING_WORLD_SIZE) private final NumberValue<Float> worldSize =
            new NumberValue<Float>("nameTagsWorldSize", 0.72f, 0.35f, 1.50f).visibleWhen(() -> presentationMode.get() != PresentationMode.TWO_D);
    @SettingId(SETTING_DYNAMIC_WORLD_SCALE) private final BooleanValue dynamicWorldScale =
            new BooleanValue("nameTagsDynamicWorldScale", true).visibleWhen(() -> presentationMode.get() != PresentationMode.TWO_D);
    @SettingId(SETTING_DYNAMIC_WORLD_SCALE_COEFFICIENT) private final NumberValue<Float> dynamicWorldScaleCoefficient =
            new NumberValue<Float>("nameTagsDynamicWorldScaleCoefficient", 0.25f, 0.0f, 1.0f).visibleWhen(() -> presentationMode.get() != PresentationMode.TWO_D && dynamicWorldScale.get());
    @SettingId(SETTING_PLAYER_HEAD) private final BooleanValue playerHead =
            new BooleanValue("nameTagsPlayerHead", false).visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE));
    @SettingId(SETTING_NAMEPLATE_EXTRAS) private final BooleanGroupValue nameplateExtras = new BooleanGroupValue("nameTagsNameplateExtras", List.of(OPTION_TAB_NAMES, OPTION_PING)).visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE));
    @SettingId(SETTING_ARMOR_ENCHANTS) private final BooleanGroupValue enchantArmor = new BooleanGroupValue("nameTagsEnchantArmor", List.of(OPTION_PROTECTION, OPTION_FIRE_PROTECTION, OPTION_FEATHER_FALLING, OPTION_BLAST_PROTECTION, OPTION_PROJECTILE_PROTECTION, OPTION_RESPIRATION, OPTION_AQUA_AFFINITY, OPTION_THORNS, OPTION_DEPTH_STRIDER, OPTION_FROST_WALKER, OPTION_SOUL_SPEED, OPTION_SWIFT_SNEAK));
    @SettingId(SETTING_MELEE_ENCHANTS) private final BooleanGroupValue enchantMelee = new BooleanGroupValue("nameTagsEnchantMelee", List.of(OPTION_SHARPNESS, OPTION_SMITE, OPTION_BANE_OF_ARTHROPODS, OPTION_KNOCKBACK, OPTION_FIRE_ASPECT, OPTION_LOOTING, OPTION_SWEEPING_EDGE));
    @SettingId(SETTING_TOOLS_ENCHANTS) private final BooleanGroupValue enchantTools = new BooleanGroupValue("nameTagsEnchantTools", List.of(OPTION_EFFICIENCY, OPTION_SILK_TOUCH, OPTION_FORTUNE));
    @SettingId(SETTING_BOW_ENCHANTS) private final BooleanGroupValue enchantBow = new BooleanGroupValue("nameTagsEnchantBow", List.of(OPTION_POWER, OPTION_PUNCH, OPTION_FLAME, OPTION_INFINITY));
    @SettingId(SETTING_FISHING_ENCHANTS) private final BooleanGroupValue enchantFishing = new BooleanGroupValue("nameTagsEnchantFishing", List.of(OPTION_LUCK_OF_THE_SEA, OPTION_LURE));
    @SettingId(SETTING_TRIDENT_ENCHANTS) private final BooleanGroupValue enchantTrident = new BooleanGroupValue("nameTagsEnchantTrident", List.of(OPTION_LOYALTY, OPTION_IMPALING, OPTION_RIPTIDE, OPTION_CHANNELING));
    @SettingId(SETTING_CROSSBOW_ENCHANTS) private final BooleanGroupValue enchantCrossbow = new BooleanGroupValue("nameTagsEnchantCrossbow", List.of(OPTION_MULTISHOT, OPTION_QUICK_CHARGE, OPTION_PIERCING));
    @SettingId(SETTING_MACE_ENCHANTS) private final BooleanGroupValue enchantMace = new BooleanGroupValue("nameTagsEnchantMace", List.of(OPTION_DENSITY, OPTION_BREACH, OPTION_WIND_BURST));
    @SettingId(SETTING_OTHER_ENCHANTS) private final BooleanGroupValue enchantOther = new BooleanGroupValue("nameTagsEnchantOther", List.of(OPTION_MENDING, OPTION_UNBREAKING, OPTION_VANISHING_CURSE, OPTION_LUNGE));
    @SettingId(SETTING_ILLEGAL_ENCHANTS_ALWAYS) private final BooleanValue illegalEnchantsAlways = new BooleanValue("nameTagsIllegalEnchantsAlways", true);
    @SettingId(SETTING_OPPONENT_APPLE_COOLDOWNS) private final BooleanValue opponentAppleCooldowns = new BooleanValue("nameTagsOpponentAppleCooldowns", true);
    @CommonSetting("totem_pop.counter")
    private final BooleanValue totemPopCounter = TotemPopCounter.enabledValue();
    @CommonSetting("totem_pop.reset_seconds")
    private final NumberValue<Integer> totemPopResetSeconds = TotemPopCounter.resetAfterSecondsValue();
    @SettingId(SETTING_PVP_PREFIX) private final BooleanValue pvpPrefix = new BooleanValue("nameTagsPvpPrefix", false);
    @SettingId(SETTING_PVP_PREFIX_COLOR) private final RGBColorValue pvpPrefixColor =
            new RGBColorValue("nameTagsPvpPrefixColor", "#FF0000").visibleWhen(pvpPrefix::get);
    @SettingId(SETTING_HP_DECIMALS) private final BooleanValue hpDecimals =
            new BooleanValue("nameTagsHpDecimals", false).visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE) && toggles.get(OPTION_SHOW_HEALTH));
    @SettingId(SETTING_HP_COLOR_MODE) private final ModeValue hpColorMode =
            new ModeValue("nameTagsHpColorMode", "Gradient", "Static", "Gradient").visibleWhen(() -> toggles.get(OPTION_SHOW_NAMEPLATE) && toggles.get(OPTION_SHOW_HEALTH));
    private transient TextRenderer cachedNameTr;
    private transient TextRenderer cachedHpTr;
    private transient TextRenderer cachedHeartTr;
    private transient TextRenderer cachedLevelTr;
    private transient TextRenderer cachedTimeTr;
    private transient float foregroundAlpha = 1.0f;

    {
        getSettingDefs();
        setting(SettingDef.bool(totemPopCounter));
        setting(SettingDef.number(totemPopResetSeconds)
                .visibleWhen(totemPopCounter::get));
        setting(SettingDef.colorNoAlpha(SETTING_ILLEGAL_ENCHANT_COLOR, IllegalItemUtil.illegalColorValue()));
        setting(SettingDef.colorNoAlpha(SETTING_TOP_ENCHANT_COLOR, TopEnchantUtil.topColorValue()));
        setting(SettingDef.textList(SETTING_TOP_ENCHANT_IGNORE_LIST, topIgnore, PickerMode.ENCHANTMENTS));
    }

    private static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | (alpha << 24);
    }

    private static int clampAlpha(int a) {
        if (a < 0) return 0;
        if (a > 255) return 255;
        return a;
    }

    private static int equipmentSignature(ItemStack[] slots) {
        if (slots == null || slots.length == 0) return 1;
        int hash = 1;
        for (ItemStack stack : slots) {
            hash = 31 * hash + itemSignature(stack);
        }
        return hash;
    }

    private static int itemSignature(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        int hash = 17;
        hash = 31 * hash + Item.getId(stack.getItem());
        hash = 31 * hash + stack.getCount();
        hash = 31 * hash + stack.getDamageValue();
        hash = 31 * hash + stack.getComponents().hashCode();
        return hash;
    }

    private static int scaleRow(int value) {
        return Math.round(value * EFFECT_ROW_SCALE);
    }

    private static int equipIconSize() {
        return EQUIP_ICON_SIZE;
    }

    private static int equipIconGap() {
        return EQUIP_ICON_GAP;
    }

    private static int resolvePingColor(int ping) {
        if (ping < 0) {
            return 0xFFD0D0D0;
        }
        if (ping <= 70) {
            return 0xFF55FF55;
        }
        if (ping >= 200) {
            return 0xFFFF5555;
        }

        if (ping <= 135) {
            float t = (ping - 70.0f) / 65.0f;
            return mixColor(0xFF55FF55, 0xFFFFFF55, t);
        }

        float t = (ping - 135.0f) / 65.0f;
        return mixColor(0xFFFFFF55, 0xFFFF5555, t);
    }

    private static int mixColor(int start, int end, float t) {
        t = Math.clamp(t, 0.0f, 1.0f);
        int sa = (start >>> 24) & 0xFF;
        int sr = (start >>> 16) & 0xFF;
        int sg = (start >>> 8) & 0xFF;
        int sb = start & 0xFF;
        int ea = (end >>> 24) & 0xFF;
        int er = (end >>> 16) & 0xFF;
        int eg = (end >>> 8) & 0xFF;
        int eb = end & 0xFF;
        int a = (int) (sa + (ea - sa) * t + 0.5f);
        int r = (int) (sr + (er - sr) * t + 0.5f);
        int g = (int) (sg + (eg - sg) * t + 0.5f);
        int b = (int) (sb + (eb - sb) * t + 0.5f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static boolean beginTextRenderer(TextRenderer textRenderer, double scale) {
        if (textRenderer == null || textRenderer.isBuilding()) return false;
        textRenderer.begin(scale);
        return true;
    }

    private static void endTextRenderer(TextRenderer textRenderer, boolean started) {
        if (!started || textRenderer == null || !textRenderer.isBuilding()) return;
        textRenderer.end();
    }

    private static boolean hasOpponentCooldowns(UUID playerId) {
        if (playerId == null) return false;
        for (Item item : CooldownRegistry.trackedItems()) {
            if (OpponentCooldownManager.snapshot(playerId, item).visible()) {
                return true;
            }
        }
        return false;
    }

    private static String secondsTextInt(float secondsLeft) {
        int sec = Math.max(0, (int) Math.ceil(secondsLeft));
        return String.valueOf(sec);
    }

    private static boolean pushNameplateScissor(NameplateLayout layout) {
        if (layout == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return false;

        int sw = mc.getWindow().getScreenWidth();
        int sh = mc.getWindow().getScreenHeight();

        int x1 = Math.max(0, (int) Math.floor(layout.bgX()));
        int y1 = Math.max(0, (int) Math.floor(layout.bgY()));
        int x2 = Math.min(sw, (int) Math.ceil(layout.bgX() + layout.bgW()));
        int y2 = Math.min(sh, (int) Math.ceil(layout.bgY() + layout.bgH()));

        if (x2 <= x1 || y2 <= y1) return false;
        return ScissorFunction.pushRawRect(x1, y1, x2, y2);
    }

    private static int computeOpponentStackX(NameplateLayout layout, int centerX) {
        if (layout != null) {
            return (int) Math.ceil(layout.bgX() + layout.bgW()) + EFFECT_X_OFFSET;
        }
        return centerX + (ICON_SIZE + ICON_GAP) * 2 + EFFECT_X_OFFSET;
    }

    private static int computeOpponentStackY(int nameY) {
        return nameY + OPP_STACK_Y_OFFSET;
    }

    @Override
    public void renderWorld(Renderer3D renderer, Renderer3D depthRenderer, float tickDelta) {
        if (!isEnabled() || renderer == null || mc.level == null || mc.player == null) return;
        if (presentationMode.get() == PresentationMode.TWO_D) return;

        clearAgCache();
        ensureFontCache(TextRenderer.get());
        StatusEffectView.sync(mc);
        TotemPopCounter.tick();
        float dt = FastFps.frameTiming().frameDeltaSeconds();

        worldRenderQueue.clear();
        worldItemRows.clear();
        seenIds.clear();
        Vec3 cameraPos = mc.gameRenderer != null && mc.gameRenderer.mainCamera() != null
                ? mc.gameRenderer.mainCamera().position()
                : mc.player.position();
        WorldBillboardRenderer.Basis basis = WorldBillboardRenderer.currentBasis();

        for (Player player : mc.level.players()) {
            if (!shouldRender(player)) continue;
            seenIds.add(player.getUUID());

            TotemPopSnapshot totemPopSnapshot = TotemPopCounter.snapshot(player.getUUID());
            float totemPopAnimation = updateTotemPopAnimation(player, totemPopSnapshot, dt);
            int totemPopCount = resolveTotemPopCount(player, totemPopSnapshot, totemPopAnimation);

            Vec3 pos = obtainEntityLerpedPos(player, tickDelta);
            double dist = cameraPos.distanceTo(pos);
            WorldUiPresentationService.Snapshot presentation = resolvePresentation(dist);
            float alpha = presentation.worldAlpha();
            if (alpha <= 0.001f) continue;

            boolean renderNameplate = toggles.get(OPTION_SHOW_NAMEPLATE)
                    && (!usesDistanceCutoff(OPTION_NAMEPLATE) || dist <= plateDistance.get());
            boolean renderMainHand = toggles.get(OPTION_SHOW_MAIN_HAND)
                    && (!usesDistanceCutoff(OPTION_NAMEPLATE) || dist <= plateDistance.get())
                    && !player.getMainHandItem().isEmpty();
            boolean renderSlots = toggles.get(OPTION_SHOW_ARMOR_ROW)
                    && (!usesDistanceCutoff(OPTION_SLOTS) || dist <= slotsDistance.get());
            boolean renderEffects = toggles.get(OPTION_SHOW_EFFECTS)
                    && (!usesDistanceCutoff(OPTION_EFFECTS) || dist <= effectsDistance.get());
            if (!renderNameplate && !renderMainHand && !renderSlots && !renderEffects) continue;

            double adaptiveScale = presentation.worldUnitsPerPixel();
            AABB projectedBox = player.getBoundingBox().move(pos.subtract(player.position())).inflate(0.1);
            Vec3 anchor = new Vec3(projectedBox.getCenter().x, projectedBox.maxY, projectedBox.getCenter().z);
            Vec3 bottomAnchor = new Vec3(projectedBox.getCenter().x, projectedBox.minY, projectedBox.getCenter().z);

            ItemStack[] slots = renderSlots ? getCachedEquipmentSlots(player) : EMPTY_SLOTS;
            List<List<EnchantLine>> enchantLines = List.of();
            int maxEnchantLines = 0;
            if (renderSlots) {
                EnchantCache cache = resolveEnchantCache(player, slots);
                enchantLines = cache.lines;
                maxEnchantLines = cache.maxLines;
            }

            List<MobEffectInstance> effects = renderEffects ? resolveEffects(player) : List.of();
            boolean renderTotemBadge = renderNameplate
                    && totemPopCounter.get()
                    && totemPopCount > 0
                    && totemPopAnimation > 0.001f;
            ItemStack mainHand = renderMainHand ? player.getMainHandItem().copy() : ItemStack.EMPTY;
            int extraWorldItems = (renderTotemBadge ? 1 : 0) + (renderMainHand ? 1 : 0);
            ItemStack[] worldItems = extraWorldItems == 0
                    ? slots
                    : Arrays.copyOf(slots, slots.length + extraWorldItems);
            int worldItemCursor = slots.length;
            if (renderTotemBadge) {
                worldItems[worldItemCursor++] = totemBadgeStack();
            }
            if (renderMainHand) {
                worldItems[worldItemCursor] = mainHand;
            }

            worldRenderQueue.add(new WorldRenderEntry(
                    player, anchor, bottomAnchor, dist, adaptiveScale, alpha,
                    renderNameplate, renderSlots, renderEffects,
                    slots, enchantLines, maxEnchantLines, effects,
                    totemPopCount, totemPopAnimation, mainHand, renderMainHand, worldItems
            ));
        }

        worldRenderQueue.sort(WORLD_QUEUE_FAR_FIRST);
        for (int i = 0; i < worldRenderQueue.size(); i++) {
            WorldRenderEntry entry = worldRenderQueue.get(i);
            worldItemRows.add(new ItemBatchRenderer.WorldItemRow(entry.player(), entry.worldItems(), i * 31));
        }

        List<ItemBatchRenderer.WorldItemSprite[]> itemSprites =
                ItemBatchRenderer.resolveWorldItemSprites(worldItemRows);
        for (int i = 0; i < worldRenderQueue.size(); i++) {
            ItemBatchRenderer.WorldItemSprite[] rowSprites = i < itemSprites.size()
                    ? itemSprites.get(i)
                    : new ItemBatchRenderer.WorldItemSprite[0];
            renderWorldNameTag(renderer, basis, worldRenderQueue.get(i), rowSprites);
        }

        if (presentationMode.get() == PresentationMode.THREE_D) pruneCaches();
    }

    @Override
    public void renderHud(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        if (presentationMode.get() == PresentationMode.THREE_D) {
            renderQueue.clear();
            return;
        }

        ensureFontCache(textRenderer);

        StatusEffectView.sync(mc);
        TotemPopCounter.tick();
        boolean advanceTotemAnimationHere = presentationMode.get() == PresentationMode.TWO_D;
        float dt = advanceTotemAnimationHere ? FastFps.frameTiming().frameDeltaSeconds() : 0.0f;

        renderQueue.clear();
        playerBuffer.clear();
        seenIds.clear();

        boolean wantNameplate = toggles.get(OPTION_SHOW_NAMEPLATE);
        boolean wantMainHand = toggles.get(OPTION_SHOW_MAIN_HAND);
        boolean wantSlots = toggles.get(OPTION_SHOW_ARMOR_ROW);
        boolean wantEffects = toggles.get(OPTION_SHOW_EFFECTS);
        boolean wantOpponent = opponentAppleCooldowns.get() && isOpponentAppleTrackingEnabled();
        if (!wantNameplate && !wantMainHand && !wantSlots && !wantEffects && !wantOpponent) return;

        boolean hasUnlimited = false;
        double maxCutoff = 0.0;
        if (wantNameplate || wantMainHand) {
            if (usesDistanceCutoff(OPTION_NAMEPLATE)) {
                maxCutoff = Math.max(maxCutoff, plateDistance.get());
            } else {
                hasUnlimited = true;
            }
        }
        if (wantSlots) {
            if (usesDistanceCutoff(OPTION_SLOTS)) {
                maxCutoff = Math.max(maxCutoff, slotsDistance.get());
            } else {
                hasUnlimited = true;
            }
        }
        if (wantEffects) {
            if (usesDistanceCutoff(OPTION_EFFECTS)) {
                maxCutoff = Math.max(maxCutoff, effectsDistance.get());
            } else {
                hasUnlimited = true;
            }
        }
        if (wantOpponent) {
            double oppCutoff = OPPONENT_DISTANCE;
            if (oppCutoff > 0) {
                maxCutoff = Math.max(maxCutoff, oppCutoff);
            } else {
                hasUnlimited = true;
            }
        }

        Vec3 cameraPos = null;
        if (mc.gameRenderer != null && mc.gameRenderer.mainCamera() != null) {
            cameraPos = mc.gameRenderer.mainCamera().position();
        }
        if (cameraPos == null && mc.player != null) {
            cameraPos = mc.player.position();
        }

        for (Player player : mc.level.players()) {
            if (!shouldRender(player)) continue;
            playerBuffer.add(player);
            seenIds.add(player.getUUID());
        }

        if (cameraPos != null && playerBuffer.size() > 1) {
            double camX = cameraPos.x;
            double camY = cameraPos.y;
            double camZ = cameraPos.z;
            playerBuffer.sort(Comparator.comparingDouble((Player p) -> p.distanceToSqr(camX, camY, camZ)).reversed());
        }

        for (Player player : playerBuffer) {
            Vec3 pos = obtainEntityLerpedPos(player, tickDelta);
            double dist = (cameraPos == null) ? 0.0 : cameraPos.distanceTo(pos);
            if (!hasUnlimited && maxCutoff > 0.0 && dist > maxCutoff) continue;
            float presentationAlpha = resolvePresentation(dist).screenAlpha();
            if (presentationAlpha <= 0.001f) continue;

            AABB baseBox = player.getBoundingBox().move(pos.subtract(player.position()));
            AABB box = new AABB(
                    baseBox.minX, baseBox.minY, baseBox.minZ,
                    baseBox.maxX, baseBox.maxY + ESP_REFERENCE_TOP_OFFSET, baseBox.maxZ
            );
            Vec3 anchor = new Vec3(box.getCenter().x, box.maxY + 0.5, box.getCenter().z);
            ScreenRect rect = projectBoxScreen(box, tickDelta);
            int centerX;
            int anchorY;
            if (rect != null) {
                centerX = (int) Math.round((rect.minX + rect.maxX) * 0.5);
                anchorY = (int) Math.round(rect.minY);
            } else {
                Vec3 screen = ScreenProjection.worldToScreen(anchor, tickDelta);
                if (screen == null) continue;
                centerX = (int) screen.x;
                anchorY = (int) screen.y;
            }
            int nameY = computeNameY(rect, anchorY);

            boolean renderSlots = wantSlots;
            if (renderSlots && usesDistanceCutoff(OPTION_SLOTS) && dist > slotsDistance.get()) renderSlots = false;

            boolean renderNameplate = wantNameplate;
            if (renderNameplate && usesDistanceCutoff(OPTION_NAMEPLATE) && dist > plateDistance.get())
                renderNameplate = false;

            boolean renderEffects = wantEffects;
            if (renderEffects && usesDistanceCutoff(OPTION_EFFECTS) && dist > effectsDistance.get()) renderEffects = false;

            TotemPopSnapshot totemPopSnapshot = TotemPopCounter.snapshot(player.getUUID());
            float totemPopAnimation = advanceTotemAnimationHere
                    ? updateTotemPopAnimation(player, totemPopSnapshot, dt)
                    : totemPopAnimations.getOrDefault(player.getUUID(), totemPopSnapshot.visible() ? 1.0f : 0.0f);
            int totemPopCount = resolveTotemPopCount(player, totemPopSnapshot, totemPopAnimation);

            LabelInfo labelInfo = renderNameplate ? buildLabelInfo(player) : null;
            int infoColor = labelInfo != null ? labelInfo.infoColor() : INFO_COLOR_DEFAULT;
            TextRenderer nameRenderer = cachedNameTr != null ? cachedNameTr : textRenderer;
            TextRenderer hpRenderer = cachedHpTr != null ? cachedHpTr : textRenderer;
            NameplateLayout nameplateLayout = null;
            MainHandLayout mainHandLayout = null;
            boolean renderMainHand = wantMainHand
                    && (!usesDistanceCutoff(OPTION_NAMEPLATE) || dist <= plateDistance.get())
                    && !player.getMainHandItem().isEmpty();
            ItemStack mainHand = renderMainHand ? player.getMainHandItem().copy() : ItemStack.EMPTY;
            if (renderNameplate && labelInfo != null) {
                nameplateLayout = buildNameplateLayout(
                        player, nameRenderer, hpRenderer, labelInfo, dist, centerX, nameY,
                        totemPopCount, totemPopAnimation, false
                );
            }
            if (renderMainHand && rect != null) {
                mainHandLayout = buildMainHandLayout(
                        nameRenderer, mainHand, centerX, (float) rect.maxY + FRAME_CONTENT_GAP, false
                );
            }

            ItemStack[] slots = renderSlots ? getCachedEquipmentSlots(player) : EMPTY_SLOTS;
            List<List<EnchantLine>> enchantLines = List.of();
            int maxEnchantLines = 0;
            if (renderSlots) {
                EnchantCache cache = resolveEnchantCache(player, slots);
                enchantLines = cache.lines;
                maxEnchantLines = cache.maxLines;
            }
            List<MobEffectInstance> effects = renderEffects ? resolveEffects(player) : List.of();

            int itemsY = computeItemsY(rect, nameplateLayout, nameY);
            renderQueue.add(new RenderEntry(player, dist, centerX, nameY, itemsY,
                    renderSlots, renderNameplate, renderEffects, labelInfo, infoColor, nameplateLayout,
                    mainHand, mainHandLayout,
                    slots, enchantLines, maxEnchantLines, effects, totemPopCount, totemPopAnimation,
                    presentationAlpha));
        }

        pruneCaches();
    }

    @Override
    public void renderHudForeground(UiDrawContext renderer, TextRenderer textRenderer, GuiGraphicsExtractor ctx, float tickDelta) {
        if (!isEnabled() || mc.level == null || mc.player == null) return;

        ensureFontCache(textRenderer);

        for (RenderEntry entry : renderQueue) {
            renderNameTagForeground(renderer, ctx, textRenderer, entry);
        }
    }

    private boolean usesDistanceCutoff(BooleanGroupValue.Member section) {
        return limitDistance.get() && distanceToggles.get(section);
    }

    private boolean shouldRender(Player player) {
        if (player == null || mc.player == null) return false;
        if (PlayerHider.shouldHide(player)) return false;
        if (player == mc.player) {
            CameraType p = mc.options.getCameraType();
            if (p == null || p.isFirstPerson()) return false;
            if (!toggles.get(OPTION_SHOW_SELF_IN_3RD_PERSON)) return false;
        }
        String name = player.getGameProfile().name();
        return !"FreeCamera".equals(name);
    }

    private int computeNameY(ScreenRect rect, int anchorY) {
        float frameTop = rect != null ? (float) rect.minY : anchorY;
        return Math.round(frameTop - FRAME_CONTENT_GAP - RICH_TEXT_LOGICAL_HEIGHT - NAMEPLATE_PAD_Y);
    }

    private int computeItemsY(ScreenRect rect, NameplateLayout nameplateLayout, int nameY) {
        float nameplateTop = nameplateLayout != null
                ? nameplateLayout.bgY()
                : nameY - NAMEPLATE_PAD_Y;
        return Math.round(nameplateTop - EQUIPMENT_TO_NAMEPLATE_GAP - equipIconSize());
    }

    private WorldUiPresentationService.Snapshot resolvePresentation(double distance) {
        WorldUiPresentationService.Mode mode = switch (presentationMode.get()) {
            case TWO_D -> WorldUiPresentationService.Mode.SCREEN;
            case THREE_D -> WorldUiPresentationService.Mode.WORLD;
            case HYBRID -> WorldUiPresentationService.Mode.HYBRID;
        };
        double projectionYScale = RenderState.worldProjection.m11();
        ViewportContext viewport = ViewportContext.current();
        double logicalHeight = viewport != null ? viewport.height() : 0.0;
        return WorldUiPresentationService.resolve(
                mode, distance, WORLD_PRESENTATION_POLICY, projectionYScale, logicalHeight,
                worldSize.get(), dynamicWorldScale.get(), dynamicWorldScaleCoefficient.get());
    }

    private void renderWorldNameTag(Renderer3D renderer,
                                    WorldBillboardRenderer.Basis basis,
                                    WorldRenderEntry entry,
                                    ItemBatchRenderer.WorldItemSprite[] itemSprites) {
        Player player = entry.player();
        TextRenderer nameRenderer = cachedNameTr != null ? cachedNameTr : TextRenderer.get();
        TextRenderer hpRenderer = cachedHpTr != null ? cachedHpTr : nameRenderer;
        double itemY = -58.0;
        NameplateLayout layout = null;

        if (entry.renderNameplate()) {
            LabelInfo info = buildLabelInfo(player);
            layout = buildNameplateLayout(
                    player,
                    nameRenderer,
                    hpRenderer,
                    info,
                    entry.distance(),
                    0,
                    Math.round(-FRAME_CONTENT_GAP - RICH_TEXT_LOGICAL_HEIGHT - NAMEPLATE_PAD_Y),
                    entry.totemPopCount(),
                    entry.totemPopAnimation(),
                    true
            );

            if (layout != null) {
                float materialAlpha = (clampAlpha(nameplateAlpha.get()) / 255.0f) * entry.alpha();
                WorldBillboardRenderer.roundedRect(
                        renderer, basis, entry.anchor(),
                        layout.bgX(), layout.bgY(), layout.bgW(), layout.bgH(),
                        MATTE_NAMEPLATE_RADIUS, entry.worldScale(),
                        withAlpha(REFERENCE_BACKDROP_RGB, Math.round(255.0f * materialAlpha))
                );

                drawWorldNameplateHead(renderer, basis, entry, layout);

                double cursorX = layout.nameX();
                if (!layout.pingText().isEmpty()) {
                    drawWorldText(renderer, basis, nameRenderer, layout.pingText(), entry.anchor(),
                            cursorX, layout.nameY(), NAMEPLATE_SCALE, entry.worldScale(),
                            resolvePingColor(info.ping()), entry.alpha());
                    cursorX += layout.pingWidth() + layout.pingGap();
                }

                String prefix = info.pvpPrefix();
                if (!prefix.isEmpty()) {
                    drawWorldText(renderer, basis, nameRenderer, prefix, entry.anchor(),
                            cursorX, layout.nameY(), NAMEPLATE_SCALE, entry.worldScale(),
                            pvpPrefixColor.getArgb(), entry.alpha());
                    cursorX += worldTextWidth(nameRenderer, prefix, NAMEPLATE_SCALE);
                }

                if (info.styledName() != null) {
                    drawWorldStyledText(renderer, basis, nameRenderer, info.styledName(), entry.anchor(),
                            cursorX, layout.nameY(), NAMEPLATE_SCALE, entry.worldScale(),
                            CategoryService.getColor(player), entry.alpha());
                } else {
                    drawWorldText(renderer, basis, nameRenderer, info.name(), entry.anchor(),
                            cursorX, layout.nameY(), NAMEPLATE_SCALE, entry.worldScale(),
                            CategoryService.getColor(player), entry.alpha());
                }

                if (!info.hp().isEmpty()) {
                    double hpX = layout.nameX()
                            + layout.pingWidth() + layout.pingGap()
                            + layout.nameWidth() + layout.hpGap();
                    drawWorldHealthTag(renderer, basis, hpRenderer, cachedHeartTr, info.hp(), entry.anchor(),
                            hpX, layout.nameY(), layout.healthTag(), entry.worldScale(),
                            info.infoColor(), entry.alpha());
                }

                if (!layout.distText().isEmpty()) {
                    double distX = layout.nameX()
                            + layout.pingWidth() + layout.pingGap()
                            + layout.nameWidth() + layout.hpGap() + layout.hpWidth()
                            + DIST_TEXT_GAP;
                    drawWorldText(renderer, basis, nameRenderer, layout.distText(), entry.anchor(),
                            distX, layout.nameY(), NAMEPLATE_SCALE, entry.worldScale(),
                            0xFFD0D0D0, entry.alpha());
                }

                drawWorldTotemBadge(renderer, basis, entry, layout, itemSprites, hpRenderer);
                itemY = -58.0;
            }
        }

        if (entry.renderMainHand()) {
            drawWorldMainHand(renderer, basis, entry, layout, itemSprites, nameRenderer);
        }

        int iconSize = equipIconSize();
        EquipmentLayout equipment = entry.renderSlots()
                ? computeEquipmentLayout(
                        nameRenderer, entry.slots(), entry.enchantLines(),
                        0.0, iconSize, equipIconGap(), SMALL_TEXT_SCALE, true
                )
                : EquipmentLayout.empty();

        if (entry.renderSlots()) {
            double enchantHeight = agHeight(nameRenderer, SMALL_TEXT_SCALE) + 1.0;

            for (int i = 0; i < entry.slots().length; i++) {
                ItemStack stack = entry.slots()[i];
                if (stack == null || stack.isEmpty()) continue;

                double itemX = equipment.centers()[i] - iconSize * 0.5;
                if (i < itemSprites.length && itemSprites[i] != null) {
                    WorldBillboardRenderer.item(
                            renderer, basis, entry.anchor(), itemSprites[i],
                            itemX, itemY, iconSize, entry.worldScale(), entry.alpha()
                    );
                }

                List<EnchantLine> lines = i < entry.enchantLines().size()
                        ? entry.enchantLines().get(i)
                        : List.of();
                for (int lineIndex = 0; lineIndex < lines.size(); lineIndex++) {
                    EnchantLine line = lines.get(lineIndex);
                    double width = worldTextWidth(nameRenderer, line.text(), SMALL_TEXT_SCALE);
                    double lineY = itemY - 3.0 - enchantHeight * (lineIndex + 1);
                    drawWorldOutlinedText(renderer, basis, nameRenderer, line.text(), entry.anchor(),
                            equipment.centers()[i] - width * 0.5, lineY,
                            SMALL_TEXT_SCALE, entry.worldScale(), line.color(), entry.alpha());
                }
            }
        }

        if (entry.renderEffects() && !entry.effects().isEmpty()) {
            drawWorldEffects(renderer, basis, entry, itemY, nameRenderer);
        }
    }

    private void drawWorldNameplateHead(Renderer3D renderer,
                                        WorldBillboardRenderer.Basis basis,
                                        WorldRenderEntry entry,
                                        NameplateLayout layout) {
        if (layout == null || !layout.renderHead()) return;
        if (!(entry.player() instanceof AbstractClientPlayer clientPlayer)) return;

        Identifier skin = PlayerSkinResolver.resolvePlayerSkin(clientPlayer);
        if (skin == null) return;

        float alpha = (clampAlpha(nameplateAlpha.get()) / 255.0f) * entry.alpha();
        if (alpha <= 0.001f) return;

        double inset = layout.headSize() * 0.06;
        double x = layout.headX() + inset;
        double y = layout.headY() + inset;
        double size = Math.max(1.0, layout.headSize() - inset * 2.0);

        WorldBillboardRenderer.texture(
                renderer, basis, entry.anchor(), skin,
                x, y, size, size,
                8f / 64f, 8f / 64f, 16f / 64f, 16f / 64f,
                entry.worldScale(), 0xFFFFFFFF, alpha
        );
        WorldBillboardRenderer.texture(
                renderer, basis, entry.anchor(), skin,
                x, y, size, size,
                40f / 64f, 8f / 64f, 48f / 64f, 16f / 64f,
                entry.worldScale(), 0xFFFFFFFF, alpha
        );

        WorldBillboardRenderer.quad(
                renderer, basis, entry.anchor(),
                layout.dividerX(), layout.dividerY(), layout.dividerW(), layout.dividerH(),
                entry.worldScale(),
                withAlpha(REFERENCE_DIVIDER_RGB, Math.round(REFERENCE_DIVIDER_ALPHA * alpha))
        );
    }

    private void drawWorldTotemBadge(Renderer3D renderer,
                                     WorldBillboardRenderer.Basis basis,
                                     WorldRenderEntry entry,
                                     NameplateLayout layout,
                                     ItemBatchRenderer.WorldItemSprite[] itemSprites,
                                     TextRenderer fallbackRenderer) {
        if (layout == null || !layout.renderTotemBadge()) return;
        if (entry.totemPopCount() <= 0 || entry.totemPopAnimation() <= 0.001f) return;

        float anim = Easing.IN_OUT_CUBIC.applyClampedIeee(entry.totemPopAnimation());
        float materialAlpha = (clampAlpha(nameplateAlpha.get()) / 255.0f) * anim * entry.alpha();
        if (materialAlpha <= 0.001f) return;

        WorldBillboardRenderer.quad(
                renderer, basis, entry.anchor(),
                layout.totemDividerX(), layout.totemDividerY(),
                layout.totemDividerW(), layout.totemDividerH(), entry.worldScale(),
                withAlpha(REFERENCE_DIVIDER_RGB, Math.round(REFERENCE_DIVIDER_ALPHA * materialAlpha))
        );

        double iconScale = 0.86 + 0.14 * anim;
        double iconSize = Math.max(1.0, layout.totemIconSize() * iconScale);
        double iconX = layout.totemBadgeX();
        double iconY = layout.totemBadgeY() + (layout.totemBadgeH() - iconSize) * 0.5;
        int spriteIndex = entry.slots().length;
        if (spriteIndex < itemSprites.length && itemSprites[spriteIndex] != null) {
            WorldBillboardRenderer.item(
                    renderer, basis, entry.anchor(), itemSprites[spriteIndex],
                    iconX, iconY, iconSize, entry.worldScale(), entry.alpha() * anim
            );
        }

        String text = "x" + entry.totemPopCount();
        TextRenderer badgeRenderer = BuiltinFontCatalog.INTER_MEDIUM.renderer(TextRole.LABEL, fallbackRenderer);
        double textScale = TOTEM_BADGE_TEXT_SCALE * (0.94 + 0.06 * anim);
        double textX = iconX + iconSize + TOTEM_BADGE_TEXT_GAP;
        double textH = agHeight(badgeRenderer, textScale);
        double textY = layout.totemBadgeY() + (layout.totemBadgeH() - textH) * 0.5 - 0.1;
        int textColor = withAlpha(0xFFFFFF, Math.round(255.0f * materialAlpha));
        drawWorldText(
                renderer, basis, badgeRenderer, text, entry.anchor(),
                textX, textY, textScale, entry.worldScale(), textColor, 1.0f
        );
    }

    private void drawWorldMainHand(Renderer3D renderer,
                                   WorldBillboardRenderer.Basis basis,
                                   WorldRenderEntry entry,
                                   NameplateLayout nameplate,
                                   ItemBatchRenderer.WorldItemSprite[] itemSprites,
                                   TextRenderer textRenderer) {
        if (renderer == null || basis == null || entry == null
                || !entry.renderMainHand() || entry.mainHand() == null || entry.mainHand().isEmpty()) {
            return;
        }
        MainHandLayout layout = buildMainHandLayout(
                textRenderer, entry.mainHand(), 0, FRAME_CONTENT_GAP, true
        );
        if (layout == null) return;
        float alpha = (clampAlpha(nameplateAlpha.get()) / 255.0f) * entry.alpha();
        if (alpha <= 0.001f) return;

        WorldBillboardRenderer.roundedRect(
                renderer, basis, entry.bottomAnchor(),
                layout.x(), layout.y(), layout.width(), layout.height(), MAIN_HAND_RADIUS, entry.worldScale(),
                withAlpha(REFERENCE_BACKDROP_RGB, Math.round(255.0f * alpha))
        );

        int spriteIndex = entry.slots().length;
        if (nameplate != null && nameplate.renderTotemBadge()) spriteIndex++;
        if (spriteIndex < itemSprites.length && itemSprites[spriteIndex] != null) {
            WorldBillboardRenderer.item(renderer, basis, entry.bottomAnchor(), itemSprites[spriteIndex],
                    layout.iconX(), layout.iconY(), layout.iconSize(), entry.worldScale(), entry.alpha());
        }
        drawWorldStyledText(renderer, basis, textRenderer, layout.text(), entry.bottomAnchor(),
                layout.textX(), layout.textY(), layout.textScale(), entry.worldScale(),
                resolveItemRarityColor(entry.mainHand()), entry.alpha());
    }

    private void drawWorldEffects(Renderer3D renderer,
                                  WorldBillboardRenderer.Basis basis,
                                  WorldRenderEntry entry,
                                  double itemY,
                                  TextRenderer fallbackRenderer) {
        TextureAtlas atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.GUI);
        if (atlas == null || atlas.location() == null) return;

        int count = entry.effects().size();
        int iconSize = scaleRow(ICON_SIZE);
        int gap = scaleRow(EFFECT_ROW_ICON_GAP);
        int rowGap = scaleRow(EFFECT_ROW_GAP);
        int rowWidth = count * iconSize + Math.max(0, count - 1) * gap;
        double startX = -rowWidth * 0.5;
        int enchantLift = entry.renderSlots()
                ? scaleRow(computeEnchantLift(fallbackRenderer, entry.maxEnchantLines()))
                : 0;
        double iconY = itemY - iconSize - rowGap - enchantLift;

        TextRenderer levelRenderer = cachedLevelTr != null ? cachedLevelTr : fallbackRenderer;
        TextRenderer timeRenderer = cachedTimeTr != null ? cachedTimeTr : fallbackRenderer;
        double rowTextScale = SMALL_TEXT_SCALE * EFFECT_ROW_SCALE;
        double levelHeight = agHeight(levelRenderer, rowTextScale);
        double timeHeight = agHeight(timeRenderer, rowTextScale);
        int levelGap = scaleRow(EFFECT_ROW_LEVEL_GAP);
        int timeGap = scaleRow(EFFECT_ROW_TIME_GAP);

        for (int i = 0; i < count; i++) {
            MobEffectInstance effect = entry.effects().get(i);
            Identifier spriteId = Hud.getMobEffectSprite(effect.getEffect());
            TextureAtlasSprite sprite = spriteId != null ? atlas.getSprite(spriteId) : null;
            double iconX = startX + i * (iconSize + gap);

            if (sprite != null) {
                WorldBillboardRenderer.texture(
                        renderer, basis, entry.anchor(), atlas.location(),
                        iconX, iconY, iconSize, iconSize,
                        sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1(),
                        entry.worldScale(), 0xFFFFFFFF, entry.alpha()
                );
            }

            int level = effect.getAmplifier() + 1;
            String duration = formatDuration(entry.player().getId(), effect);
            if (!duration.isEmpty()) {
                double width = worldTextWidth(timeRenderer, duration, rowTextScale);
                double y = level > 1
                        ? iconY - levelHeight - levelGap - timeHeight - timeGap
                        : iconY - timeHeight - levelGap;
                drawWorldText(
                        renderer, basis, timeRenderer, duration, entry.anchor(),
                        iconX + (iconSize - width) * 0.5, y,
                        rowTextScale, entry.worldScale(), EFFECT_TIME_COLOR, entry.alpha()
                );
            }

            if (level > 1) {
                String levelText = roman(level);
                double width = worldTextWidth(levelRenderer, levelText, rowTextScale);
                drawWorldText(
                        renderer, basis, levelRenderer, levelText, entry.anchor(),
                        iconX + (iconSize - width) * 0.5, iconY - levelHeight - levelGap,
                        rowTextScale, entry.worldScale(), EFFECT_LEVEL_STACK_COLOR, entry.alpha()
                );
            }
        }
    }

    private static double worldTextWidth(TextRenderer renderer, String text, double scale) {
        if (text == null || text.isEmpty()) return 0.0;
        return WorldTextRenderer.measure(renderer, text, scale, false).width();
    }

    private static double layoutTextWidth(TextRenderer renderer, String text, double scale, boolean worldText) {
        return worldText
                ? worldTextWidth(renderer, RuntimeTextLayout.singleLine(text), scale)
                : RuntimeTextLayout.width(renderer, text, scale, false);
    }

    // Per world-frame cache of the "Ag" line height. Keyed on renderer identity + scale; cleared at the start of
    // every world frame and on resource reload, so font/scale changes can never be served stale.
    private static final int AG_CACHE_SIZE = 8;
    private static final TextRenderer[] AG_RENDERERS = new TextRenderer[AG_CACHE_SIZE];
    private static final long[] AG_SCALES = new long[AG_CACHE_SIZE];
    private static final double[] AG_HEIGHTS = new double[AG_CACHE_SIZE];
    private static int agCount;

    private static void clearAgCache() {
        java.util.Arrays.fill(AG_RENDERERS, 0, agCount, null);
        agCount = 0;
    }

    private static double agHeight(TextRenderer renderer, double scale) {
        long scaleBits = Double.doubleToLongBits(scale);
        for (int i = 0; i < agCount; i++) {
            if (AG_RENDERERS[i] == renderer && AG_SCALES[i] == scaleBits) return AG_HEIGHTS[i];
        }
        double height = WorldTextRenderer.measure(renderer, "Ag", scale, false).height();
        if (agCount < AG_CACHE_SIZE) {
            AG_RENDERERS[agCount] = renderer;
            AG_SCALES[agCount] = scaleBits;
            AG_HEIGHTS[agCount] = height;
            agCount++;
        }
        return height;
    }

    private static double layoutTextHeight(TextRenderer renderer, double scale, boolean worldText) {
        return worldText
                ? agHeight(renderer, scale)
                : RuntimeTextLayout.height(renderer, scale, false);
    }

    private static double layoutStyledTextWidth(TextRenderer renderer,
                                                Component text,
                                                double scale,
                                                int defaultColor,
                                                boolean worldText) {
        if (text == null) return 0.0;
        double width = 0.0;
        for (TextRenderUtil.Part part : TextRenderUtil.flattenStyled(text, defaultColor)) {
            width += layoutTextWidth(renderer, part.text(), scale, worldText);
        }
        return width;
    }

    private static void drawWorldText(Renderer3D renderer,
                                      WorldBillboardRenderer.Basis basis,
                                      TextRenderer textRenderer,
                                      String text,
                                      Vec3 anchor,
                                      double pixelX,
                                      double pixelY,
                                      double textScale,
                                      double worldScale,
                                      int argb,
                                      float alpha) {
        if (text == null || text.isEmpty() || alpha <= 0.001f) return;
        WorldBillboardRenderer.outlinedText(renderer, basis, textRenderer, text, anchor,
                pixelX, pixelY, textScale, worldScale, argb, alpha, NAMEPLATE_OUTLINE_RADIUS, 1.0f);
    }

    private static void drawWorldOutlinedText(Renderer3D renderer,
                                              WorldBillboardRenderer.Basis basis,
                                              TextRenderer textRenderer,
                                              String text,
                                              Vec3 anchor,
                                              double pixelX,
                                              double pixelY,
                                              double textScale,
                                              double worldScale,
                                              int argb,
                                              float alpha) {
        if (text == null || text.isEmpty() || alpha <= 0.001f) return;
        WorldBillboardRenderer.outlinedText(renderer, basis, textRenderer, text, anchor,
                pixelX, pixelY, textScale, worldScale, argb, alpha,
                (float) ENCHANT_OUTLINE_OFFSET, ENCHANT_OUTLINE_ALPHA);
    }

    private static double drawWorldStyledText(Renderer3D renderer,
                                              WorldBillboardRenderer.Basis basis,
                                              TextRenderer textRenderer,
                                              Component text,
                                              Vec3 anchor,
                                              double pixelX,
                                              double pixelY,
                                              double textScale,
                                              double worldScale,
                                              int defaultColor,
                                              float alpha) {
        double cursor = pixelX;
        if (text == null) return cursor;
        for (TextRenderUtil.Part part : TextRenderUtil.flattenStyled(text, defaultColor)) {
            drawWorldText(renderer, basis, textRenderer, part.text(), anchor, cursor, pixelY,
                    textScale, worldScale, part.color(), alpha);
            cursor += worldTextWidth(textRenderer, part.text(), textScale);
        }
        return cursor;
    }

    private void drawNameplateBackground(UiDrawContext renderer, Player player, NameplateLayout layout) {
        if (layout == null) return;
        int alpha = Math.round(clampAlpha(nameplateAlpha.get()) * foregroundAlpha);
        if (alpha <= 0) return;
        renderer.submit(UiBoxComponent.roundedRect(
                layout.bgX(), layout.bgY(), layout.bgW(), layout.bgH(),
                MATTE_NAMEPLATE_RADIUS, 0.0f, withAlpha(REFERENCE_BACKDROP_RGB, alpha)
        ));
    }

    private float nameplateRadius(NameplateLayout layout) {
        return MATTE_NAMEPLATE_RADIUS;
    }

    private boolean shouldRenderPlayerHead(Player player) {
        return playerHead.get() && player instanceof AbstractClientPlayer;
    }

    private NameplateLayout buildNameplateLayout(Player player, TextRenderer nameRenderer, TextRenderer hpRenderer, LabelInfo info,
                                                 double dist, int centerX, int nameY,
                                                 int totemPopCount, float totemPopAnimation,
                                                 boolean worldText) {
        if (info == null) return null;
        float labelScale = NAMEPLATE_SCALE;
        String prefix = info.pvpPrefix();
        String name = info.name();
        String pingText = info.pingText();
        int pingWidth = pingText.isEmpty() ? 0 : (int) Math.ceil(layoutTextWidth(nameRenderer, pingText, labelScale, worldText));
        int pingGap = pingWidth > 0 ? PING_TEXT_GAP : 0;
        double prefixWidth = prefix.isEmpty() ? 0.0 : layoutTextWidth(nameRenderer, prefix, labelScale, worldText);
        double rawNameWidth = info.styledName() != null
                ? layoutStyledTextWidth(nameRenderer, info.styledName(), labelScale, CategoryService.getColor(player), worldText)
                : layoutTextWidth(nameRenderer, name, labelScale, worldText);
        int nameWidth = (int) Math.ceil(prefixWidth + rawNameWidth);
        double nameLineHeight = layoutTextHeight(nameRenderer, labelScale, worldText);
        NameTagHealthLayout healthTag = healthTagLayout(hpRenderer, info, labelScale, nameLineHeight, worldText);
        int hpWidth = (int) Math.ceil(healthTag.width());
        int hpGap = (int) Math.ceil(healthTag.nameGap());
        boolean showDist = shouldShowDistanceText(player);
        String distText = showDist ? (int) Math.round(dist) + "m" : "";
        int distWidth = showDist ? (int) Math.ceil(layoutTextWidth(nameRenderer, distText, labelScale, worldText)) : 0;
        int distGap = distWidth > 0 ? DIST_TEXT_GAP : 0;
        float measuredNameHeight = (float) Math.max(nameLineHeight, healthTag.lineHeight());
        float visualTextHeight = Math.max(RICH_TEXT_LOGICAL_HEIGHT, measuredNameHeight);
        int nameHeight = Math.max(1, Math.round(visualTextHeight));
        int centeredTextY = Math.round(nameY + (visualTextHeight - measuredNameHeight) * 0.5f);
        boolean renderHead = shouldRenderPlayerHead(player);
        float headSize = renderHead ? Math.max(MATTE_HEAD_MIN_SIZE, nameHeight + NAMEPLATE_PAD_Y * 1.5f) : 0.0f;
        float headBlock = renderHead
                ? headSize + MATTE_HEAD_DIVIDER_GAP + MATTE_HEAD_DIVIDER_WIDTH + MATTE_HEAD_TEXT_GAP
                : 0.0f;
        int textWidth = pingWidth + pingGap + nameWidth + hpGap + hpWidth + distGap + distWidth;
        int scaledHeight = Math.max(nameHeight, renderHead ? Math.round(headSize) : nameHeight);
        float visualHeight = Math.max(visualTextHeight, renderHead ? headSize : visualTextHeight);
        boolean renderTotemBadge = totemPopCounter.get() && totemPopCount > 0 && totemPopAnimation > 0.001f;
        String totemText = renderTotemBadge ? "x" + totemPopCount : "";
        float totemIconSize = renderTotemBadge
                ? Math.min(TOTEM_BADGE_ICON_SIZE, Math.max(8.0f, scaledHeight - 2.0f))
                : 0.0f;
        float totemTextWidth = renderTotemBadge
                ? (float) layoutTextWidth(hpRenderer, totemText, TOTEM_BADGE_TEXT_SCALE, worldText)
                : 0.0f;
        float totemBadgeHeight = renderTotemBadge ? scaledHeight : 0.0f;
        float totemBadgeWidth = renderTotemBadge
                ? totemIconSize + TOTEM_BADGE_TEXT_GAP + totemTextWidth
                : 0.0f;
        float totemBlock = renderTotemBadge
                ? TOTEM_BADGE_GAP + TOTEM_BADGE_DIVIDER_WIDTH + TOTEM_BADGE_DIVIDER_GAP + totemBadgeWidth
                : 0.0f;
        int totalWidth = Math.round(headBlock + textWidth + totemBlock);
        int scaledWidth = totalWidth;
        int contentX = centerX - scaledWidth / 2;
        int nameX = Math.round(contentX + headBlock);

        float bgX = contentX - NAMEPLATE_PAD_X;
        float bgY = nameY - NAMEPLATE_PAD_Y;
        float bgW = scaledWidth + NAMEPLATE_PAD_X * 2f;
        float bgH = visualHeight + NAMEPLATE_PAD_Y * 2f;
        float headX = contentX;
        float headY = nameY + (visualHeight - headSize) * 0.5f;
        float dividerX = headX + headSize + MATTE_HEAD_DIVIDER_GAP;
        float dividerH = Math.max(3.0f, bgH * 0.48f);
        float dividerY = bgY + (bgH - dividerH) * 0.5f;
        float totemDividerX = renderTotemBadge ? contentX + headBlock + textWidth + TOTEM_BADGE_GAP : 0.0f;
        float totemDividerH = renderTotemBadge ? Math.max(3.0f, bgH * 0.48f) : 0.0f;
        float totemDividerY = renderTotemBadge ? bgY + (bgH - totemDividerH) * 0.5f : 0.0f;
        float totemBadgeX = renderTotemBadge ? totemDividerX + TOTEM_BADGE_DIVIDER_WIDTH + TOTEM_BADGE_DIVIDER_GAP : 0.0f;
        float totemBadgeY = renderTotemBadge ? nameY : 0.0f;

        return new NameplateLayout(nameX, centeredTextY, scaledWidth, scaledHeight, labelScale, pingText, distText, bgX, bgY, bgW, bgH,
                pingWidth, pingGap, nameWidth, hpWidth, hpGap, healthTag, renderHead, headX, headY, headSize,
                dividerX, dividerY, MATTE_HEAD_DIVIDER_WIDTH, dividerH,
                renderTotemBadge, totemDividerX, totemDividerY, TOTEM_BADGE_DIVIDER_WIDTH, totemDividerH,
                totemBadgeX, totemBadgeY, totemBadgeWidth, totemBadgeHeight, totemIconSize);
    }

    private MainHandLayout buildMainHandLayout(TextRenderer renderer, ItemStack stack, int centerX, float topY,
                                               boolean worldText) {
        if (renderer == null || stack == null || stack.isEmpty()) return null;
        Component text = formatMainHandText(stack);
        float textWidth = (float) layoutStyledTextWidth(
                renderer, text, MAIN_HAND_TEXT_SCALE, resolveItemRarityColor(stack), worldText);
        float measuredTextHeight = (float) layoutTextHeight(renderer, MAIN_HAND_TEXT_SCALE, worldText);
        float contentHeight = Math.max(RICH_TEXT_LOGICAL_HEIGHT, Math.max(measuredTextHeight, MAIN_HAND_ICON_SIZE));
        float height = contentHeight + MAIN_HAND_PAD_Y * 2.0f;
        float width = MAIN_HAND_PAD_X * 2.0f + MAIN_HAND_ICON_SIZE + MAIN_HAND_ICON_GAP + textWidth;
        float x = centerX - width * 0.5f;
        float y = topY;
        float iconX = x + MAIN_HAND_PAD_X;
        float iconY = y + (height - MAIN_HAND_ICON_SIZE) * 0.5f;
        float textX = iconX + MAIN_HAND_ICON_SIZE + MAIN_HAND_ICON_GAP;
        float textY = y + (height - measuredTextHeight) * 0.5f;
        return new MainHandLayout(x, y, width, height, iconX, iconY, MAIN_HAND_ICON_SIZE,
                textX, textY, MAIN_HAND_TEXT_SCALE, text);
    }

    private static Component formatMainHandText(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Component.empty();
        MutableComponent text = Component.literal(stack.getHoverName().getString());
        if (stack.getCount() > 1) {
            text.append(Component.literal(" [").withStyle(ChatFormatting.WHITE));
            text.append(Component.literal(Integer.toString(stack.getCount())).withStyle(ChatFormatting.RED));
            text.append(Component.literal("x").withStyle(ChatFormatting.GRAY));
            text.append(Component.literal("]").withStyle(ChatFormatting.WHITE));
        }
        return text;
    }

    private static int resolveItemRarityColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0xFFFFFFFF;
        float[] c = RarityColorUtil.INSTANCE.getRarityColor(stack);
        int r = Math.round(Math.max(0.0f, Math.min(1.0f, c[0])) * 255.0f);
        int g = Math.round(Math.max(0.0f, Math.min(1.0f, c[1])) * 255.0f);
        int b = Math.round(Math.max(0.0f, Math.min(1.0f, c[2])) * 255.0f);
        int a = Math.round(Math.max(0.0f, Math.min(1.0f, c[3])) * 255.0f);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private void drawMainHandChip(UiDrawContext renderer, TextRenderer fallbackRenderer, ItemStack stack, MainHandLayout layout) {
        if (renderer == null || layout == null || stack == null || stack.isEmpty()) return;
        int alpha = Math.round(clampAlpha(nameplateAlpha.get()) * foregroundAlpha);
        if (alpha <= 0) return;
        renderer.submit(UiBoxComponent.roundedRect(layout.x(), layout.y(), layout.width(), layout.height(),
                MAIN_HAND_RADIUS, 0.0f, withAlpha(REFERENCE_BACKDROP_RGB, alpha)));
        CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(stack, layout.iconX(), layout.iconY(), layout.iconSize() / 16.0f,
                917, UiItemComponent.ITEM_OVERLAY_NONE, null));
        TextRenderer tr = cachedNameTr != null ? cachedNameTr : fallbackRenderer;
        boolean started = beginTextRenderer(tr, layout.textScale());
        try {
            double cursor = layout.textX();
            for (TextRenderUtil.Part part : TextRenderUtil.flattenStyled(layout.text(), resolveItemRarityColor(stack))) {
                cursor = tr.renderOutlined(part.text(), cursor, layout.textY(),
                        new RenderColor(foregroundColor(part.color())), NAMEPLATE_OUTLINE_RADIUS, 1.0f);
            }
        } finally {
            endTextRenderer(tr, started);
        }
    }

    private void renderNameTagForeground(UiDrawContext renderer, GuiGraphicsExtractor ctx, TextRenderer textRenderer, RenderEntry entry) {
        float alpha = Math.max(0.0f, Math.min(1.0f, entry.presentationAlpha()));
        if (alpha <= 0.001f) return;
        double previousRendererAlpha = renderer.colorOpacity();
        float previousForegroundAlpha = foregroundAlpha;
        foregroundAlpha = alpha;
        renderer.colorOpacity(previousRendererAlpha * alpha);
        try {
            renderNameTagForegroundContent(renderer, ctx, textRenderer, entry);
        } finally {
            renderer.colorOpacity(previousRendererAlpha);
            foregroundAlpha = previousForegroundAlpha;
        }
    }

    private void renderNameTagForegroundContent(UiDrawContext renderer, GuiGraphicsExtractor ctx, TextRenderer textRenderer, RenderEntry entry) {
        Player player = entry.player();
        int centerX = entry.centerX();
        int nameY = entry.nameY();
        int itemsY = entry.itemsY();
        if (entry.renderNameplate() && entry.nameplateLayout() != null) {
            drawNameplateBackground(renderer, player, entry.nameplateLayout());
            drawNameplateHead(renderer, ctx, player, entry.nameplateLayout());
        }
        if (entry.mainHandLayout() != null && entry.mainHand() != null && !entry.mainHand().isEmpty()) {
            drawMainHandChip(renderer, textRenderer, entry.mainHand(), entry.mainHandLayout());
        }

        final int effectsLift = scaleRow(computeEnchantLift(textRenderer, entry.maxEnchantLines()));
        EquipmentLayout equipmentLayout = entry.renderSlots()
                ? computeEquipmentLayout(textRenderer, entry.slots(), entry.enchantLines(), centerX,
                equipIconSize(), equipIconGap(), SMALL_TEXT_SCALE, false)
                : EquipmentLayout.empty();

        if (entry.renderSlots()) {
            drawEquipmentRow(ctx, entry.player(), entry.slots(), equipmentLayout, itemsY);
        }

        if (entry.renderEffects()) {
            EffectIconRenderer.beginBatch();
            drawEffectsRowIcons(ctx, entry.effects(), centerX, itemsY, effectsLift);
            EffectIconRenderer.endBatch();
        }

        drawOpponentCooldownsStackedIcons(ctx, player, entry.nameplateLayout(), centerX, nameY);

        boolean startedBaseText = beginTextRenderer(textRenderer, SMALL_TEXT_SCALE);
        try {
            if (entry.renderSlots()) {
                drawEquipmentRowText(textRenderer, entry.slots(), entry.enchantLines(), equipmentLayout, itemsY);
            }

            if (entry.renderEffects()) {
                TextRenderer levelTr = cachedLevelTr != null ? cachedLevelTr : textRenderer;
                TextRenderer timeTr = cachedTimeTr != null ? cachedTimeTr : textRenderer;
                drawEffectsRowIconOverlays(textRenderer, levelTr, timeTr, entry.effects(), entry.player().getId(), centerX, itemsY, effectsLift);
            }

            drawOpponentCooldownsStackedText(textRenderer, player, entry.nameplateLayout(), centerX, nameY);
        } finally {
            endTextRenderer(textRenderer, startedBaseText);
        }

        if (entry.renderNameplate() && entry.labelInfo() != null) {
            LabelInfo info = entry.labelInfo();
            NameplateLayout layout = entry.nameplateLayout();
            if (layout != null) {
                TextRenderer nameTr = cachedNameTr != null ? cachedNameTr : textRenderer;
                TextRenderer hpTr = cachedHpTr != null ? cachedHpTr : nameTr;
                boolean clipped = pushNameplateScissor(layout);
                float scale = layout.labelScale();
                double nameX = layout.nameX();
                double nameTextY = layout.nameY();
                boolean startedName = beginTextRenderer(nameTr, scale);
                double cursorX = nameX;
                try {
                    if (!layout.pingText().isEmpty()) {
                        renderNameplateText(nameTr, layout.pingText(), cursorX, nameTextY, resolvePingColor(info.ping()));
                        cursorX += layout.pingWidth() + layout.pingGap();
                    }
                    String prefix = info.pvpPrefix();
                    if (!prefix.isEmpty()) {
                        renderNameplateText(nameTr, prefix, cursorX, nameTextY, pvpPrefixColor.getArgb());
                        cursorX += nameTr.getWidth(prefix);
                    }
                    if (info.styledName() != null) {
                        renderStyledNameplateText(nameTr, info.styledName(), cursorX, nameTextY, CategoryService.getColor(player));
                    } else {
                        renderNameplateText(nameTr, info.name(), cursorX, nameTextY, CategoryService.getColor(player));
                    }
                } finally {
                    endTextRenderer(nameTr, startedName);
                }

                if (!info.hp().isEmpty()) {
                    double hpX = nameX + layout.pingWidth() + layout.pingGap() + layout.nameWidth() + layout.hpGap();
                    renderHealthTag(hpTr, cachedHeartTr, info.hp(), hpX, nameTextY, layout.healthTag(), entry.infoColor());
                }

                if (!layout.distText().isEmpty()) {
                    double distX = nameX + layout.pingWidth() + layout.pingGap() + layout.nameWidth() + layout.hpGap() + layout.hpWidth()
                            + DIST_TEXT_GAP;
                    boolean startedDist = beginTextRenderer(nameTr, scale);
                    try {
                        renderNameplateText(nameTr, layout.distText(), distX, nameTextY, 0xFFD0D0D0);
                    } finally {
                        endTextRenderer(nameTr, startedDist);
                    }
                }
                if (clipped) ScissorFunction.pop();
                drawNameplateTotemBadge(renderer, textRenderer, layout, entry.totemPopCount(), entry.totemPopAnimation());
            }
        }
    }

    private void drawNameplateTotemBadge(UiDrawContext renderer,
                                         TextRenderer fallbackRenderer,
                                         NameplateLayout layout,
                                         int count,
                                         float animation) {
        if (renderer == null || layout == null || !layout.renderTotemBadge()) return;
        if (count <= 0 || animation <= 0.001f) return;

        float anim = Easing.IN_OUT_CUBIC.applyClampedIeee(animation);
        float globalAlpha = (clampAlpha(nameplateAlpha.get()) / 255.0f) * anim * foregroundAlpha;
        if (globalAlpha <= 0.001f) return;

        drawNameplateDivider(
                renderer,
                layout.totemDividerX(),
                layout.totemDividerY(),
                layout.totemDividerW(),
                layout.totemDividerH(),
                globalAlpha
        );

        float blockX = layout.totemBadgeX();
        float blockY = layout.totemBadgeY();
        float blockH = layout.totemBadgeH();
        float iconScale = 0.86f + 0.14f * anim;
        float iconSize = Math.max(1.0f, layout.totemIconSize() * iconScale);
        float iconX = blockX;
        float iconY = blockY + (blockH - iconSize) * 0.5f;
        CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(totemBadgeStack(), iconX, iconY, Math.max(0.1f, iconSize / 16.0f), 911, UiItemComponent.ITEM_OVERLAY_NONE, null));

        String text = "x" + count;
        TextRenderer badgeRenderer = BuiltinFontCatalog.INTER_MEDIUM.renderer(TextRole.LABEL, fallbackRenderer);
        float textScale = TOTEM_BADGE_TEXT_SCALE * (0.94f + 0.06f * anim);
        float textX = iconX + iconSize + TOTEM_BADGE_TEXT_GAP;
        float textH = (float) badgeRenderer.getHeight(false) * textScale;
        float textY = blockY + (blockH - textH) * 0.5f - 0.1f;
        int textColor = withAlpha(0xFFFFFF, Math.round(255.0f * globalAlpha));

        badgeRenderer.begin(textScale, false, false);
        try {
            badgeRenderer.renderOutlined(text, textX, textY, new RenderColor(textColor), NAMEPLATE_OUTLINE_RADIUS, 1.0f);
        } finally {
            badgeRenderer.end();
        }
    }

    private void drawNameplateHead(UiDrawContext renderer, GuiGraphicsExtractor ctx, Player player, NameplateLayout layout) {
        if (ctx == null || layout == null || !layout.renderHead()) return;
        if (!(player instanceof AbstractClientPlayer clientPlayer)) return;

        int alpha = Math.round(clampAlpha(nameplateAlpha.get()) * foregroundAlpha);
        if (alpha <= 0) return;
        float globalAlpha = alpha / 255.0f;

        PlayerHeadRenderer.drawRounded(
                ctx,
                layout.headX(),
                layout.headY(),
                layout.headSize(),
                Math.min(6.0f, layout.headSize() * 0.48f),
                clientPlayer,
                new RenderColor(withAlpha(0xFFFFFF, alpha)),
                true,
                null,
                0.0f,
                false
        );

        drawNameplateDivider(
                renderer,
                layout.dividerX(),
                layout.dividerY(),
                layout.dividerW(),
                layout.dividerH(),
                globalAlpha
        );
    }

    private void drawNameplateDivider(UiDrawContext renderer,
                                      float x,
                                      float y,
                                      float width,
                                      float height,
                                      float globalAlpha) {
        if (renderer == null || width <= 0.0f || height <= 0.0f || globalAlpha <= 0.001f) return;
        float drawWidth = Math.max(0.5f, width);
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(
                x + (width - drawWidth) * 0.5f, y, drawWidth, height,
                withAlpha(REFERENCE_DIVIDER_RGB, Math.round(REFERENCE_DIVIDER_ALPHA * globalAlpha))
        ));
    }

    private void ensureFontCache(TextRenderer fallback) {
        TextRenderer name = Fonts.renderer(TextRole.IDENTITY, fallback);
        TextRenderer hp = BuiltinFontCatalog.INTER_MEDIUM.renderer(TextRole.NUMERIC, name);
        TextRenderer heart = Fonts.renderer(NameTagFontAssets.HEART, name);
        if (heart == name || !heart.hasGlyph(NameTagHealthLayout.HEART_GLYPH.codePointAt(0))) heart = null;
        if (cachedNameTr != name || cachedHpTr != hp || cachedHeartTr != heart) healthLayoutCache.clear();
        cachedNameTr = name;
        cachedHpTr = hp;
        cachedHeartTr = heart;
        cachedLevelTr = BuiltinFontCatalog.INTER_MEDIUM.renderer(TextRole.NUMERIC, fallback);
        cachedTimeTr = BuiltinFontCatalog.INTER_MEDIUM.renderer(TextRole.LABEL, fallback);
    }

    public void onResourceReload() {
        clearAgCache();
        cachedNameTr = null;
        cachedHpTr = null;
        cachedHeartTr = null;
        healthLayoutCache.clear();
        labelCache.clear();
        cachedLevelTr = null;
        cachedTimeTr = null;
        enchantCache.clear();
    }

    private boolean shouldShowDistanceText(Player player) {
        if (!toggles.get(OPTION_SHOW_DISTANCE)) return false;
        if (player == null || mc.player == null) return false;
        if (player != mc.player) return true;
        Freecam freecam = Modules.get(Freecam.class);
        return freecam != null && freecam.isEnabled();
    }

    private ItemStack[] getCachedEquipmentSlots(Player player) {
        UUID id = player.getUUID();
        ItemStack[] slots = slotCache.get(id);
        if (slots == null || slots.length != 5) {
            slots = new ItemStack[5];
            slotCache.put(id, slots);
        }
        slots[0] = player.getItemBySlot(EquipmentSlot.FEET);
        slots[1] = player.getItemBySlot(EquipmentSlot.LEGS);
        slots[2] = player.getItemBySlot(EquipmentSlot.CHEST);
        slots[3] = player.getItemBySlot(EquipmentSlot.HEAD);
        slots[4] = player.getOffhandItem();
        return slots;
    }

    private List<MobEffectInstance> resolveEffects(Player player) {
        UUID id = player.getUUID();
        EffectCache cache = effectCache.computeIfAbsent(id, key -> new EffectCache());
        int tick = player.tickCount;
        if (tick - cache.lastTick >= EFFECT_CACHE_TICKS || cache.effects.isEmpty()) {
            cache.effects = collectEffects(player);
            cache.lastTick = tick;
        }
        return cache.effects;
    }

    private EnchantCache resolveEnchantCache(Player player, ItemStack[] slots) {
        UUID id = player.getUUID();
        EnchantCache cache = enchantCache.computeIfAbsent(id, key -> new EnchantCache());
        int tick = player.tickCount;
        int signature = equipmentSignature(slots);
        if (signature != cache.signature
                || tick - cache.lastTick >= ENCHANT_CACHE_TICKS
                || cache.lines.isEmpty()) {
            List<List<EnchantLine>> lines = buildEnchantLines(slots);
            cache.lines = lines;
            cache.maxLines = maxEnchantLines(lines);
            cache.lastTick = tick;
            cache.signature = signature;
        }
        return cache;
    }

    private float updateTotemPopAnimation(Player player, TotemPopSnapshot snapshot, float dt) {
        if (player == null) return 0.0f;
        UUID id = player.getUUID();
        boolean visible = snapshot != null && snapshot.visible();
        if (visible) {
            totemPopLastCounts.put(id, snapshot.count());
        }

        float current = totemPopAnimations.getOrDefault(id, 0.0f);
        float target = visible ? 1.0f : 0.0f;
        float next = ScalarInterpolation.stepByRateIeee(current, target, dt, TOTEM_BADGE_ANIM_SPEED);
        next = ScalarInterpolation.snapWithinIeee(next, target, 0.001f);

        if (next <= 0.001f && !visible) {
            totemPopAnimations.remove(id);
            totemPopLastCounts.remove(id);
            return 0.0f;
        }

        totemPopAnimations.put(id, next);
        return next;
    }

    private int resolveTotemPopCount(Player player, TotemPopSnapshot snapshot, float animation) {
        if (player == null) return 0;
        if (snapshot != null && snapshot.visible()) {
            return snapshot.count();
        }
        if (animation > 0.001f) {
            return Math.max(0, totemPopLastCounts.getOrDefault(player.getUUID(), 0));
        }
        return 0;
    }

    private void pruneCaches() {
        if (seenIds.isEmpty()) {
            slotCache.clear();
            effectCache.clear();
            enchantCache.clear();
            labelCache.clear();
            totemPopAnimations.clear();
            totemPopLastCounts.clear();
            return;
        }
        slotCache.keySet().removeIf(id -> !seenIds.contains(id));
        effectCache.keySet().removeIf(id -> !seenIds.contains(id));
        enchantCache.keySet().removeIf(id -> !seenIds.contains(id));
        labelCache.keySet().removeIf(id -> !seenIds.contains(id));
        totemPopAnimations.keySet().removeIf(id -> !seenIds.contains(id));
        totemPopLastCounts.keySet().removeIf(id -> !seenIds.contains(id));
    }

    private void drawEquipmentRow(GuiGraphicsExtractor ctx,
                                  Player player,
                                  ItemStack[] slots,
                                  EquipmentLayout layout,
                                  int y) {
        int iconSize = equipIconSize();
        int seed = 0;

        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = slots[i];
            float x = (float) (layout.centers()[i] - iconSize * 0.5);
            if (stack.isEmpty()) continue;

            float scale = iconSize / 16f;
            int overlayFlags = UiItemComponent.ITEM_OVERLAY_COUNT;
            if (toggles.get(OPTION_ITEM_DURABILITY_BAR)) {
                overlayFlags |= UiItemComponent.ITEM_OVERLAY_DURABILITY;
            }
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(stack, x, y, scale, seed++, overlayFlags, null,
                    durabilityStartPercent.get(), 70));
            drawOpponentItemCooldown(player, stack, x, y, scale);
        }
    }

    private void drawOpponentItemCooldown(Player player, ItemStack stack, float x, float y, float scale) {
        if (!shouldRenderOpponentStuff(player)) return;
        if (stack == null || stack.isEmpty()) return;

        Item item = stack.getItem();
        if (!CooldownRegistry.isTracked(item)) return;

        ItemCooldownSnapshot snapshot = OpponentCooldownManager.snapshot(player.getUUID(), item);
        if (!snapshot.visible()) return;
        float progress = snapshot.cooling() ? snapshot.cooldownProgress() : snapshot.usesProgress();
        if (progress <= 0f) return;

        int top = Mth.floor(16.0F * (1.0F - progress));
        int bottom = top + Mth.ceil(16.0F * progress);
        CombatantRenderSystem.ui().drawContext().submit(UiRectComponent.fill(
                x,
                y + top * scale,
                16.0f * scale,
                (bottom - top) * scale,
                snapshot.cooling() ? 0x80FFA500 : 0x706D9DFF
        ));

        // no text inside slot
    }

    private void drawEquipmentRowText(TextRenderer textRenderer, ItemStack[] slots, List<List<EnchantLine>> enchantLines,
                                      EquipmentLayout layout, int y) {
        int iconSize = equipIconSize();

        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = slots[i];
            double center = layout.centers()[i];
            if (stack.isEmpty()) continue;

            List<EnchantLine> ench = enchantLines.get(i);
            if (!ench.isEmpty()) {
                int lineHeight = (int) textRenderer.getHeight(true) + 1;
                int startY = y - 14;
                for (int idx = 0; idx < ench.size(); idx++) {
                    EnchantLine line = ench.get(idx);
                    int lineY = startY - idx * lineHeight;
                    int textX = (int) Math.round(center - textRenderer.getWidth(line.text(), true) * 0.5);
                    renderEquipmentText(textRenderer, line.text(), textX, lineY, line.color());
                }
            }

        }
    }

    private EquipmentLayout computeEquipmentLayout(TextRenderer textRenderer,
                                                    ItemStack[] slots,
                                                    List<List<EnchantLine>> enchantLines,
                                                    double centerX,
                                                    int iconSize,
                                                    int requestedGap,
                                                    double enchantTextScale,
                                                    boolean worldText) {
        if (slots == null || slots.length == 0) return EquipmentLayout.empty();
        double[] widths = new double[slots.length];
        double totalWidth = 0.0;
        double gap = Math.max(ENCHANT_TEXT_MIN_GAP, requestedGap);
        for (int i = 0; i < slots.length; i++) {
            double columnWidth = iconSize;
            List<EnchantLine> lines = enchantLines != null && i < enchantLines.size()
                    ? enchantLines.get(i)
                    : List.of();
            for (EnchantLine line : lines) {
                double textWidth = worldText
                        ? worldTextWidth(textRenderer, RuntimeTextLayout.singleLine(line.text()), enchantTextScale) + 1.0
                        : RuntimeTextLayout.width(textRenderer, line.text(), enchantTextScale, true);
                columnWidth = Math.max(columnWidth,
                        textWidth);
            }
            widths[i] = columnWidth;
            totalWidth += columnWidth;
        }
        totalWidth += Math.max(0, slots.length - 1) * gap;

        double[] centers = new double[slots.length];
        double cursor = centerX - totalWidth * 0.5;
        for (int i = 0; i < widths.length; i++) {
            centers[i] = cursor + widths[i] * 0.5;
            cursor += widths[i] + gap;
        }
        return new EquipmentLayout(centers, totalWidth);
    }

    private int foregroundColor(int argb) {
        return withAlpha(argb, Math.round(((argb >>> 24) & 0xFF) * foregroundAlpha));
    }

    private void renderEquipmentText(TextRenderer textRenderer, String text, double x, double y, int color) {
        textRenderer.renderOutlined(text, x, y, new RenderColor(foregroundColor(color)),
                (float) ENCHANT_OUTLINE_OFFSET, ENCHANT_OUTLINE_ALPHA);
    }

    private NameTagHealthLayout healthTagLayout(TextRenderer hpRenderer, LabelInfo info, float nameScale,
                                                double nameLineHeight, boolean worldText) {
        if (info.hp().isEmpty()) return NameTagHealthLayout.EMPTY;
        boolean showHeart = info.healthValue() && cachedHeartTr != null;
        double numberScale = info.healthValue() ? nameScale * NameTagHealthLayout.HEALTH_SCALE : nameScale;
        HealthLayoutKey key = new HealthLayoutKey(info.hp(), info.healthValue(), showHeart, worldText,
                nameScale, nameLineHeight, Fonts.generation(), worldText ? null : ViewportContext.current(),
                !worldText && RenderWarpStack.active());
        NameTagHealthLayout cached = healthLayoutCache.get(key);
        if (cached != null) return cached;
        double numberWidth = healthTextWidth(hpRenderer, info.hp(), numberScale, worldText);
        if (numberWidth <= 0.0) return NameTagHealthLayout.EMPTY;
        double numberHeight = layoutTextHeight(hpRenderer, numberScale, worldText);
        double heartWidth = showHeart
                ? healthTextWidth(cachedHeartTr, NameTagHealthLayout.HEART_GLYPH, numberScale, worldText) : 0.0;
        NameTagHealthLayout layout = NameTagHealthLayout.measure(nameLineHeight, numberScale, numberWidth,
                numberHeight, heartWidth);
        if (healthLayoutCache.size() >= HEALTH_LAYOUT_CACHE_LIMIT) healthLayoutCache.clear();
        healthLayoutCache.put(key, layout);
        return layout;
    }

    // Literal health values and icon glyphs must bypass player-name substitution.
    private static TextRenderer healthTextSource(TextRenderer renderer) {
        TextRenderer primary = LanguageFallbackTextRenderer.customPrimary(renderer);
        return primary != null ? primary : renderer;
    }

    private static double healthTextWidth(TextRenderer renderer, String text, double scale, boolean worldText) {
        if (worldText) return worldTextWidth(renderer, text, scale);
        boolean started = !renderer.isBuilding();
        if (started) renderer.begin(scale, true, false);
        try {
            return healthTextSource(renderer).getWidth(text);
        } finally {
            endTextRenderer(renderer, started);
        }
    }

    private void renderHealthTag(TextRenderer textRenderer, TextRenderer heartRenderer, String value,
                                 double x, double y, NameTagHealthLayout layout, int valueColor) {
        if (value == null || value.isEmpty() || layout.width() <= 0.0) return;
        if (layout.hasHeart() && heartRenderer != null) {
            boolean startedHeart = beginTextRenderer(heartRenderer, layout.scale());
            try {
                renderNameplateText(healthTextSource(heartRenderer), NameTagHealthLayout.HEART_GLYPH, x, y + layout.heartY(),
                        NameTagHealthLayout.HEART_COLOR);
            } finally {
                endTextRenderer(heartRenderer, startedHeart);
            }
        }
        boolean startedHp = beginTextRenderer(textRenderer, layout.scale());
        try {
            renderNameplateText(healthTextSource(textRenderer), value, x + layout.numberX(), y + layout.numberY(), valueColor);
        } finally {
            endTextRenderer(textRenderer, startedHp);
        }
    }

    private static void drawWorldHealthTag(Renderer3D renderer,
                                           WorldBillboardRenderer.Basis basis,
                                           TextRenderer textRenderer,
                                           TextRenderer heartRenderer,
                                           String value,
                                           Vec3 anchor,
                                           double x,
                                           double y,
                                           NameTagHealthLayout layout,
                                           double worldScale,
                                           int valueColor,
                                           float alpha) {
        if (value == null || value.isEmpty() || layout.width() <= 0.0) return;
        if (layout.hasHeart() && heartRenderer != null) {
            drawWorldText(renderer, basis, heartRenderer, NameTagHealthLayout.HEART_GLYPH, anchor,
                    x, y + layout.heartY(), layout.scale(), worldScale, NameTagHealthLayout.HEART_COLOR, alpha);
        }
        drawWorldText(renderer, basis, textRenderer, value, anchor, x + layout.numberX(), y + layout.numberY(),
                layout.scale(), worldScale, valueColor, alpha);
    }

    private void renderNameplateText(TextRenderer textRenderer, String text, double x, double y, int color) {
        if (text == null || text.isEmpty()) return;
        textRenderer.renderOutlined(text, x, y, new RenderColor(foregroundColor(color)),
                NAMEPLATE_OUTLINE_RADIUS, 1.0f);
    }

    private void renderStyledNameplateText(TextRenderer textRenderer, Component text, double x, double y, int defaultColor) {
        if (text == null) return;
        List<TextRenderUtil.Part> parts = TextRenderUtil.flattenStyled(text, defaultColor);
        double cursorX = x;
        for (TextRenderUtil.Part part : parts) {
            renderNameplateText(textRenderer, part.text(), cursorX, y, part.color());
            cursorX += textRenderer.getWidth(part.text());
        }
    }

    private boolean shouldUseTabNames() {
        return nameplateExtras.get(OPTION_TAB_NAMES);
    }

    private boolean shouldShowPingText() {
        return nameplateExtras.get(OPTION_PING);
    }

    private int getPlayerPing(Player player) {
        if (player == null || mc == null || mc.getConnection() == null) return -1;
        PlayerInfo entry = mc.getConnection().getPlayerInfo(player.getUUID());
        return entry != null ? entry.getLatency() : -1;
    }

    private void drawEffectsIcons(GuiGraphicsExtractor ctx, List<MobEffectInstance> effects, int x, int y) {
        if (effects.isEmpty()) return;

        int cursorY = y;
        EffectIconRenderer.beginBatch();
        for (MobEffectInstance inst : effects) {
            EffectIconRenderer.draw(ctx, inst, x, cursorY, ICON_SIZE, foregroundColor(0xFFFFFFFF));
            cursorY += EFFECT_LINE_HEIGHT;
        }
        EffectIconRenderer.endBatch();
    }

    private void drawEffectsText(TextRenderer textRenderer, List<MobEffectInstance> effects, int entityId, int x, int y) {
        if (effects.isEmpty()) return;

        int cursorY = y;
        for (MobEffectInstance inst : effects) {
            int textX = x + ICON_SIZE + 6;
            int textY = cursorY + 4;
            String dur = formatDuration(entityId, inst);
            String name = I18n.get(inst.getEffect().value().getDescriptionId());
            int level = inst.getAmplifier() + 1;

            if (!dur.isEmpty()) {
                String seg = dur + " ";
                renderNameplateText(textRenderer, seg, textX, textY, 0xFFFFFFFF);
                textX += (int) textRenderer.getWidth(seg, false);
            }
            renderNameplateText(textRenderer, name, textX, textY, 0xFFFFFFFF);
            textX += (int) textRenderer.getWidth(name, false);
            if (level > 1) {
                String lvl = " " + level;
                renderNameplateText(textRenderer, lvl, textX, textY, EFFECT_LEVEL_COLOR);
            }
            cursorY += EFFECT_LINE_HEIGHT;
        }
    }

    private void drawEffectIconOverlays(TextRenderer baseRenderer, TextRenderer levelRenderer, TextRenderer timeRenderer,
                                        List<MobEffectInstance> effects, int entityId, int x, int y) {
        if (effects.isEmpty()) return;

        TextRenderer levelTr = levelRenderer == null ? baseRenderer : levelRenderer;
        TextRenderer timeTr = timeRenderer == null ? baseRenderer : timeRenderer;

        boolean startedLevel = beginTextRenderer(levelTr, SMALL_TEXT_SCALE);
        boolean startedTime = timeTr != levelTr && beginTextRenderer(timeTr, SMALL_TEXT_SCALE);

        int levelHeight = (int) levelTr.getHeight(false);
        int timeHeight = (int) timeTr.getHeight(false);
        int levelGap = scaleRow(EFFECT_ROW_LEVEL_GAP);
        int timeGap = scaleRow(EFFECT_ROW_TIME_GAP);

        int cursorY = y;
        for (MobEffectInstance inst : effects) {
            int level = inst.getAmplifier() + 1;
            String dur = formatDuration(entityId, inst);

            int iconX = x;
            int iconY = cursorY;

            if (!dur.isEmpty()) {
                int timeW = (int) timeTr.getWidth(dur, false);
                int timeX = iconX + (ICON_SIZE - timeW) / 2;
                int timeY = iconY - timeHeight - 1;
                renderNameplateText(timeTr, dur, timeX, timeY, EFFECT_TIME_COLOR);
            }

            if (level > 1) {
                String lvl = String.valueOf(level);
                int levelW = (int) levelTr.getWidth(lvl, false);
                int levelX = iconX + (ICON_SIZE - levelW) / 2;
                int levelY = !dur.isEmpty()
                        ? (iconY - timeHeight - 1 - levelHeight - 1)
                        : (iconY - levelHeight - 1);
                renderNameplateText(levelTr, lvl, levelX, levelY, EFFECT_LEVEL_STACK_COLOR);
            }
            cursorY += EFFECT_LINE_HEIGHT;
        }

        endTextRenderer(levelTr, startedLevel);
        endTextRenderer(timeTr, startedTime);
    }

    private void drawEffectsRowIconOverlays(TextRenderer baseRenderer, TextRenderer levelRenderer, TextRenderer timeRenderer,
                                            List<MobEffectInstance> effects, int entityId, int centerX, int itemsY, int lift) {
        if (effects.isEmpty()) return;

        TextRenderer levelTr = levelRenderer == null ? baseRenderer : levelRenderer;
        TextRenderer timeTr = timeRenderer == null ? baseRenderer : timeRenderer;

        float rowTextScale = SMALL_TEXT_SCALE * EFFECT_ROW_SCALE;
        boolean startedLevel = beginTextRenderer(levelTr, rowTextScale);
        boolean startedTime = timeTr != levelTr && beginTextRenderer(timeTr, rowTextScale);

        int levelHeight = (int) levelTr.getHeight(false);
        int timeHeight = (int) timeTr.getHeight(false);
        int levelGap = scaleRow(EFFECT_ROW_LEVEL_GAP);
        int timeGap = scaleRow(EFFECT_ROW_TIME_GAP);

        int count = effects.size();
        int iconSize = scaleRow(ICON_SIZE);
        int gap = scaleRow(EFFECT_ROW_ICON_GAP);
        int rowGap = scaleRow(EFFECT_ROW_GAP);
        int rowW = count * iconSize + Math.max(0, count - 1) * gap;
        int startX = centerX - rowW / 2;
        int iconY = itemsY - iconSize - rowGap - lift;

        for (int i = 0; i < effects.size(); i++) {
            MobEffectInstance inst = effects.get(i);
            int level = inst.getAmplifier() + 1;
            String dur = formatDuration(entityId, inst);

            int iconX = startX + i * (iconSize + gap);

            if (!dur.isEmpty()) {
                int timeW = (int) timeTr.getWidth(dur, false);
                int timeX = iconX + (iconSize - timeW) / 2;
                int timeY = (level > 1)
                        ? (iconY - levelHeight - levelGap - timeHeight - timeGap)
                        : (iconY - timeHeight - levelGap);
                renderNameplateText(timeTr, dur, timeX, timeY, EFFECT_TIME_COLOR);
            }

            if (level > 1) {
                String lvl = roman(level);
                int levelW = (int) levelTr.getWidth(lvl, false);
                int levelX = iconX + (iconSize - levelW) / 2;
                int levelY = iconY - levelHeight - levelGap;
                renderNameplateText(levelTr, lvl, levelX, levelY, EFFECT_LEVEL_STACK_COLOR);
            }
        }

        endTextRenderer(levelTr, startedLevel);
        endTextRenderer(timeTr, startedTime);
    }

    private void drawEffectsRowIcons(GuiGraphicsExtractor ctx, List<MobEffectInstance> effects, int centerX, int itemsY, int lift) {
        if (effects.isEmpty()) return;
        int count = effects.size();
        int iconSize = scaleRow(ICON_SIZE);
        int gap = scaleRow(EFFECT_ROW_ICON_GAP);
        int rowGap = scaleRow(EFFECT_ROW_GAP);
        int rowW = count * iconSize + Math.max(0, count - 1) * gap;
        int startX = centerX - rowW / 2;
        int y = itemsY - iconSize - rowGap - lift;

        for (int i = 0; i < effects.size(); i++) {
            int x = startX + i * (iconSize + gap);
            EffectIconRenderer.draw(ctx, effects.get(i), x, y, iconSize, foregroundColor(0xFFFFFFFF));
        }
    }

    private int computeEnchantLift(TextRenderer textRenderer, int maxLines) {
        if (!toggles.get(OPTION_SHOW_ARMOR_ROW)) return 0;
        if (maxLines <= 0) return 6;
        int lineHeight = (int) Math.round(textRenderer.getHeight(true) * SMALL_TEXT_SCALE) + 1;
        return 6 + maxLines * lineHeight;
    }

    private LabelInfo buildLabelInfo(Player player) {
        long tick = mc.level != null ? mc.level.getGameTime() : Long.MIN_VALUE;
        boolean showHealth = toggles.get(OPTION_SHOW_HEALTH);
        boolean creative = isCreative(player);
        boolean gradient = "Gradient".equalsIgnoreCase(hpColorMode.get());
        int signature = (shouldUseTabNames() ? 1 : 0)
                | (pvpPrefix.get() ? 2 : 0)
                | (shouldShowPingText() ? 4 : 0)
                | (hpDecimals.get() ? 8 : 0)
                | (showHealth ? 16 : 0)
                | (gradient ? 32 : 0)
                | (creative ? 64 : 0);
        var frame = CombatantRenderSystem.currentContext();
        long frameId = frame != null ? frame.frameId() : Long.MIN_VALUE;
        UUID id = player.getUUID();
        LabelCacheEntry cached = labelCache.get(id);
        boolean sameLabel = cached != null && cached.tick == tick && cached.signature == signature && cached.player == player;
        if (sameLabel && frame != null && cached.frameId == frameId) return cached.info;
        PlayerHealthResolver.HealthSnapshot health = showHealth && !creative ? PlayerHealthResolver.resolve(player) : null;
        float entityMax = health != null ? player.getMaxHealth() : 0.0f;
        if (sameLabel && Objects.equals(cached.health, health) && Float.compare(cached.entityMax, entityMax) == 0) {
            cached.frameId = frameId;
            return cached.info;
        }
        LabelInfo info = computeLabelInfo(player, creative, health, entityMax, gradient);
        labelCache.put(id, new LabelCacheEntry(tick, signature, player, health, entityMax, info, frameId));
        return info;
    }

    private LabelInfo computeLabelInfo(Player player, boolean creative, PlayerHealthResolver.HealthSnapshot health,
                                       float entityMax, boolean gradient) {
        Component styledName = resolveNameplateText(player);
        String name = styledName == null ? "" : styledName.getString();
        String prefix = "";
        if (pvpPrefix.get() && PvpTargetState.isTargetInPvp(player.getUUID())) {
            prefix = "[PVP] ";
        }
        int ping = getPlayerPing(player);
        String pingText = shouldShowPingText() && ping >= 0 ? ping + "ms" : "";
        if (creative) {
            return new LabelInfo(prefix, styledName, name, ping, pingText, "GM", PlayerRelations.get().colorStaff(), false);
        }
        if (health == null) {
            return new LabelInfo(prefix, styledName, name, ping, pingText, "", INFO_COLOR_DEFAULT, false);
        }
        String hp = Float.isFinite(health.totalHealth()) && health.totalHealth() >= 0.0f
                ? formatHealth(health.totalHealth()) : "?";
        int color = gradient ? HealthColor.gradientArgb(HealthColor.sample(health.totalHealth(), health.maxHealth(),
                health.absorption(), health.fromTabList(), entityMax)) : STATIC_HP_COLOR;
        return new LabelInfo(prefix, styledName, name, ping, pingText, hp, color, true);
    }

    private Component resolveNameplateText(Player player) {
        if (player == null) return Component.empty();
        String fallback = player.getGameProfile().name();
        if (!shouldUseTabNames()) {
            Component display = player.getDisplayName();
            Component resolved = display != null ? display : Component.literal(fallback);
            Component sanitized = normalizeNameplateComponent(resolved);
            return sanitized.getString().isBlank() ? Component.literal(fallback) : sanitized;
        }

        var handler = mc.getConnection();
        if (handler == null) return Component.literal(fallback);
        PlayerInfo entry = handler.getPlayerInfo(player.getUUID());
        if (entry == null) return Component.literal(fallback);

        Component displayName = entry.getTabListDisplayName();
        if (displayName == null) return Component.literal(fallback);

        Component parsed = normalizeNameplateComponent(displayName);
        if (parsed == null || parsed.getString().isBlank()) return Component.literal(fallback);
        return parsed;
    }

    private static Component normalizeNameplateComponent(Component value) {
        if (value == null) return Component.empty();
        return RuntimeTextLayout.singleLine(LegacyTextUtil.convertLegacyCodesRobust(value));
    }

    private String formatHealth(float hp) {
        if (hpDecimals.get()) {
            return formatTenths(hp);
        }
        int value = (int) Math.ceil(hp);
        return String.valueOf(value);
    }

    private String formatTenths(float value) {
        int tenth = Math.round(value * 10f);
        int whole = tenth / 10;
        int frac = Math.abs(tenth % 10);
        return whole + "." + frac;
    }

    private boolean isCreative(Player player) {
        if (player.isCreative()) return true;
        var handler = mc.getConnection();
        if (handler == null) return false;
        PlayerInfo entry = handler.getPlayerInfo(player.getUUID());
        if (entry == null) return false;
        GameType mode = entry.getGameMode();
        return mode == GameType.CREATIVE;
    }

    private String formatEffectText(int entityId, MobEffectInstance inst) {
        String name = I18n.get(inst.getEffect().value().getDescriptionId());
        int level = inst.getAmplifier() + 1;
        if (level > 1) name = name + " " + level;
        String dur = formatDuration(entityId, inst);
        return dur.isEmpty() ? name : dur + " " + name;
    }

    private String formatDuration(int entityId, MobEffectInstance inst) {
        if (StatusEffectTracker.shouldHideDuration(entityId, inst.getEffect())) return "";
        int ticks = inst.getDuration();
        if (ticks < 0 || ticks >= 32767) return "";
        int totalSeconds = Math.max(0, ticks / 20);
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        if (seconds < 10) return minutes + ":0" + seconds;
        return minutes + ":" + seconds;
    }

    private List<MobEffectInstance> collectEffects(Player player) {
        return StatusEffectView.collectHudEffects(player);
    }

    private String roman(int n) {
        if (n <= 0) return String.valueOf(n);
        int value = n;
        StringBuilder sb = new StringBuilder();
        int[] vals = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] syms = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        for (int i = 0; i < vals.length; i++) {
            while (value >= vals[i]) {
                value -= vals[i];
                sb.append(syms[i]);
            }
        }
        return sb.toString();
    }

    private List<EnchantLine> formatEnchantments(ItemStack stack) {
        List<EnchantLine> parts = new ArrayList<>();

        ItemEnchantments enchComp = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchComp.entrySet()) {
            Holder<Enchantment> ref = entry.getKey();
            int level = entry.getIntValue();
            if (level <= 0) continue;

            ResourceKey<Enchantment> key = ref.unwrapKey().orElse(null);
            if (key == null) continue;

            EnchantMeta meta = EnchantRegistry.REGISTRY.get(key);
            if (meta == null) continue;

            Enchantment value = ref.value();
            boolean singleLevel = value.getMaxLevel() == 1;
            boolean overMax = EnchantUtil.isInvalidLevel(ref, level);
            if (!isEnchantEnabled(meta.category(), meta.key())
                    && !(illegalEnchantsAlways.get() && overMax)) {
                continue;
            }

            String shortName = limitCodePoints(meta.shortName(), ENCHANT_NAME_MAX_CODEPOINTS);
            String text = singleLevel && level == 1
                    ? shortName
                    : shortName + level;

            int color = overMax
                    ? IllegalItemUtil.illegalColor()
                    : (level == value.getMaxLevel() ? TopEnchantUtil.topColor() : 0xFFFFFFFF);

            parts.add(new EnchantLine(text, color));
        }

        return parts;
    }

    private static String limitCodePoints(String value, int maxCodePoints) {
        if (value == null || value.isEmpty() || maxCodePoints <= 0) return "";
        int count = value.codePointCount(0, value.length());
        if (count <= maxCodePoints) return value;
        return value.substring(0, value.offsetByCodePoints(0, maxCodePoints));
    }

    private boolean isEnchantEnabled(String category, String path) {
        BooleanGroupValue group = switch (category) {
            case "armor" -> enchantArmor;
            case "melee" -> enchantMelee;
            case "tools" -> enchantTools;
            case "bow" -> enchantBow;
            case "fishing" -> enchantFishing;
            case "trident" -> enchantTrident;
            case "crossbow" -> enchantCrossbow;
            case "mace" -> enchantMace;
            default -> enchantOther;
        };
        if (path == null) return false;
        for (var option : group.options()) {
            if (option.id().equals(path)) return option.selected();
        }
        return false;
    }

    private boolean shouldRenderOpponentStuff(Player p) {
        if (p == null || mc.player == null) return false;
        if (p == mc.player) return false;
        if (!opponentAppleCooldowns.get()) return false;
        if (!isOpponentAppleTrackingEnabled()) return false;
        if (!PvpTargetState.isTargetInPvp(p.getUUID()) && !hasOpponentCooldowns(p.getUUID())) return false;
        double maxDist = OPPONENT_DISTANCE;
        return !(maxDist > 0) || !(mc.player.distanceToSqr(p) > maxDist * maxDist);
    }

    private boolean isOpponentAppleTrackingEnabled() {
        PvpCooldowns mod = Modules.get(PvpCooldowns.class);
        return mod != null && mod.isSystemEnabled();
    }

    private void drawOpponentCooldownsStackedIcons(GuiGraphicsExtractor ctx, Player player, NameplateLayout layout, int centerX, int nameY) {
        if (!shouldRenderOpponentStuff(player)) return;

        int startX = computeOpponentStackX(layout, centerX);
        int startY = computeOpponentStackY(nameY);

        int y = startY;
        int seed = 0;
        for (Item item : CooldownRegistry.trackedItems()) {
            ItemCooldownSnapshot snapshot = OpponentCooldownManager.snapshot(player.getUUID(), item);
            if (!snapshot.visible()) continue;

            ItemStack icon = new ItemStack(item);
            float scale = ICON_SIZE / 16f;
            CombatantRenderSystem.ui().drawContext().submit(UiItemComponent.at(icon, startX, y, scale, seed++, UiItemComponent.ITEM_OVERLAY_NONE, null));

            y += EFFECT_LINE_HEIGHT;
        }
    }

    private void drawOpponentCooldownsStackedText(TextRenderer textRenderer, Player player, NameplateLayout layout, int centerX, int nameY) {
        if (!shouldRenderOpponentStuff(player)) return;

        int startX = computeOpponentStackX(layout, centerX);
        int startY = computeOpponentStackY(nameY);

        int timeColor = PvpTargetState.isTargetInPvp(player.getUUID())
                ? OPP_TIME_COLOR
                : OPP_TIME_COLOR_GRACE;
        int y = startY;
        for (Item item : CooldownRegistry.trackedItems()) {
            ItemCooldownSnapshot snapshot = OpponentCooldownManager.snapshot(player.getUUID(), item);
            if (!snapshot.visible()) continue;

            String prefix = snapshot.compactText();
            if (!prefix.isEmpty()) {
                int textX = startX + ICON_SIZE + 6;
                int textY = y + 4;
                renderNameplateText(textRenderer, prefix + " ", textX, textY,
                        snapshot.cooling() ? timeColor : OPP_TIME_COLOR_GRACE);
            }

            y += EFFECT_LINE_HEIGHT;
        }
    }

    private Vec3 obtainEntityLerpedPos(Entity e, float tickDelta) {
        try {
            return e.getPosition(tickDelta);
        } catch (NoSuchMethodError ex) {
            if (e instanceof IEntity access) {
                return access.get$InstantRenderPos().lerp(e.position(), tickDelta);
            }
            return e.position();
        }
    }

    private ScreenRect projectBoxScreen(AABB box, float tickDelta) {
        ScreenSpaceOverlay2D.ScreenRect r = ScreenSpaceOverlay2D.projectBox(box, tickDelta);
        return r == null ? null : new ScreenRect(r.minX(), r.minY(), r.maxX(), r.maxY());
    }

    private ItemStack[] getEquipmentSlots(Player player) {
        ItemStack off = player.getOffhandItem();
        ItemStack boots = player.getItemBySlot(EquipmentSlot.FEET);
        ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS);
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        return new ItemStack[]{boots, legs, chest, head, off};
    }

    private List<List<EnchantLine>> buildEnchantLines(ItemStack[] slots) {
        List<List<EnchantLine>> result = new ArrayList<>(slots.length);
        for (ItemStack stack : slots) {
            if (stack.isEmpty()) {
                result.add(List.of());
                continue;
            }
            List<EnchantLine> lines = formatEnchantments(stack);
            result.add(lines.isEmpty() ? List.of() : lines);
        }
        return result;
    }

    private int maxEnchantLines(List<List<EnchantLine>> lines) {
        int max = 0;
        for (List<EnchantLine> entry : lines) {
            int size = entry.size();
            if (size > max) max = size;
        }
        return max;
    }

    private enum PresentationMode implements EnumValue.IdProvider {
        TWO_D("2d"),
        THREE_D("3d"),
        HYBRID("hybrid");

        private final String id;

        PresentationMode(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }
    }

    private static final class EffectCache {
        int lastTick = -1;
        List<MobEffectInstance> effects = List.of();
    }

    private static final class EnchantCache {
        int lastTick = -1;
        int signature = 0;
        List<List<EnchantLine>> lines = List.of();
        int maxLines = 0;
    }

    private record ScreenRect(double minX, double minY, double maxX, double maxY) {
    }

    private record NameplateLayout(int nameX, int nameY, int width, int height, float labelScale,
                                   String pingText, String distText, float bgX, float bgY, float bgW, float bgH,
                                   int pingWidth, int pingGap, int nameWidth, int hpWidth, int hpGap,
                                   NameTagHealthLayout healthTag, boolean renderHead, float headX, float headY, float headSize,
                                   float dividerX, float dividerY, float dividerW, float dividerH,
                                   boolean renderTotemBadge, float totemDividerX, float totemDividerY,
                                   float totemDividerW, float totemDividerH, float totemBadgeX, float totemBadgeY,
                                   float totemBadgeW, float totemBadgeH, float totemIconSize) {
    }

    private record EnchantLine(String text, int color) {
    }

    private record EquipmentLayout(double[] centers, double rowWidth) {
        private static EquipmentLayout empty() {
            return new EquipmentLayout(new double[0], 0.0);
        }
    }

    private record WorldRenderEntry(Player player,
                                    Vec3 anchor,
                                    Vec3 bottomAnchor,
                                    double distance,
                                    double worldScale,
                                    float alpha,
                                    boolean renderNameplate,
                                    boolean renderSlots,
                                    boolean renderEffects,
                                    ItemStack[] slots,
                                    List<List<EnchantLine>> enchantLines,
                                    int maxEnchantLines,
                                    List<MobEffectInstance> effects,
                                    int totemPopCount,
                                    float totemPopAnimation,
                                    ItemStack mainHand,
                                    boolean renderMainHand,
                                    ItemStack[] worldItems) {
    }

    private record MainHandLayout(float x, float y, float width, float height,
                                  float iconX, float iconY, float iconSize,
                                  float textX, float textY, float textScale, Component text) {
    }

    private record RenderEntry(Player player, double dist, int centerX, int nameY, int itemsY,
                               boolean renderSlots, boolean renderNameplate,
                               boolean renderEffects, LabelInfo labelInfo, int infoColor,
                               NameplateLayout nameplateLayout, ItemStack mainHand, MainHandLayout mainHandLayout,
                               ItemStack[] slots, List<List<EnchantLine>> enchantLines, int maxEnchantLines,
                               List<MobEffectInstance> effects, int totemPopCount, float totemPopAnimation,
                               float presentationAlpha) {
    }

    private record LabelInfo(String pvpPrefix, Component styledName, String name, int ping, String pingText, String hp,
                             int infoColor, boolean healthValue) {
    }

    private static final class LabelCacheEntry {
        final long tick;
        final int signature;
        final Player player;
        final PlayerHealthResolver.HealthSnapshot health;
        final float entityMax;
        final LabelInfo info;
        long frameId;

        LabelCacheEntry(long tick, int signature, Player player, PlayerHealthResolver.HealthSnapshot health,
                        float entityMax, LabelInfo info, long frameId) {
            this.tick = tick;
            this.signature = signature;
            this.player = player;
            this.health = health;
            this.entityMax = entityMax;
            this.info = info;
            this.frameId = frameId;
        }
    }

    private record HealthLayoutKey(String text, boolean healthValue, boolean showHeart, boolean worldText,
                                   float nameScale, double nameLineHeight, long fontGeneration,
                                   ViewportContext viewport, boolean warped) {
    }
}
