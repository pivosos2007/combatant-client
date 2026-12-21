/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Capability report for the queried native 3D image descriptor and backend.
 * A positive entry describes support, not successful allocation or GPU completion.
 * The report must not be reused to validate a different format, usage or device.
 *
 * @param allocation support for allocating the specified image
 * @param storageViews support for storage image load/store views of individual mips
 * @param sampledViews support for sampling the image
 * @param mipViews support for sampled mip-range views
 * @param copy support for the requested transfer usage
 * @param clear support for clearing the image
 */
public record RhiVolumeCapabilities(RhiFeatureSupport allocation,
                                    RhiFeatureSupport storageViews,
                                    RhiFeatureSupport sampledViews,
                                    RhiFeatureSupport mipViews,
                                    RhiFeatureSupport copy,
                                    RhiFeatureSupport clear) {
    /** @throws IllegalArgumentException if any capability entry is absent */
    public RhiVolumeCapabilities {
        if (allocation == null || storageViews == null || sampledViews == null
                || mipViews == null || copy == null || clear == null) {
            throw new IllegalArgumentException("Volume capability entries must be explicit");
        }
    }

    /**
     * Tests allocation and the required storage, sampling and transfer usages.
     * Optional sampled mip-range views and clear support are checked independently
     * by their consumers; neither is an allocation prerequisite.
     *
     * @param descriptor the non-null descriptor for which this report was queried
     * @return whether the requested allocation and usages are supported
     */
    public boolean supportsDescriptor(StorageVolumeDescriptor descriptor) {
        return firstUnsupported(descriptor) == null;
    }

    /**
     * Rejects an unsupported allocation with the reason of its first unmet requirement.
     * The order is allocation, storage, sampling, then transfer usage. No fallback is
     * executed and no resource is allocated by this check.
     *
     * @param descriptor the non-null descriptor for which this report was queried
     * @throws UnsupportedOperationException if any required capability is unsupported
     */
    public void requireDescriptor(StorageVolumeDescriptor descriptor) {
        RhiFeatureSupport failure = firstUnsupported(descriptor);
        if (failure != null) throw new UnsupportedOperationException(failure.reason());
    }

    private RhiFeatureSupport firstUnsupported(StorageVolumeDescriptor descriptor) {
        if (!allocation.supported()) return allocation;
        if (descriptor.storage() && !storageViews.supported()) return storageViews;
        if (descriptor.sampled() && !sampledViews.supported()) return sampledViews;
        if ((descriptor.copySource() || descriptor.copyDestination()) && !copy.supported()) return copy;
        return null;
    }

    /**
     * Creates a report in which all operations are unavailable.
     * @param reason diagnostic reason shared by the entries; null becomes an empty string
     * @return a report recommending that the consumer be disabled
     */
    public static RhiVolumeCapabilities unsupported(String reason) {
        RhiFeatureSupport value = RhiFeatureSupport.unsupported(reason, RhiFeatureSupport.Fallback.DISABLE_CONSUMER);
        return new RhiVolumeCapabilities(value, value, value, value, value, value);
    }
}
