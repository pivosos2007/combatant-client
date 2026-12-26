/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.util.combat.SprintController;
import java.lang.reflect.Method;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SprintControllerSessionTest {
    private final SprintController controller = SprintController.INSTANCE;

    @BeforeEach
    @AfterEach
    void reset() {
        controller.resetSession();
    }

    @Test
    void startAndStopCommandsTrackWireStateAndBlockDuplicates() {
        ServerboundPlayerCommandPacket.Action start = ServerboundPlayerCommandPacket.Action.START_SPRINTING;
        ServerboundPlayerCommandPacket.Action stop = ServerboundPlayerCommandPacket.Action.STOP_SPRINTING;

        assertTrue(controller.shouldAllowSprintCommand(start, false));
        assertFalse(controller.shouldAllowSprintCommand(stop, false));

        controller.noteSentPlayerCommandAction(start);
        assertTrue(controller.isWireServerSprinting());
        assertFalse(controller.shouldAllowSprintCommand(start, false));
        assertFalse(controller.shouldAllowSprintCommand(start, true));
        assertTrue(controller.shouldAllowSprintCommand(stop, true));

        controller.noteSentPlayerCommandAction(stop);
        assertFalse(controller.isWireServerSprinting());
        assertTrue(controller.shouldAllowSprintCommand(start, false));
        assertFalse(controller.shouldAllowSprintCommand(stop, false));
    }

    @Test
    void resetSessionClearsWireSprintState() {
        controller.noteSentPlayerCommandAction(ServerboundPlayerCommandPacket.Action.START_SPRINTING);
        controller.resetSession();

        assertFalse(controller.isWireServerSprinting());
        assertTrue(controller.shouldAllowSprintCommand(
                ServerboundPlayerCommandPacket.Action.START_SPRINTING, false));
    }

    @Test
    void worldChangeResetsWireSprintState() throws Exception {
        controller.noteSentPlayerCommandAction(ServerboundPlayerCommandPacket.Action.START_SPRINTING);
        Method onWorldChange = SprintController.class.getDeclaredMethod(
                "onWorldChange", WorldChangeEvent.class);
        onWorldChange.setAccessible(true);
        onWorldChange.invoke(controller, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));

        assertFalse(controller.isWireServerSprinting());
        assertTrue(controller.shouldAllowSprintCommand(
                ServerboundPlayerCommandPacket.Action.START_SPRINTING, false));
    }
}
