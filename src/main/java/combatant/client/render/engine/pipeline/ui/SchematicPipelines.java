/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.pipeline.ui;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import combatant.client.render.engine.rhi.shader.AdvancedBlendMode;
import combatant.client.render.engine.rhi.shader.AdvancedCullMode;
import combatant.client.render.engine.rhi.shader.AdvancedDepthMode;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.MeshPipelineDescriptor;
import combatant.client.render.engine.rhi.shader.ShaderResourceKind;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import combatant.client.render.engine.rhi.shader.ShaderResourceSlot;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import java.util.List;
import net.minecraft.resources.Identifier;

public final class SchematicPipelines {
    private static final Identifier RESET = Identifier.fromNamespaceAndPath("combatant", "features/schematics/schematic_indirect_reset");
    private static final Identifier COMPACT = Identifier.fromNamespaceAndPath("combatant", "features/schematics/schematic_indirect_compact");
    private static final Identifier VERTEX = Identifier.fromNamespaceAndPath("combatant", "features/schematics/schematic_instanced.vert");
    private static final Identifier FRAGMENT = Identifier.fromNamespaceAndPath("combatant", "features/schematics/schematic_instanced.frag");

    private static final ShaderResourceLayout RESET_LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(5, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_WRITE)));
    private static final ShaderResourceLayout CULL_LAYOUT = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(2, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(4, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(5, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_WRITE),
            new ShaderResourceSlot(6, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.WRITE_ONLY)));
    private static final ShaderResourceLayout DRAW_RESOURCES = new ShaderResourceLayout(List.of(
            new ShaderResourceSlot(0, ShaderResourceKind.SAMPLED_TEXTURE, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(2, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(3, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY),
            new ShaderResourceSlot(6, ShaderResourceKind.STORAGE_BUFFER, StorageAccess.READ_ONLY)));

    public static final ComputePipelineDescriptor RESET_INDIRECT = new ComputePipelineDescriptor(
            "Schematic reset indirect", RESET, RESET_LAYOUT);
    public static final ComputePipelineDescriptor COMPACT_VISIBLE = new ComputePipelineDescriptor(
            "Schematic compact visible chunks", COMPACT, CULL_LAYOUT);
    public static final MeshPipelineDescriptor INSTANCED_MESH = new MeshPipelineDescriptor(
            "Schematic depth-tested instancing", VERTEX, FRAGMENT,
            VertexLayoutSpec.of("schematic-unit-quad", DefaultVertexFormat.POSITION, PrimitiveTopology.TRIANGLES),
            DRAW_RESOURCES, AdvancedBlendMode.OPAQUE, AdvancedDepthMode.READ_WRITE_GREATER_EQUAL,
            AdvancedCullMode.NONE, List.of(GpuFormat.RGBA8_UNORM), GpuFormat.D32_FLOAT, 1);

    private SchematicPipelines() {}
}
