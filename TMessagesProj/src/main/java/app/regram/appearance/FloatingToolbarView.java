package app.regram.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;

import java.util.ArrayList;

/** The same native row is used on MainTabsActivity and in the settings preview. */
public final class FloatingToolbarView extends LinearLayout {
    private final Theme.ResourcesProvider resourcesProvider;
    private final LinearLayout panel;
    private final ImageView fab;
    private final ArrayList<Tab> tabs = new ArrayList<>();
    private int selected = -1;
    private int panelHeightDp;
    private int maxWidth;
    private final boolean preview;

    public FloatingToolbarView(Context context, Theme.ResourcesProvider resourcesProvider, boolean preview) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        this.preview = preview;
        setGravity(Gravity.CENTER);
        setClipChildren(false);
        setPadding(dp(10), dp(8), dp(10), dp(8));
        panel = new LinearLayout(context);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        addView(panel, new LayoutParams(0, 0, 1f));
        fab = new ImageView(context);
        fab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        fab.setFocusable(!preview);
        addView(fab, new LayoutParams(0, 0));
        applyStyle(preview || FloatingToolbarStyle.showFab());
    }

    public void addTab(int index, int label, int icon, OnClickListener click, OnLongClickListener longClick) {
        final Tab tab = new Tab(getContext(), index, label, icon);
        if (!preview) {
            tab.setOnClickListener(click);
            tab.setOnLongClickListener(longClick);
            tab.setFocusable(true);
        }
        tabs.add(tab);
        panel.addView(tab, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        tab.updateStyle(false);
    }

    public void setTabVisible(int index, boolean visible) {
        for (Tab tab : tabs) {
            if (tab.index == index) {
                tab.setVisibility(visible ? VISIBLE : GONE);
                return;
            }
        }
    }

    public View getTabView(int index) {
        for (Tab tab : tabs) {
            if (tab.index == index) return tab;
        }
        return null;
    }

    public void setTabBadge(int index, CharSequence value) {
        final Tab tab = (Tab) getTabView(index);
        if (tab != null && !TextUtils.equals(tab.badgeValue, value)) {
            tab.badgeValue = value;
            tab.updateDescription();
            tab.badge.setVisibility(value != null ? VISIBLE : GONE);
        }
    }

    public void setSelectedTab(int index) {
        if (selected == index) return;
        selected = index;
        for (Tab tab : tabs) {
            boolean active = tab.index == index;
            if (tab.isSelected() != active) tab.updateStyle(active);
        }
    }

    public void setFabClick(OnClickListener click) {
        fab.setOnClickListener(click);
    }

    public void setFabVisible(boolean visible) {
        fab.setVisibility(visible ? VISIBLE : GONE);
    }

    public void applyStyle(boolean fabVisible) {
        applyStyle(fabVisible, FloatingToolbarStyle.panelScale(), FloatingToolbarStyle.fabScale(), FloatingToolbarStyle.rounding());
    }

    public void applyStyle(boolean fabVisible, int panelScale, int fabScale, int rounding) {
        panelHeightDp = FloatingToolbarStyle.diameterDp(panelScale);
        maxWidth = dp(Math.round(420 * panelScale / 100f));
        final int fabDp = FloatingToolbarStyle.diameterDp(fabScale);
        final int hitDp = Math.max(48, fabDp);
        final LayoutParams panelParams = (LayoutParams) panel.getLayoutParams();
        panelParams.height = dp(panelHeightDp);
        panel.setLayoutParams(panelParams);
        panel.setPadding(dp(4), dp(4), dp(4), dp(4));
        final float round = dp(panelHeightDp) * rounding / 200f;
        panel.setBackground(roundRect(surfaceColor(0.08f), round));

        final LayoutParams fabParams = (LayoutParams) fab.getLayoutParams();
        fabParams.width = fabParams.height = dp(hitDp);
        fabParams.setMarginStart(dp(8));
        fab.setLayoutParams(fabParams);
        fab.setPadding(dp(13), dp(13), dp(13), dp(13));
        final int action = FloatingToolbarStyle.action();
        fab.setImageResource(FloatingToolbarStyle.ACTION_ICONS[action]);
        final int accent = color(Theme.key_featuredStickers_addButton);
        final int foreground = color(Theme.key_chats_actionIcon);
        fab.setColorFilter(foreground);
        fab.setContentDescription(getString(FloatingToolbarStyle.ACTION_LABELS[action]));
        final int shape = FloatingToolbarStyle.shape();
        fab.setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.multAlpha(foreground, 0.2f)),
            new ToolbarFabDrawable(getContext(), shape, accent, dp(fabDp)),
            new ToolbarFabDrawable(getContext(), shape, Color.WHITE, dp(fabDp))));
        setFabVisible(fabVisible && FloatingToolbarStyle.showFab());
        for (Tab tab : tabs) tab.updateStyle(tab.index == selected);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        final int width = Math.min(maxWidth, MeasureSpec.getSize(widthMeasureSpec));
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
    }

    private int color(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private int surfaceColor(float contrast) {
        return ColorUtils.blendARGB(color(Theme.key_windowBackgroundWhite), color(Theme.key_windowBackgroundWhiteBlackText), contrast);
    }

    public static GradientDrawable roundRect(int color, float radius) {
        final GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private final class Tab extends FrameLayout {
        final int index;
        final String label;
        final LinearLayout content;
        final FrameLayout iconFrame;
        final ImageView icon;
        final View badge;
        final TextView text;
        final GradientDrawable selectionBackground = roundRect(Color.TRANSPARENT, 0);
        final GradientDrawable rippleMask = roundRect(Color.WHITE, 0);
        final GradientDrawable badgeBackground = roundRect(Color.TRANSPARENT, dp(4));
        final RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(Color.TRANSPARENT), selectionBackground, rippleMask);
        CharSequence badgeValue;

        Tab(Context context, int index, int label, int iconRes) {
            super(context);
            this.index = index;
            this.label = getString(label);
            content = new LinearLayout(context);
            content.setGravity(Gravity.CENTER);
            addView(content, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
            iconFrame = new FrameLayout(context);
            content.addView(iconFrame, new LinearLayout.LayoutParams(dp(22), dp(22)));
            icon = new ImageView(context);
            icon.setImageResource(iconRes);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconFrame.addView(icon, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            setBackground(ripple);
            badge = new View(context);
            badge.setBackground(badgeBackground);
            iconFrame.addView(badge, new FrameLayout.LayoutParams(dp(7), dp(7), Gravity.TOP | Gravity.END));
            badge.setVisibility(GONE);
            text = new TextView(context);
            text.setText(this.label);
            text.setTypeface(AndroidUtilities.bold());
            text.setTextSize(13);
            text.setSingleLine();
            text.setEllipsize(TextUtils.TruncateAt.END);
            final LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            textParams.setMarginStart(dp(5));
            content.addView(text, textParams);
            content.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            updateDescription();
        }

        void updateDescription() {
            setContentDescription(badgeValue != null ? label + ", " + badgeValue : label);
        }

        void updateStyle(boolean selected) {
            setSelected(selected);
            final LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) getLayoutParams();
            final float weight = selected ? 1.85f : 1f;
            if (params.weight != weight) {
                params.weight = weight;
                setLayoutParams(params);
            }
            final int accent = color(Theme.key_windowBackgroundWhiteBlueText);
            final int foreground = selected ? accent : color(Theme.key_windowBackgroundWhiteBlackText);
            text.setTextColor(foreground);
            text.setVisibility(selected ? VISIBLE : GONE);
            icon.setColorFilter(foreground);
            badgeBackground.setColor(accent);
            badgeBackground.setCornerRadius(dp(4));
            final float radius = dp(panelHeightDp - 8) / 2f;
            final int background = ColorUtils.blendARGB(surfaceColor(0.08f), accent, 0.19f);
            selectionBackground.setColor(selected ? background : Color.TRANSPARENT);
            selectionBackground.setCornerRadius(radius);
            rippleMask.setCornerRadius(radius);
            ripple.setColor(ColorStateList.valueOf(Theme.multAlpha(accent, 0.18f)));
        }
    }
}
