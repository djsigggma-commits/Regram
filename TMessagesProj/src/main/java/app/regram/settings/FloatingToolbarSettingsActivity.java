package app.regram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;

import java.util.function.IntConsumer;

import app.regram.appearance.FloatingToolbarStyle;
import app.regram.appearance.FloatingToolbarView;
import app.regram.appearance.ToolbarFabDrawable;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;

public final class FloatingToolbarSettingsActivity extends BaseFragment {
    private final TextView[] actions = new TextView[FloatingToolbarStyle.ACTION_LABELS.length];
    private final TextView[] shapes = new TextView[FloatingToolbarStyle.SHAPE_COUNT];
    private LinearLayout cardControls, toolbarControls, shapeGrid;
    private FloatingToolbarView preview;
    private TextView shapeHeader, shapeDetail;
    private String[] shapeNames;
    private int panelScale, fabScale, rounding;

    @Override
    public View createView(Context context) {
        actionBar.setTitle(getString(R.string.RegramToolbarSettings));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        final ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(color(Theme.key_windowBackgroundGray));
        final LinearLayout column = column(context);
        column.setPadding(dp(12), dp(8), dp(12), dp(24));
        scroll.addView(column);
        shapeNames = context.getResources().getStringArray(R.array.RegramToolbarShapeNames);

        section(column, R.string.MainTabsChats);
        toggle(column, R.string.RegramRoundedDialogCards, R.string.RegramRoundedDialogCardsInfo,
            NekoConfig.regramRoundedDialogCards, this::updateVisibility);
        cardControls = column(context);
        add(column, cardControls, 8);
        final LinearLayout radiusCard = addCard(cardControls, 0);
        slider(radiusCard, R.string.RegramDialogCardRadius, " dp", 0, FloatingToolbarStyle.MAX_CARD_RADIUS,
            FloatingToolbarStyle.cardRadius(), NekoConfig.regramDialogCardRadius, null);

        section(column, R.string.OEBottomNavigationBar);
        toggle(column, R.string.RegramFloatingToolbar, R.string.RegramFloatingToolbarInfo,
            NekoConfig.regramFloatingToolbar, this::updateVisibility);
        toolbarControls = column(context);
        add(column, toolbarControls, 4);
        toggle(toolbarControls, R.string.RegramToolbarShowFab, R.string.RegramToolbarShowFabInfo,
            NekoConfig.regramToolbarShowFab, this::refreshPreview);
        toggle(toolbarControls, R.string.RegramToolbarHaptics, R.string.RegramToolbarHapticsInfo,
            NekoConfig.regramToolbarHaptics, null);

        panelScale = FloatingToolbarStyle.panelScale();
        fabScale = FloatingToolbarStyle.fabScale();
        rounding = FloatingToolbarStyle.rounding();
        final LinearLayout previewCard = addCard(toolbarControls, 12);
        add(previewCard, text(context, getString(R.string.RegramToolbarPreview), 14, true), 0);
        final FrameLayout previewFrame = new FrameLayout(context);
        previewFrame.setBackground(FloatingToolbarView.roundRect(color(Theme.key_windowBackgroundGray), dp(14)));
        preview = new FloatingToolbarView(context, getResourceProvider(), true);
        preview.addTab(0, R.string.MainTabsChats, R.drawable.msg_discussion, null, null);
        preview.addTab(1, R.string.MainTabsContacts, R.drawable.msg_contacts, null, null);
        preview.addTab(2, R.string.Settings, R.drawable.msg_settings, null, null);
        preview.addTab(3, R.string.MainTabsProfile, R.drawable.msg_openprofile, null, null);
        preview.setSelectedTab(0);
        previewFrame.addView(preview, new FrameLayout.LayoutParams(-1, dp(88), Gravity.CENTER));
        add(previewCard, previewFrame, 6);

        final LinearLayout sizeControls = new LinearLayout(context);
        add(previewCard, sizeControls, 8);
        final LinearLayout panelSize = column(context);
        final LinearLayout fabSize = column(context);
        sizeControls.addView(panelSize, new LinearLayout.LayoutParams(0, -2, 1));
        sizeControls.addView(fabSize, new LinearLayout.LayoutParams(0, -2, 1));
        slider(panelSize, R.string.RegramToolbarPanelScale, "%", FloatingToolbarStyle.MIN_SCALE,
            FloatingToolbarStyle.MAX_SCALE, panelScale, NekoConfig.regramToolbarPanelScale, v -> { panelScale = v; refreshPreview(); });
        slider(fabSize, R.string.RegramToolbarFabScale, "%", FloatingToolbarStyle.MIN_SCALE,
            FloatingToolbarStyle.MAX_SCALE, fabScale, NekoConfig.regramToolbarFabScale, v -> { fabScale = v; refreshPreview(); });
        final LinearLayout roundCard = addCard(toolbarControls, 8);
        slider(roundCard, R.string.RegramToolbarRound, "%", 0, FloatingToolbarStyle.MAX_ROUNDING,
            rounding, NekoConfig.regramToolbarRound, v -> { rounding = v; refreshPreview(); });
        final TextView roundingInfo = text(context, getString(R.string.RegramToolbarRoundInfo), 13, false);
        roundingInfo.setGravity(Gravity.CENTER);
        roundingInfo.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2));
        add(toolbarControls, roundingInfo, 8);

        createActions(context);
        createShapePicker(context);
        updateVisibility();
        refreshPreview();
        return fragmentView = scroll;
    }

    private void createActions(Context context) {
        section(toolbarControls, R.string.RegramToolbarFabAction);
        final LinearLayout row = new LinearLayout(context);
        add(toolbarControls, row, 0);
        for (int i = 0; i < actions.length; i++) {
            final int action = i;
            final TextView button = actions[i] = text(context, getString(FloatingToolbarStyle.ACTION_LABELS[i]), 13, true);
            button.setMinHeight(dp(48));
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(4), dp(4), dp(4), dp(4));
            final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
            if (i > 0) params.setMarginStart(dp(3));
            row.addView(button, params);
            button.setFocusable(true);
            button.setOnClickListener(v -> {
                if (FloatingToolbarStyle.action() == action) return;
                NekoConfig.regramToolbarFabAction.setConfigInt(action);
                refreshChoices();
                settingsChanged();
            });
        }
    }

    private void createShapePicker(Context context) {
        shapeHeader = text(context, "", 15, true);
        shapeHeader.setMinHeight(dp(48));
        shapeHeader.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        shapeHeader.setPadding(dp(12), 0, dp(12), 0);
        shapeHeader.setBackground(FloatingToolbarView.roundRect(surface(false), dp(14)));
        shapeHeader.setFocusable(true);
        add(toolbarControls, shapeHeader, 10);
        shapeGrid = addCard(toolbarControls, 6);
        shapeDetail = text(context, "", 14, true);
        add(shapeGrid, shapeDetail, 0);
        final TextView hint = text(context, getString(R.string.RegramToolbarShapeInfo), 13, false);
        hint.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText2));
        add(shapeGrid, hint, 4);
        for (int offset = 0; offset < shapes.length; offset += 5) {
            final LinearLayout row = new LinearLayout(context);
            add(shapeGrid, row, 5);
            for (int i = offset; i < Math.min(offset + 5, shapes.length); i++) {
                final int shape = i;
                final TextView tile = shapes[i] = text(context, String.valueOf(i + 1), 12, true);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(0, dp(8), 0, dp(4));
                tile.setContentDescription(shapeNames[i]);
                tile.setMinHeight(dp(54));
                tile.setFocusable(true);
                final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
                params.setMargins(dp(2), 0, dp(2), 0);
                row.addView(tile, params);
                tile.setOnClickListener(v -> {
                    if (FloatingToolbarStyle.shape() == shape) return;
                    NekoConfig.regramToolbarFabShape.setConfigInt(shape);
                    refreshChoices();
                    settingsChanged();
                });
            }
        }
        shapeGrid.setVisibility(View.GONE);
        shapeHeader.setOnClickListener(v -> {
            shapeGrid.setVisibility(shapeGrid.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            refreshShapeHeader();
        });
        refreshChoices();
    }

    private void refreshChoices() {
        final int action = FloatingToolbarStyle.action(), shape = FloatingToolbarStyle.shape();
        for (int i = 0; i < actions.length; i++) {
            actions[i].setSelected(i == action);
            actions[i].setBackground(FloatingToolbarView.roundRect(surface(i == action), dp(14)));
        }
        for (int i = 0; i < shapes.length; i++) {
            final TextView tile = shapes[i];
            tile.setSelected(i == shape);
            tile.setBackground(FloatingToolbarView.roundRect(surface(i == shape), dp(12)));
            final Drawable icon = new ToolbarFabDrawable(tile.getContext(), i,
                color(i == shape ? Theme.key_featuredStickers_addButton : Theme.key_windowBackgroundWhiteBlackText), dp(26));
            icon.setBounds(0, 0, dp(30), dp(30));
            tile.setCompoundDrawables(null, icon, null, null);
        }
        refreshShapeHeader();
        refreshPreview();
    }

    private void refreshShapeHeader() {
        final int shape = FloatingToolbarStyle.shape();
        shapeHeader.setText(getString(R.string.RegramToolbarFabShape) + " · " + shapeNames[shape]
            + (shapeGrid.getVisibility() == View.VISIBLE ? "  ▴" : "  ▾"));
        shapeDetail.setText((shape + 1) + " / " + shapes.length + " · " + shapeNames[shape]);
    }

    private void toggle(LinearLayout parent, int title, int description, ConfigItem item, Runnable after) {
        final TextCheckCell toggle = new TextCheckCell(parent.getContext(), getResourceProvider());
        toggle.setTextAndValueAndCheck(getString(title), getString(description), item.Bool(), true, false);
        toggle.setBackground(FloatingToolbarView.roundRect(color(Theme.key_windowBackgroundWhite), dp(16)));
        toggle.setFocusable(true);
        toggle.setOnClickListener(v -> {
            toggle.setChecked(item.toggleConfigBool());
            if (after != null) after.run();
            settingsChanged();
        });
        add(parent, toggle, 4);
    }

    private void slider(LinearLayout parent, int title, String unit, int min, int max, int initial,
                        ConfigItem item, IntConsumer previewChange) {
        final Context context = parent.getContext();
        final TextView label = text(context, "", 14, true);
        final String name = getString(title);
        label.setText(name + " · " + initial + unit);
        add(parent, label, 0);
        final SeekBar seekBar = new SeekBar(context);
        seekBar.setMax(max - min);
        seekBar.setProgress(initial - min);
        seekBar.setContentDescription(name);
        final ColorStateList tint = ColorStateList.valueOf(color(Theme.key_featuredStickers_addButton));
        seekBar.setProgressTintList(tint);
        seekBar.setThumbTintList(tint);
        add(parent, seekBar, 4);
        seekBar.setMinimumHeight(dp(40));
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean tracking;

            @Override public void onStartTrackingTouch(SeekBar view) { tracking = true; }

            @Override public void onProgressChanged(SeekBar view, int progress, boolean fromUser) {
                final int value = min + progress;
                label.setText(name + " · " + value + unit);
                if (previewChange != null) previewChange.accept(value);
                if (fromUser && !tracking) save(value); // keyboard and accessibility
            }

            @Override public void onStopTrackingTouch(SeekBar view) {
                tracking = false;
                save(min + view.getProgress());
            }

            private void save(int value) {
                if (item.Int() != value) {
                    item.setConfigInt(value);
                    settingsChanged();
                }
            }
        });
    }

    private void updateVisibility() {
        cardControls.setVisibility(NekoConfig.regramRoundedDialogCards.Bool() ? View.VISIBLE : View.GONE);
        toolbarControls.setVisibility(NekoConfig.regramFloatingToolbar.Bool() ? View.VISIBLE : View.GONE);
    }

    private void refreshPreview() {
        preview.applyStyle(true, panelScale, fabScale, rounding);
    }

    private void settingsChanged() {
        if (getParentLayout() != null) {
            getParentLayout().rebuildAllFragmentViews(false, false);
        }
    }

    private int color(int key) { return Theme.getColor(key, getResourceProvider()); }

    private int surface(boolean selected) {
        final int base = color(Theme.key_windowBackgroundWhite);
        return ColorUtils.blendARGB(base,
            color(selected ? Theme.key_featuredStickers_addButton : Theme.key_windowBackgroundWhiteBlackText),
            selected ? 0.26f : 0.08f);
    }

    private static LinearLayout column(Context context) {
        final LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        return container;
    }

    private void section(LinearLayout parent, int title) {
        final TextView header = text(parent.getContext(), getString(title), 20, true);
        header.setPadding(dp(4), dp(7), dp(4), dp(5));
        add(parent, header, 10);
    }

    private LinearLayout addCard(LinearLayout parent, int top) {
        final LinearLayout card = column(parent.getContext());
        card.setBackground(FloatingToolbarView.roundRect(surface(false), dp(16)));
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        add(parent, card, top);
        return card;
    }

    private TextView text(Context context, String label, int size, boolean bold) {
        final TextView view = new TextView(context);
        view.setText(label);
        view.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        view.setTextSize(size);
        if (bold) view.setTypeface(AndroidUtilities.bold());
        return view;
    }

    private static void add(LinearLayout parent, View child, int topDp) {
        final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topDp);
        parent.addView(child, params);
    }
}
