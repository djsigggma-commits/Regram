package org.telegram.ui.Components.blur3.source;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.source.GlassSourceColor;

/** Color fallback for plugins that construct a blur source by its old class name. */
public final class BlurredBackgroundSourceColor extends GlassSourceColor implements BlurredBackgroundSource {
    @Override
    public BlurredBackgroundDrawable createDrawable() {
        return new BlurredBackgroundDrawable(this);
    }
}
