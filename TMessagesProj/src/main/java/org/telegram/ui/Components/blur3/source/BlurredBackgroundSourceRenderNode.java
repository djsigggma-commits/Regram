package org.telegram.ui.Components.blur3.source;

import android.os.Build;

import androidx.annotation.RequiresApi;

import org.telegram.utils.glass.source.GlassSourceRenderNode;

/** Adapts the old reflective constructor and recording API to the current glass renderer. */
@RequiresApi(api = Build.VERSION_CODES.Q)
public final class BlurredBackgroundSourceRenderNode extends GlassSourceRenderNode implements BlurredBackgroundSource {
    public BlurredBackgroundSourceRenderNode(BlurredBackgroundSource fallbackSource) {
        super(fallbackSource);
    }

    @Override
    public BlurredBackgroundSource getFallbackSource() {
        return (BlurredBackgroundSource) super.getFallbackSource();
    }

    @Override
    public void endRecording() {
        super.endRecording();
        // These sources are recorded by the caller, not by the screen's GlassEngine.
        invalidateDisplayListForDrawables();
    }
}
