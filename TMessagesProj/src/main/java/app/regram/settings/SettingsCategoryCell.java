package app.regram.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import app.regram.appearance.AppearanceConfig;
import app.regram.appearance.SettingsIconStyle;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** Two-line navigation row; the recycler draws the shared section surface and ripple. */
public final class SettingsCategoryCell extends FrameLayout {
    private final Theme.ResourcesProvider resourcesProvider;
    private final ImageView icon;
    private final LinearLayout labels;
    private final TextView title;
    private final TextView subtitle;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path chevron = new Path();
    private boolean divider;

    public SettingsCategoryCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        this(context, resourcesProvider, false);
    }

    SettingsCategoryCell(Context context, Theme.ResourcesProvider resourcesProvider, boolean compact) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setWillNotDraw(false);
        setMinimumHeight(AndroidUtilities.dp(compact ? 64 : 78));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        boolean rtl = LocaleController.isRTL;
        int start = rtl ? Gravity.RIGHT : Gravity.LEFT;
        icon = new ImageView(context);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        int size = compact ? 36 : 42;
        int inset = compact ? 14 : 16;
        addView(icon, LayoutHelper.createFrame(size, size, start | Gravity.CENTER_VERTICAL,
                rtl ? 0 : inset, 0, rtl ? inset : 0, 0));

        labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        int padding = AndroidUtilities.dp(compact ? 10 : 15);
        labels.setPadding(0, padding, 0, padding);
        labels.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        title = new TextView(context);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setTypeface(AndroidUtilities.bold());
        title.setGravity(start);
        labels.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setGravity(start);
        labels.addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                0, compact ? 2 : 4, 0, 0));
        int textStart = compact ? 62 : 72;
        addView(labels, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL, rtl ? 38 : textStart, 0, rtl ? textStart : 38, 0));
    }

    public void setCategory(CharSequence text, CharSequence detail, int iconRes, int seedColor, boolean divider) {
        title.setText(text);
        subtitle.setText(detail);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        int accent = ColorUtils.blendARGB(seedColor,
                Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider), 0.2f);
        if (ColorUtils.calculateLuminance(surface) < 0.3) {
            accent = ColorUtils.blendARGB(accent, 0xFFFFFFFF, 0.3f);
        } else {
            accent = ColorUtils.blendARGB(accent, 0xFF000000, 0.12f);
        }
        SettingsIconStyle.apply(icon, icon, iconRes, accent, surface, AppearanceConfig.settingsIconStyle());
        this.divider = divider;
        setContentDescription(text + ". " + detail);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        boolean rtl = LocaleController.isRTL;
        if (divider) {
            paint.setColor(Theme.getColor(Theme.key_divider, resourcesProvider));
            paint.setStrokeWidth(1);
            canvas.drawLine(rtl ? AndroidUtilities.dp(16) : labels.getLeft(), getHeight() - 1,
                    rtl ? labels.getRight() : getWidth() - AndroidUtilities.dp(16), getHeight() - 1, paint);
        }
        float x = rtl ? AndroidUtilities.dp(21) : getWidth() - AndroidUtilities.dp(21);
        float y = getHeight() / 2f;
        float direction = rtl ? -1 : 1;
        paint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider));
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(AndroidUtilities.dpf2(1.6f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        chevron.rewind();
        chevron.moveTo(x - direction * AndroidUtilities.dp(2), y - AndroidUtilities.dp(4));
        chevron.lineTo(x + direction * AndroidUtilities.dp(2), y);
        chevron.lineTo(x - direction * AndroidUtilities.dp(2), y + AndroidUtilities.dp(4));
        canvas.drawPath(chevron, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.Button");
    }
}
