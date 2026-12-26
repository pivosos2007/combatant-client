/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins.accessors;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;
import java.util.Optional;

@Mixin(Tooltip.class)
public interface TooltipAccessor {
    @Accessor("title")
    Component combatant$getTitle();

    @Accessor("messages")
    List<Component> combatant$getMessages();

    @Accessor("narration")
    Component combatant$getNarration();

    @Accessor("component")
    Optional<TooltipComponent> combatant$getComponent();

    @Accessor("style")
    Identifier combatant$getStyle();

    @Accessor("extraSpaceAfterTitle")
    boolean combatant$isExtraSpaceAfterTitle();

    @Accessor("besideCursor")
    boolean combatant$isBesideCursor();

    @Accessor("splitLines")
    boolean combatant$isSplitLines();

    @Invoker("<init>")
    static Tooltip combatant$create(Component title,
                                    List<Component> messages,
                                    Component narration,
                                    Optional<TooltipComponent> component,
                                    Identifier style,
                                    boolean extraSpaceAfterTitle,
                                    boolean besideCursor,
                                    boolean splitLines) {
        throw new AssertionError();
    }
}
