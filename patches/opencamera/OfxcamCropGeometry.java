// SPDX-License-Identifier: GPL-3.0-or-later
package net.sourceforge.opencamera;

/**
 * Geometry for HTML-reference-style progressive centre cropping.
 *
 * The camera/encoder pipeline supplies the actual source and output sizes.
 * This class deliberately contains no camera API calls so crop math can be
 * tested independently of device-specific Camera2 behaviour.
 */
final class OfxcamCropGeometry {
    static final class Crop {
        final int left, top, width, height;
        final float requestedZoom;
        final float effectiveZoom;
        final boolean requiresUpscale;

        Crop(int left, int top, int width, int height,
             float requestedZoom, float effectiveZoom, boolean requiresUpscale) {
            this.left = left;
            this.top = top;
            this.width = width;
            this.height = height;
            this.requestedZoom = requestedZoom;
            this.effectiveZoom = effectiveZoom;
            this.requiresUpscale = requiresUpscale;
        }
    }

    private OfxcamCropGeometry() {}

    /**
     * Returns the largest centred source rectangle matching the output aspect
     * ratio, then progressively shrinks it by zoom. Zoom 1 fills the output
     * without cropping beyond aspect-ratio matching.
     */
    static Crop centreCrop(int sourceWidth, int sourceHeight,
                           int outputWidth, int outputHeight,
                           float requestedZoom) {
        if (sourceWidth <= 0 || sourceHeight <= 0 ||
                outputWidth <= 0 || outputHeight <= 0 ||
                !Float.isFinite(requestedZoom) || requestedZoom < 1f) {
            throw new IllegalArgumentException("Invalid source, output or zoom dimensions");
        }

        double outputAspect = outputWidth / (double) outputHeight;
        int baseWidth = sourceWidth;
        int baseHeight = sourceHeight;
        if (sourceWidth / (double) sourceHeight > outputAspect) {
            baseWidth = (int)Math.floor(sourceHeight * outputAspect);
        } else {
            baseHeight = (int)Math.floor(sourceWidth / outputAspect);
        }

        float losslessLimit = Math.min(
                baseWidth / (float)outputWidth,
                baseHeight / (float)outputHeight);
        float effectiveZoom = Math.min(requestedZoom, Math.max(1f, losslessLimit));
        int cropWidth = Math.max(1, Math.min(baseWidth,
                (int)Math.floor(baseWidth / (double)effectiveZoom)));
        int cropHeight = Math.max(1, Math.min(baseHeight,
                (int)Math.floor(cropWidth / outputAspect)));
        // Correct rounding while retaining the requested output aspect ratio.
        if (cropHeight > baseHeight) {
            cropHeight = baseHeight;
            cropWidth = Math.max(1, (int)Math.floor(cropHeight * outputAspect));
        }
        int left = (sourceWidth - cropWidth) / 2;
        int top = (sourceHeight - cropHeight) / 2;
        boolean upscale = cropWidth < outputWidth || cropHeight < outputHeight;
        return new Crop(left, top, cropWidth, cropHeight,
                requestedZoom, effectiveZoom, upscale);
    }

    /** Maximum crop zoom that still provides at least one source pixel per output pixel. */
    static float maximumLosslessZoom(int sourceWidth, int sourceHeight,
                                     int outputWidth, int outputHeight) {
        Crop base = centreCrop(sourceWidth, sourceHeight, outputWidth, outputHeight, 1f);
        return Math.max(1f, Math.min(
                base.width / (float)outputWidth,
                base.height / (float)outputHeight));
    }
}
