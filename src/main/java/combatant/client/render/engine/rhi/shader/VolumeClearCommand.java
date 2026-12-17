/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Describes a clear of every texel in selected consecutive mip levels of a 3D image.
 * The command borrows the target without retaining its native allocation or recording
 * GPU work. The caller must keep the volume alive through GPU use and establish any
 * dependencies required before or after execution. Both backends require clear support
 * for the allocation and check the payload kind against its format when executing.
 *
 * @param label diagnostic label; null or blank selects the default
 * @param target live subresource with copy-destination usage on the backing volume
 * @param value four-component clear payload compatible with the target format
 */
public record VolumeClearCommand(String label,
                                 RhiVolumeSubresource target,
                                 VolumeClearValue value) {
    /**
     * Checks selector liveness and copy-destination usage, without querying native capabilities
     * or validating the payload kind against the volume format.
     *
     * @throws IllegalArgumentException if either reference is null or COPY_DST usage is absent
     * @throws IllegalStateException if the selector is no longer valid
     */
    public VolumeClearCommand {
        label = label == null || label.isBlank() ? "combatant-volume-clear" : label;
        if (target == null || value == null) throw new IllegalArgumentException("target/value");
        target.requireValid();
        if (!target.volume().descriptor().copyDestination()) {
            throw new IllegalArgumentException("Volume clear requires COPY_DST usage: "
                    + target.volume().descriptor().label());
        }
    }

    /**
     * Selects the same mip range as the supplied shader view, independently of its shader usage.
     *
     * @param label diagnostic label; null or blank selects the default
     * @param target live shader view of the volume to clear
     * @param value four-component clear payload
     * @throws IllegalArgumentException if a reference is null or COPY_DST usage is absent
     * @throws IllegalStateException if the view or resulting selector is no longer valid
     */
    public VolumeClearCommand(String label, RhiVolumeView target, VolumeClearValue value) {
        this(label, subresource(target), value);
    }

    /** Converts the complete view mip range to a transfer selector without acquiring a native view. */
    private static RhiVolumeSubresource subresource(RhiVolumeView target) {
        if (target == null) throw new IllegalArgumentException("target");
        target.requireValid();
        return new RhiVolumeSubresource(target.volume(),
                target.descriptor().baseMipLevel(), target.descriptor().mipLevels());
    }
}
