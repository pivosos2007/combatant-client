/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.runtime;

import com.mojang.blaze3d.platform.IconSet;
import combatant.client.util.logging.DebugLog;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Window branding policy shared by startup and panic transitions. Window updates run on the Minecraft client thread. */
public enum WindowBranding implements RuntimeShutdownParticipant, RuntimeResumeParticipant {
    INSTANCE;

    /**
     * Selects the same branding for the first title and icon before client activation.
     *
     * @param state runtime state at the point of title or icon selection
     * @return {@code true} only during boot and active play
     */
    public static boolean enabled(ClientRuntimeState state) {
        return state == ClientRuntimeState.BOOTING || state == ClientRuntimeState.ACTIVE;
    }

    /**
     * Selects the complete Intake set in Minecraft 26.3 size order.
     * Resource lookup is eager. Opening and decoding happen later in the window code,
     * so a failure there cannot trigger the missing-resource fallback.
     *
     * @param state runtime state when the window requests icons
     * @param vanilla borrowed suppliers for the current release or snapshot
     * @return the original list by identity when disabled or any URL is missing,
     *         otherwise a new list whose suppliers each open a fresh caller-owned stream
     */
    public static List<IoSupplier<InputStream>> icons(ClientRuntimeState state, List<IoSupplier<InputStream>> vanilla) {
        if (!enabled(state)) return vanilla;
        List<IoSupplier<InputStream>> icons = new ArrayList<>();
        for (int size : new int[]{256, 128, 48, 32, 16}) {
            URL resource = WindowBranding.class.getResource("/assets/combatant/icons/icon_" + size + "x" + size + ".png");
            if (resource == null) return vanilla;
            icons.add(resource::openStream);
        }
        return icons;
    }

    @Override
    public String id() {
        return "window-branding";
    }

    /**
     * Schedules vanilla window selection after the runtime enters panic.
     *
     * @param context transition that triggered the refresh
     */
    @Override
    public void shutdown(RuntimeShutdownContext context) {
        refresh();
    }

    /**
     * Requests a fresh title and icon set after soft panic ends.
     *
     * @param reason runtime-provided resumption reason
     */
    @Override
    public void resume(String reason) {
        refresh();
    }

    /**
     * Dispatches both updates through the Minecraft client executor. The mixins sample
     * runtime state at execution time. Missing clients or windows skip the update.
     * Icon I/O failure is logged and leaves the title update in effect.
     */
    private static void refresh() {
        Minecraft client = Minecraft.getInstance();
        if (client == null) return;
        client.execute(() -> {
            if (client.getWindow() == null) return;
            client.updateTitle();
            IconSet set = SharedConstants.getCurrentVersion().stable() ? IconSet.RELEASE : IconSet.SNAPSHOT;
            try {
                client.getWindow().setIcon(client.getVanillaPackResources().fullResources(), set);
            } catch (IOException ex) {
                DebugLog.warn("Could not update window icon: %s", ex);
            }
        });
    }
}
