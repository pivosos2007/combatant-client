/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.jetbrains.annotations.Nullable;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.ui.effect.UiEffectChain;

import java.util.Objects;

public final class ItemBatch {
    final ObjectArrayList<ItemDrawCommand> commands = new ObjectArrayList<>(64);
    final PoseStack matrices = new PoseStack();
    @Nullable GuiGraphicsExtractor context;
    @Nullable ScreenRectangle scissor;
    UiClipSnapshot clipSnapshot = UiClipSnapshot.NONE;
    UiScissorSnapshot scissorSnapshot = UiScissorSnapshot.NONE;
    UiEffectChain effectChain = UiEffectChain.NONE;

    void begin(@Nullable GuiGraphicsExtractor context, @Nullable ScreenRectangle scissor,
               UiClipSnapshot clipSnapshot, UiScissorSnapshot scissorSnapshot, UiEffectChain effects) {
        this.context = context;
        this.scissor = scissor;
        this.clipSnapshot = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        this.scissorSnapshot = Objects.requireNonNull(scissorSnapshot);
        this.effectChain = Objects.requireNonNull(effects);
        this.commands.clear();
    }

    boolean canMerge(@Nullable GuiGraphicsExtractor context, @Nullable ScreenRectangle scissor,
                     UiClipSnapshot clipSnapshot, UiScissorSnapshot scissorSnapshot, UiEffectChain effects) {
        UiClipSnapshot clip = clipSnapshot != null ? clipSnapshot : UiClipSnapshot.NONE;
        return this.context == context
                && Objects.equals(this.scissor, scissor)
                && this.clipSnapshot.id() == clip.id()
                && Objects.equals(this.scissorSnapshot, scissorSnapshot)
                && this.effectChain == effects;
    }

    public void add(ItemDrawCommand command) {
        commands.add(command);
    }

    public boolean isEmpty() {
        return commands.isEmpty();
    }
}
