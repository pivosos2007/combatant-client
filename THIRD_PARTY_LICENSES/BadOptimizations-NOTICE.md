# BadOptimizations (ISC) - lightmap update gating and renderer lookup caching references

- Upstream: https://github.com/imthosea/BadOptimizations (branch `src/26.1-4`, analyzed `MixinLightmapExtractor`, `CacheHooks` and `renderblockentity/MixinBlockEntityRenderDispatcher`).
- Copyright 2026 Thosea (github.com/imthosea), ISC License.
- Combatant adaptation: `combatant.client.render.engine.light.LightmapUpdateGate` and the `tick()` gate in `LightmapRenderStateExtractorMixin`. Combatant compares all extracted lightmap attribute/player/option inputs, keeps forced refresh for its own FullBright/Freecam overrides, and never cancels ticks while darkness, night-vision fade, end flash or override state is active. `combatant.client.render.engine.lookup.RendererLookupCache` and the lookup hooks in `BlockEntityRenderDispatcherTemporalMixin` / `EntityRenderDispatcherCacheMixin` independently cache renderer map lookups with source identity/size validation, bounded size and reload clearing instead of storing the renderer on `BlockEntityType`; avatar/player renderer routes stay on their original maps. `combatant.client.render.engine.particle.ParticleExtractGate` and the `ParticleEngine.extract` hook in `ParticleManagerMixin` skip extraction when the particle group map is empty.

ISC License text:

Copyright 2026 Thosea (github.com/imthosea)

Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby granted, provided that the above copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.
