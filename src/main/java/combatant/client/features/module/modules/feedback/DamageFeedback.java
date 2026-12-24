/*
 * Combatant Client, copyright (c) 2026 pivosos2007. GPL-3.0-only.
 */
package combatant.client.features.module.modules.feedback;

import combatant.client.events.impl.PacketEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.LivingEntity;

public final class DamageFeedback {
    private volatile long generation;

    public void reset() {
        generation++;
    }

    public void receive(PacketEvent.Receive event, Listener listener) {
        if (event.isCancelled() || !(event.getPacket() instanceof ClientboundDamageEventPacket packet)) return;
        Minecraft mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        long token = generation;
        mc.execute(() -> {
            if (token != generation || level != mc.level || mc.player == null) return;
            if (!(level.getEntity(packet.entityId()) instanceof LivingEntity target) || target == mc.player) return;
            boolean local = false;
            try {
                var source = packet.getSource(level);
                if (source != null) {
                    var attacker = source.getEntity();
                    local = (attacker != null ? attacker : source.getDirectEntity()) == mc.player;
                }
            } catch (RuntimeException ignored) {
                // An unresolved source must also revoke any previous local kill credit.
            }
            listener.onDamage(target, local);
        });
    }

    @FunctionalInterface
    public interface Listener {
        void onDamage(LivingEntity target, boolean local);
    }
}
