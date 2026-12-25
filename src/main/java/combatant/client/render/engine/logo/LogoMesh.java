/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

import com.mojang.renderpearl.api.pipeline.IndexType;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.upload.PersistentGpuMesh;
import combatant.client.util.resources.asset.AssetLoad;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class LogoMesh {
    private static PersistentGpuMesh mesh;
    private static CombatantRhi owner;

    @AssetLoad(order = 305)
    public static void reload(ResourceManager manager) {
        if (mesh != null && !mesh.isClosed()) mesh.close();
        mesh = null;
        owner = null;
        LogoRenderer.resetFailure();
    }

    static PersistentGpuMesh get(CombatantRhi rhi) throws IOException {
        if (mesh != null && !mesh.isClosed() && owner == rhi) return mesh;
        if (mesh != null && !mesh.isClosed()) mesh.close();
        mesh = null;
        owner = rhi;
        ResourceManager resources = Minecraft.getInstance().getResourceManager();
        byte[] source;
        try (var in = resources.getResource(id("cb.svg")).orElseThrow().open()) { source=in.readAllBytes(); }
        try (var in = new DataInputStream(resources.getResource(id("cb.mesh")).orElseThrow().open())) {
            LogoMeshSource.verifyHeader(in, source);
            float depth=in.readFloat(), bevel=in.readFloat();
            int count=in.readInt();
            if (!(bevel>0 && depth>bevel*2) || count<=0 || count>60000 || count%3!=0) throw new IOException("Invalid CB mesh header");
            int stride=7*Float.BYTES;
            ByteBuffer vertices=ByteBuffer.allocateDirect(count*stride).order(ByteOrder.nativeOrder());
            ByteBuffer indices=ByteBuffer.allocateDirect(count*Integer.BYTES).order(ByteOrder.nativeOrder());
            for (int i=0;i<count;i++) {
                for (int j=0;j<7;j++) {
                    float v=in.readFloat();
                    if (!Float.isFinite(v) || (j==6 && v!=0 && v!=1 && v!=2)) throw new IOException("Invalid CB vertex");
                    vertices.putFloat(v);
                }
                indices.putInt(i);
            }
            if (in.read()!=-1) throw new IOException("Trailing CB mesh data");
            vertices.flip(); indices.flip();
            mesh=rhi.persistentMeshes().upload("CB logo", vertices, stride, indices, count, IndexType.INT);
            return mesh;
        }
    }
    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("combatant","logo/"+name); }
}
