package tw.nekomimi.nekogram.helpers;

import app.regram.appearance.AppearanceConfig;
import app.regram.appearance.MainTabsUiHelper;

import org.telegram.messenger.UserConfig;
import org.telegram.ui.MainTabsActivity;

import xyz.nextalone.nagram.NaConfig;

public final class MainTabsHelper {
    public static final int MAIN_TABS_HEIGHT = 56;
    public static final int MAIN_TABS_HEIGHT_IOS = 60;
    public static final int MAIN_TABS_MARGIN = 8;
    public static final int MAIN_TABS_MARGIN_COMPACT = 4;
    public static final int FILTER_TABS_HEIGHT = 36;
    public static final int TAB_WIDTH = 80;
    public static final int TAB_PADDING = 4;

    private MainTabsHelper() {
    }

    public static boolean isMainTabsHideTitleStyle() {
        return NaConfig.INSTANCE.getMainTabsHideTitles().Bool();
    }

    public static int getMainTabsHeight() {
        if (isMainTabsHideTitleStyle()) {
            return FILTER_TABS_HEIGHT;
        }
        return MainTabsUiHelper.isIosNavigationBar() ? MAIN_TABS_HEIGHT_IOS : MAIN_TABS_HEIGHT;
    }

    public static int getMainTabsMargin() {
        return isMainTabsHideTitleStyle() ? MAIN_TABS_MARGIN_COMPACT : MAIN_TABS_MARGIN;
    }

    public static int getMainTabsHeightWithMargins() {
        return getMainTabsHeight() + getMainTabsMargin() * 2;
    }

    public static boolean isContactsTabHidden() {
        return NaConfig.INSTANCE.getMainTabsHideContacts().Bool();
    }

    public static boolean isCallsTabHidden() {
        return NaConfig.INSTANCE.getMainTabsHideCallsSettings().Bool();
    }

    public static boolean isCallsTabShown(int account) {
        return UserConfig.getInstance(account).showCallsTab && !isCallsTabHidden();
    }

    public static boolean isProfileTabHidden() {
        return NaConfig.INSTANCE.getMainTabsHideProfile().Bool();
    }

    public static boolean isFeedTabShown() {
        return AppearanceConfig.showFeedTab();
    }

    public static boolean hasContactsOrFeedTab() {
        return !isContactsTabHidden() || isFeedTabShown();
    }

    public static int getChatsPosition() {
        return 0;
    }

    // Logical slots, not fragment indices. Contacts/Feed/News and Calls/Settings are alternatives.
    public static final String DEFAULT_ORDER = "csmpu"; // contacts, settings, music, profile, plugins
    private static volatile String order = DEFAULT_ORDER;

    public static String setOrder(String candidate) {
        if (candidate == null || candidate.length() != DEFAULT_ORDER.length()) candidate = DEFAULT_ORDER;
        for (int i = 0; i < DEFAULT_ORDER.length(); i++) {
            if (candidate.indexOf(DEFAULT_ORDER.charAt(i)) < 0) candidate = DEFAULT_ORDER;
        }
        order = candidate;
        return candidate;
    }

    public static String order() { return order; }

    public static boolean visible(char slot) {
        return switch (slot) {
            case 'c' -> hasContactsOrFeedTab();
            case 's' -> true;
            case 'm' -> isMusicTabShown();
            case 'p' -> !isProfileTabHidden();
            case 'u' -> !isPluginsTabHidden();
            default -> false;
        };
    }

    // Also returns the insertion point for a hidden Contacts slot during live feed changes.
    private static int position(char slot) {
        String current = order;
        int result = 1;
        for (int i = 0; i < current.length(); i++) {
            char other = current.charAt(i);
            if (other == slot) return result;
            if (visible(other)) result++;
        }
        return -1;
    }

    public static int getContactsPosition() { return position('c'); }

    public static int getCallsOrSettingsPosition() { return position('s'); }

    public static int getProfilePosition() { return isProfileTabHidden() ? -1 : position('p'); }

    public static boolean isMusicTabShown() {
        return AppearanceConfig.showMusicTab();
    }

    public static int getMusicPosition() {
        return isMusicTabShown() ? position('m') : -1;
    }

    public static boolean isPluginsTabHidden() {
        return NaConfig.INSTANCE.getMainTabsHidePlugins().Bool();
    }

    public static int getPluginsPosition() {
        return isPluginsTabHidden() ? -1 : position('u');
    }

    public static int getFragmentsCount() {
        int count = MainTabsActivity.TABS_COUNT + (isMusicTabShown() ? 1 : 0);
        if (!hasContactsOrFeedTab()) {
            count--;
        }
        if (isProfileTabHidden()) {
            count--;
        }
        if (isPluginsTabHidden()) {
            count--;
        }
        return count;
    }

    public static int getTabsViewWidth() {
        return TAB_WIDTH * getFragmentsCount() + (getMainTabsMargin() + TAB_PADDING) * 2;
    }
}
