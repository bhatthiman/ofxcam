// SPDX-License-Identifier: GPL-3.0-or-later
package net.sourceforge.opencamera;

/** Continuous floating-point crop geometry matching the HTML live zoom. */
final class OfxcamCropGeometry {
    static final class Crop {
        final float left, top, width, height;
        final float requestedZoom;
        final float effectiveZoom;
        final boolean requiresUpscale;

        Crop(float left, float top, float width, float height,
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

    /** Uses fractional source coordinates; integer crop rounding causes visible zoom stepping. */
    static Crop centreCrop(int sourceWidth, int sourceHeight,
                           int outputWidth, int outputHeight,
                           float requestedZoom) {
        if (sourceWidth <= 0 || sourceHeight <= 0 ||
                outputWidth <= 0 || outputHeight <= 0 ||
                Float.isNaN(requestedZoom) || Float.isInfinite(requestedZoom) ||
                requestedZoom < 1f) {
            throw new IllegalArgumentException("Invalid source, output or zoom dimensions");
        }

        float outputAspect = outputWidth / (float) outputHeight;
        float baseWidth = sourceWidth;
        float baseHeight = sourceHeight;
        if (sourceWidth / (float) sourceHeight > outputAspect) {
            baseWidth = sourceHeight * outputAspect;
        } else {
            baseHeight = sourceWidth / outputAspect;
        }

        float cropWidth = baseWidth / requestedZoom;
        float cropHeight = baseHeight / requestedZoom;
        float left = (sourceWidth - cropWidth) * 0.5f;
        float top = (sourceHeight - cropHeight) * 0.5f;
        boolean upscale = cropWidth < outputWidth || cropHeight < outputHeight;
        return new Crop(left, top, cropWidth, cropHeight,
                requestedZoom, requestedZoom, upscale);
    }

    /** Maximum crop zoom that still provides at least one source pixel per output pixel. */
    static float maximumLosslessZoom(int sourceWidth, int sourceHeight,
                                     int outputWidth, int outputHeight) {
        Crop base = centreCrop(sourceWidth, sourceHeight, outputWidth, outputHeight, 1f);
        return Math.min(base.width / outputWidth, base.height / outputHeight);
    }
}