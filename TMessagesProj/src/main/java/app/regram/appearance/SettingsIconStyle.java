package app.regram.appearance;

import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.ImageView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

/** Shared icon treatment for Telegram's settings and the re:gram settings home. */
public final class SettingsIconStyle {
    private SettingsIconStyle() {}

    // Filled, outline. Unrelated artwork (e.g. the wallet) is deliberately left alone.
    private static final int[][] ICONS = {
            {R.drawable.settings_account, R.drawable.msg_openprofile},
            {R.drawable.settings_chat, R.drawable.msg_discussion},
            {R.drawable.settings_privacy, R.drawable.msg_secret},
            {R.drawable.settings_sounds, R.drawable.msg_notifications},
            {R.drawable.settings_data, R.drawable.baseline_data_usage_24},
            {R.drawable.settings_folders, R.drawable.msg_folders},
            {R.drawable.settings_devices, R.drawable.msg2_devices},
            {R.drawable.settings_power, R.drawable.msg2_battery},
            {R.drawable.settings_language, R.drawable.msg_language},
            {R.drawable.settings_premium, R.drawable.msg_settings_premium},
            {R.drawable.settings_stars, R.drawable.menu_feature_paid},
            {R.drawable.settings_business, R.drawable.menu_shop},
            {R.drawable.settings_gift, R.drawable.menu_gift},
            {R.drawable.settings_ask, R.drawable.msg2_ask_question},
            {R.drawable.settings_faq, R.drawable.msg_help},
            {R.drawable.settings_policy, R.drawable.msg_policy},
            {R.drawable.settings_features, R.drawable.msg2_help},
            {R.drawable.msg_premium_stickers, R.drawable.msg_sticker},
            {R.drawable.filled_profile_settings, R.drawable.msg_settings_old},
            {R.drawable.regram_settings_palette_filled, R.drawable.msg_theme},
            {R.drawable.regram_settings_plugins_filled, R.drawable.msg_plugins},
            {R.drawable.regram_settings_other_filled, R.drawable.msg_archive_hide},
            {R.drawable.regram_settings_features_filled, R.drawable.regram_settings_features}
    };

    public static int iconResource(int original, int style) {
        if (style == AppearanceConfig.SETTINGS_ICONS_DEFAULT) return original;
        for (int[] pair : ICONS) {
            if (original == pair[0] || original == pair[1]) {
                return pair[style == AppearanceConfig.SETTINGS_ICONS_FILLED ? 0 : 1];
            }
        }
        return original;
    }

    public static int accentColor(int seed, Theme.ResourcesProvider provider) {
        int surface = Theme.getColor(Theme.key_windowBackgroundWhite, provider);
        int accent = ColorUtils.blendARGB(seed,
                Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, provider), 0.2f);
        return ColorUtils.calculateLuminance(surface) < 0.3
                ? ColorUtils.blendARGB(accent, 0xFFFFFFFF, 0.3f)
                : ColorUtils.blendARGB(accent, 0xFF000000, 0.12f);
    }

    /** The caller supplies its existing accent so the default palette stays unchanged. */
    public static void apply(ImageView icon, View tileView, int resource, int accent, int surface, int style) {
        boolean filled = style == AppearanceConfig.SETTINGS_ICONS_FILLED;
        GradientDrawable tile = new GradientDrawable();
        tile.setShape(filled ? GradientDrawable.OVAL : GradientDrawable.RECTANGLE);
        tile.setCornerRadius(AndroidUtilities.dp(14));
        tile.setColor(filled ? M3ListItems.tonalBackground(accent, accent)
                : ColorUtils.blendARGB(surface, accent, 0.13f));
        tileView.setBackground(tile);
        icon.setImageResource(iconResource(resource, style));
        icon.setColorFilter(filled ? M3ListItems.tonalForeground(accent, accent) : accent,
                PorterDuff.Mode.SRC_IN);
    }
}
