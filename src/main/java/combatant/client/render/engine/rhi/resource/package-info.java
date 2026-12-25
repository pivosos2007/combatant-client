/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * Owned GPU resources, pools, copy/mip preparation and deferred retirement.
 *
 * <p>{@link RenderResourceManager} owns the per-backend resource subsystems and retires them
 * through {@link FrameResourceRetirementQueue} behind submission fences. Framebuffer pools use a
 * checked payload ledger; {@link FrameGraphPhysicalResourcePool} owns logical-to-physical
 * bindings by graph scope; {@link TexturePool}, {@link RhiResidentTexture},
 * {@link ReadOnlyTableArena} and {@link GlyphAtlasManager} separate logical ownership/validity
 * from deferred native destruction. Retirement bookkeeping removal is not proof of successful
 * driver destruction when a close throws. Sampling, copy and mip helpers validate declared
 * ranges and logical liveness only; device affinity, initialization and GPU completion remain
 * caller contracts. Ordinary temporary framebuffer borrow/release returns targets to the
 * ledger's reusable state and rejects foreign, repeated or stale returns without adopting them.</p>
 */
package combatant.client.render.engine.rhi.resource;
