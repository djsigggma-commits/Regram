package app.regram.appearance;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.core.graphics.PathParser;

/** A cached unit-space outline, shared by the FAB, its ripple and the shape picker. */
public final class ToolbarFabDrawable extends Drawable {
    private static final Path[] PATHS = new Path[FloatingToolbarStyle.SHAPE_COUNT];
    private static String[] pathData;
    private final Path path;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int diameter;

    public ToolbarFabDrawable(Context context, int shape, int color, int diameter) {
        if (pathData == null) {
            pathData = context.getResources().getStringArray(org.telegram.messenger.R.array.RegramToolbarShapePaths);
        }
        if (PATHS[shape] == null) {
            PATHS[shape] = PathParser.createPathFromPathData(pathData[shape]);
        }
        path = PATHS[shape];
        paint.setColor(color);
        this.diameter = diameter;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        final Rect bounds = getBounds();
        final float size = Math.min(diameter, Math.min(bounds.width(), bounds.height()));
        final int save = canvas.save();
        canvas.translate(bounds.exactCenterX() - size / 2, bounds.exactCenterY() - size / 2);
        canvas.scale(size, size);
        canvas.drawPath(path, paint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
