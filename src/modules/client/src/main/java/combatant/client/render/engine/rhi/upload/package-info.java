/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * Mesh upload arenas, fence-gated reuse and persistent mesh ownership.
 *
 * <p>{@link Blaze3dDynamicMeshBackend} allocates frame-scoped ranges from persistent and spill
 * {@link Blaze3dMeshArena} instances and seals retired arenas behind {@link Blaze3dFrameFence};
 * staged mapping and BufferSubData failures invalidate the arena's shared {@code MeshValidity}
 * probe. {@link FrameFencedReuse} transfers retained allocations only after completion and keeps
 * empty failed-release batches for cleanup retry. {@link Blaze3dPersistentMeshBackend} owns
 * independently closed persistent buffers. Buffers remain render-thread resources and require a
 * quiescent or fence-covered boundary before native destruction; closing handles does not free
 * backend-owned storage.</p>
 */
package combatant.client.render.engine.rhi.upload;
