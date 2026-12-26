package org.telegram.ui.Components.blur3.source;

import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.source.GlassSource;

/** Legacy blur API used by plugins via reflection. New code should use GlassSource. */
public interface BlurredBackgroundSource extends GlassSource {
    BlurredBackgroundDrawable createDrawable();
}
