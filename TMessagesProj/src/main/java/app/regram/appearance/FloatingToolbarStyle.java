package app.regram.appearance;

import org.telegram.messenger.R;
import org.telegram.ui.MainTabsLayout;

import tw.nekomimi.nekogram.NekoConfig;

/** Shared settings and dimensions for the live toolbar and its preview. */
public final class FloatingToolbarStyle {
    public static final int MIN_SCALE = 75, MAX_SCALE = 125;
    public static final int MAX_CARD_RADIUS = 32, MAX_ROUNDING = 100;
    public static final int SHAPE_COUNT = 35;
    public static final int NEW_CHAT = 0, PLUGINS = 1, PROXY = 2;
    public static final int[] ACTION_LABELS = {R.string.RegramToolbarNewChat, R.string.OpenExteraPlugins, R.string.ProxySettings};
    public static final int[] ACTION_ICONS = {R.drawable.filled_fab_compose_32, R.drawable.msg_plugins, R.drawable.drawer_proxy_off};

    private FloatingToolbarStyle() {}

    public static boolean isActive() {
        return NekoConfig.regramFloatingToolbar.Bool() && MainTabsLayout.isBottomNavigationVisible();
    }

    public static int panelScale() {
        return clamp(NekoConfig.regramToolbarPanelScale.Int(), MIN_SCALE, MAX_SCALE);
    }

    public static int fabScale() {
        return clamp(NekoConfig.regramToolbarFabScale.Int(), MIN_SCALE, MAX_SCALE);
    }

    public static int rounding() {
        return clamp(NekoConfig.regramToolbarRound.Int(), 0, MAX_ROUNDING);
    }

    public static int cardRadius() {
        return clamp(NekoConfig.regramDialogCardRadius.Int(), 0, MAX_CARD_RADIUS);
    }

    public static int shape() {
        return clamp(NekoConfig.regramToolbarFabShape.Int(), 0, SHAPE_COUNT - 1);
    }

    public static int action() {
        return clamp(NekoConfig.regramToolbarFabAction.Int(), NEW_CHAT, PROXY);
    }

    public static boolean showFab() {
        return NekoConfig.regramToolbarShowFab.Bool();
    }

    public static int diameterDp(int scale) {
        return Math.round(56 * scale / 100f);
    }

    public static int heightDp() {
        return Math.max(diameterDp(panelScale()), showFab() ? Math.max(48, diameterDp(fabScale())) : 0) + 16;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
