/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.misc;

import combatant.client.config.DisableSettingI18n;
import combatant.client.config.SettingId;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.events.EventHandler;
import combatant.client.events.impl.PacketEvent;
import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.features.module.Module;
import combatant.client.features.module.ModuleCategory;
import combatant.client.features.module.ModuleInfo;
import combatant.client.features.module.ModuleSubcategory;
import combatant.client.features.module.modules.feedback.DamageFeedback;
import combatant.client.util.sound.SoundOptions;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

@ModuleInfo(id = "killsound", displayName = "KillSound", category = ModuleCategory.MISC,
        subcategory = ModuleSubcategory.CLIENT, description = "module.killsound.description")
public final class KillSound extends Module {
    @DisableSettingI18n(name = false, options = true)
    @SettingId("sound") private final EnumValue<HitSounds.SoundType> sound =
            new EnumValue<>("killSoundSound", HitSounds.SoundType.CRITICAL, HitSounds.SoundType.values());
    @SettingId("volume") private final NumberValue<Float> volume = new NumberValue<>("killSoundVolume", 0.8f, 0f, 1f);
    @SettingId("mobs") private final BooleanValue mobs = new BooleanValue("killSoundMobs", false);

    private final DamageFeedback feedback = new DamageFeedback();
    private final Credits<LivingEntity> credits = new Credits<>();

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (!isEnabled() || event.isCancelled()) return;
        if (event.getPacket() instanceof ClientboundEntityEventPacket packet) {
            // A death and removal can both arrive between client ticks.
            byte status = packet.getEventId();
            if (status != EntityEvent.DEATH && status != EntityEvent.PROTECTED_FROM_DEATH) return;
            var mc = Minecraft.getInstance();
            var level = mc.level;
            if (level == null) return;
            mc.execute(() -> {
                if (!isEnabled() || level != mc.level || !(packet.getEntity(level) instanceof LivingEntity target)) return;
                if (credits.take(target, Util.getMillis()) && status == EntityEvent.DEATH
                        && (target instanceof Player || mobs.get())) play();
            });
        } else {
            feedback.receive(event, this::onDamage);
        }
    }

    private void onDamage(LivingEntity target, boolean local) {
        credits.record(target, local && (target instanceof Player || mobs.get()), Util.getMillis());
    }

    @Override
    public void onTick() {
        var mc = Minecraft.getInstance();
        if (!isEnabled() || credits.pending.isEmpty()) return;
        int kills = credits.consume(Util.getMillis(),
                target -> mc.player != null && target.level() == mc.level && !target.isRemoved()
                        && (target instanceof Player || mobs.get()),
                target -> target.getHealth() <= 0);
        for (int i = 0; i < kills; i++) play();
    }

    private void play() {
        if (volume.get() > 0) sound.get().play(SoundOptions.gain(volume.get()));
    }

    // Keep entity identity so a replacement with a reused network ID cannot inherit a hit.
    static final class Credits<T> {
        private static final long MAX_AGE_MS = 30_000L;
        private final Map<T, Long> pending = new IdentityHashMap<>();

        boolean take(T target, long now) {
            Long hit = pending.remove(target);
            return hit != null && now - hit <= MAX_AGE_MS;
        }

        void record(T target, boolean local, long now) {
            if (local) pending.put(target, now);
            else pending.remove(target);
        }

        int consume(long now, Predicate<T> eligible, Predicate<T> dead) {
            int count = 0;
            var iterator = pending.entrySet().iterator();
            while (iterator.hasNext()) {
                var credit = iterator.next();
                if (now - credit.getValue() > MAX_AGE_MS || !eligible.test(credit.getKey())) {
                    iterator.remove();
                } else if (dead.test(credit.getKey())) {
                    iterator.remove();
                    count++;
                }
            }
            return count;
        }

        void clear() {
            pending.clear();
        }
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @Override
    public void onDisable() {
        reset();
    }

    private void reset() {
        feedback.reset();
        Minecraft.getInstance().execute(credits::clear);
    }
}
