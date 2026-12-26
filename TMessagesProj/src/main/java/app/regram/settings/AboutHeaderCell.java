package app.regram.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.view.ViewCompat;

import app.regram.icons.IconPacksConfig;
import app.regram.icons.IconShapeHelper;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/** Brand, update entry point and search, on the window surface rather than in a section. */
public class AboutHeaderCell extends LinearLayout {
    public static final int LOGO_BACKGROUND = 0xFFE83030;
    private static final int LOGO_SIZE = 64;
    private Path shapePath;
    private final ImageView logo;
    private final FrameLayout halo;
    private final TextView title;
    private final TextView subtitle;
    private final TextView version;
    private final TextView search;
    private final Theme.ResourcesProvider resourcesProvider;

    private Path shapePath() {
        if (shapePath == null) {
            shapePath = IconShapeHelper.getFinalIconShapePath(LOGO_SIZE, LOGO_SIZE, 16);
        }
        return shapePath;
    }

    public AboutHeaderCell(Context context) {
        this(context, null);
    }

    public AboutHeaderCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(0, AndroidUtilities.dp(8), 0, AndroidUtilities.dp(8));

        halo = new FrameLayout(context);
        logo = new ImageView(context) {
            @Override
            public void draw(Canvas canvas) {
                int save = canvas.save();
                canvas.clipPath(shapePath());
                super.draw(canvas);
                canvas.restoreToCount(save);
            }
        };
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setImageResource(R.drawable.regram_launcher_art);
        logo.setContentDescription(LocaleController.getString(R.string.RegramSettingsUpdates));
        logo.setOnLongClickListener(v -> {
            IconPacksConfig.toggleSystemIconShape();
            IconShapeHelper.invalidate();
            shapePath = null;
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS,
                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
            v.invalidate();
            return true;
        });
        halo.addView(logo, LayoutHelper.createFrame(LOGO_SIZE, LOGO_SIZE, Gravity.CENTER));
        addView(halo, LayoutHelper.createLinear(96, 96, Gravity.CENTER_HORIZONTAL));

        title = new TextView(context);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        title.setGravity(Gravity.CENTER);
        title.setText(LocaleController.getString(R.string.OpenExtera));
        ViewCompat.setAccessibilityHeading(title, true);
        addView(title, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL, 24, 0, 24, 0));

        subtitle = new TextView(context);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setText(LocaleController.getString(R.string.RegramSettingsTagline));
        addView(subtitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL, 24, 4, 24, 0));

        version = new TextView(context);
        version.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        version.setTypeface(AndroidUtilities.bold());
        version.setGravity(Gravity.CENTER);
        version.setMinHeight(AndroidUtilities.dp(48));
        version.setPadding(AndroidUtilities.dp(14), 0, AndroidUtilities.dp(14), 0);
        version.setText(buildVersionString() + "  ·  " + LocaleController.getString(R.string.RegramSettingsUpdates));
        version.setContentDescription(LocaleController.getString(R.string.RegramSettingsUpdates) + ", " + buildVersionString());
        addView(version, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL, 24, 10, 24, 0));

        search = new TextView(context);
        search.setLayoutDirection(LocaleController.isRTL ? LAYOUT_DIRECTION_RTL : LAYOUT_DIRECTION_LTR);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        search.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        search.setMinHeight(AndroidUtilities.dp(52));
        search.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
        search.setCompoundDrawablePadding(AndroidUtilities.dp(12));
        search.setText(LocaleController.getString(R.string.RegramSettingsSearch));
        addView(search, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                Gravity.CENTER_HORIZONTAL, 16, 20, 16, 0));
        updateColors();
    }

    public void updateColors() {
        int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, resourcesProvider);
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider);
        int window = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        subtitle.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        GradientDrawable glow = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ColorUtils.setAlphaComponent(accent, 35), Color.TRANSPARENT});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(AndroidUtilities.dp(48));
        halo.setBackground(glow);
        version.setTextColor(accent);
        version.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(24),
                ColorUtils.blendARGB(window, accent, 0.09f), ColorUtils.blendARGB(window, accent, 0.18f)));
        search.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
        search.setBackground(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(18),
                surface, ColorUtils.blendARGB(surface, accent, 0.12f)));
        android.graphics.drawable.Drawable searchIcon = ContextCompat.getDrawable(
                getContext(), R.drawable.outline_header_search).mutate();
        searchIcon.setColorFilter(new android.graphics.PorterDuffColorFilter(
                Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider),
                android.graphics.PorterDuff.Mode.SRC_IN));
        searchIcon.setBounds(0, 0, AndroidUtilities.dp(22), AndroidUtilities.dp(22));
        search.setCompoundDrawablesRelative(searchIcon, null, null, null);
    }

    public void setOnLogoClickListener(OnClickListener listener) {
        logo.setOnClickListener(listener);
        version.setOnClickListener(listener);
    }

    public void setOnSearchClickListener(OnClickListener listener) {
        search.setOnClickListener(listener);
    }

    /** Only the app version, also consumed by the updater. */
    public static String buildVersionString() {
        return BuildConfig.VERSION_NAME;
    }
}
