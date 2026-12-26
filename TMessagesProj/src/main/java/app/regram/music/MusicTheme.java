package app.regram.music;

import org.telegram.ui.ActionBar.Theme;

import app.regram.player.PlayerColors;

/** Screen-local Material palette: follows the app theme without recoloring other tabs. */
final class MusicTheme implements Theme.ResourcesProvider {
    final PlayerColors colors;
    private final Theme.ResourcesProvider parent;

    MusicTheme(Theme.ResourcesProvider parent) {
        this.parent = parent;
        colors = PlayerColors.fromSeed(PlayerColors.noCoverSeed(parent), PlayerColors.isDark(parent));
    }

    @Override public boolean isDark() { return colors.dark; }

    @Override public int getColor(int key) {
        if (key == Theme.key_windowBackgroundGray || key == Theme.key_actionBarDefault) return colors.surface;
        if (key == Theme.key_windowBackgroundWhite) return colors.surfaceContainer;
        if (key == Theme.key_dialogBackground) return colors.surfaceHigh;
        if (key == Theme.key_windowBackgroundWhiteBlackText || key == Theme.key_dialogTextBlack
                || key == Theme.key_actionBarDefaultTitle || key == Theme.key_actionBarDefaultIcon) return colors.onSurface;
        if (key == Theme.key_windowBackgroundWhiteGrayText || key == Theme.key_dialogTextGray
                || key == Theme.key_actionBarDefaultSearchPlaceholder) return colors.onSurfaceVariant;
        if (key == Theme.key_windowBackgroundWhiteBlueText4 || key == Theme.key_dialogButton
                || key == Theme.key_dialogTextLink) return colors.primary;
        if (key == Theme.key_listSelector || key == Theme.key_dialogButtonSelector
                || key == Theme.key_actionBarDefaultSelector) return Theme.multAlpha(colors.onSurface, 0.10f);
        return Theme.getColor(key, parent);
    }
}
