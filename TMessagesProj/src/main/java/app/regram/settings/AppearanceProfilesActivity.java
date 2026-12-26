package app.regram.settings;

import static app.regram.appearance.AppearanceProfile.Field.*;
import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Stories.StoriesUtilities;

import java.util.ArrayList;

import app.regram.appearance.AppearanceProfile;
import app.regram.appearance.QuickTheme;
import tw.nekomimi.nekogram.NekoConfig;

public final class AppearanceProfilesActivity extends UniversalFragment {
    private static final int EXPORT = -1, IMPORT = -2, UNDO = -3, SLOTS = 5;
    private static String key(int slot) { return "RegramLookSlot1_" + slot; }
    private static String name(int slot) {
        return NekoConfig.getPreferences().getString(key(slot) + "_name", getString(R.string.RegramProfileSlot) + " " + slot);
    }
    private static AppearanceProfile saved(int slot) {
        return AppearanceProfile.parse(NekoConfig.getPreferences().getString(key(slot), ""));
    }

    @Override protected CharSequence getTitle() { return getString(R.string.RegramLooks); }
    @Override public View createView(Context context) {
        View view = super.createView(context);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        return view;
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(EXPORT, R.drawable.msg_share, getString(R.string.RegramLookShare)));
        items.add(UItem.asButton(IMPORT, R.drawable.msg_edit, getString(R.string.RegramLookImport)));
        if (AppearanceProfile.previous() != null) items.add(UItem.asButton(UNDO, R.drawable.msg_reset, getString(R.string.RegramLookUndo)));
        items.add(UItem.asShadow(getString(R.string.RegramLookHelp)));
        AppearanceProfile current = AppearanceProfile.capture();
        for (int slot = 1; slot <= SLOTS; slot++) {
            AppearanceProfile profile = saved(slot);
            String state = profile == null ? getString(R.string.RegramQuickEmptySlot)
                    : current.changesFrom(profile) == 0 ? getString(R.string.RegramLookMatch) : getString(R.string.RegramLookPreview);
            items.add(UItem.asButton(slot, name(slot), state));
        }
        items.add(UItem.asShadow(getString(R.string.RegramLookSlots)));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == EXPORT) share(AppearanceProfile.capture());
        else if (item.id == IMPORT) input(0);
        else if (item.id == UNDO) preview(getString(R.string.RegramLookUndo), AppearanceProfile.previous(), true);
        else if (item.id > 0 && item.id <= SLOTS) {
            AppearanceProfile profile = saved(item.id);
            if (profile == null) input(item.id);
            else preview(name(item.id), profile, false);
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        int slot = item.id;
        if (slot < 1 || slot > SLOTS) return false;
        AppearanceProfile profile = saved(slot);
        if (profile == null) return false;
        ItemOptions.makeOptions(this, view)
                .add(R.drawable.msg_share, getString(R.string.ShareFile), () -> share(profile))
                .add(R.drawable.msg_saved, getString(R.string.RegramLookReplace), () -> input(slot))
                .add(R.drawable.msg_delete, getString(R.string.Delete), true, () -> showDialog(
                        new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.RegramQuickDeletePreset))
                                .setMessage(name(slot)).setNegativeButton(getString(R.string.Cancel), null)
                                .setPositiveButton(getString(R.string.Delete), (d, w) -> {
                                    NekoConfig.getPreferences().edit().remove(key(slot)).remove(key(slot) + "_name").apply();
                                    listView.adapter.update(false);
                                }).create())).show();
        return true;
    }

    private void share(AppearanceProfile profile) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, profile.encode());
        getParentActivity().startActivity(Intent.createChooser(send, getTitle()));
    }

    private void input(int slot) {
        boolean importing = slot == 0;
        EditTextBoldCursor text = new EditTextBoldCursor(getParentActivity());
        text.setTextSize(16);
        text.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        text.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        text.setSingleLine(!importing);
        text.setMaxLines(importing ? 6 : 1);
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (importing ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(importing ? AppearanceProfile.LIMIT + 1 : 40)});
        LinearLayout form = new LinearLayout(getParentActivity());
        form.setOrientation(LinearLayout.VERTICAL);
        form.addView(text, new LinearLayout.LayoutParams(-1, -2));
        TextView error = new TextView(getParentActivity());
        error.setTextColor(getThemedColor(Theme.key_text_RedRegular));
        error.setTextSize(14);
        error.setText(getString(R.string.RegramLookInvalid));
        error.setPadding(dp(24), dp(4), dp(24), dp(8));
        error.setVisibility(View.GONE);
        error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(error, new LinearLayout.LayoutParams(-1, -2));
        text.setPadding(dp(24), dp(8), dp(24), dp(8));
        text.setHint(importing ? "regram-style:1:…" : getString(R.string.RegramQuickPresetName));
        if (!importing) {
            text.setText(name(slot));
            text.selectAll();
        }
        int title = importing ? R.string.RegramLookImport : saved(slot) == null ? R.string.RegramQuickSavePreset : R.string.RegramLookReplace;
        var dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(title)).setView(form)
                .setPositiveButton(getString(importing ? R.string.RegramLookPreview : R.string.Save), null)
                .setNegativeButton(getString(R.string.Cancel), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String value = text.getText().toString().trim();
                if (importing) {
                    AppearanceProfile profile = text.length() > AppearanceProfile.LIMIT ? null : AppearanceProfile.parse(value);
                    if (profile == null) {
                        error.setVisibility(View.VISIBLE);
                        return;
                    }
                    AndroidUtilities.hideKeyboard(text);
                    dialog.dismiss();
                    preview(getString(R.string.RegramLookPreview), profile, false);
                } else {
                    if (value.isEmpty()) value = getString(R.string.RegramProfileSlot) + " " + slot;
                    NekoConfig.getPreferences().edit().putString(key(slot), AppearanceProfile.capture().encode())
                            .putString(key(slot) + "_name", value).apply();
                    AndroidUtilities.hideKeyboard(text);
                    dialog.dismiss();
                    listView.adapter.update(false);
                }
            });
            text.requestFocus();
            AndroidUtilities.showKeyboard(text);
        });
        showDialog(dialog);
    }

    private void preview(String title, AppearanceProfile profile, boolean undo) {
        if (profile == null) return;
        Context context = getParentActivity();
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), 0, dp(24), dp(8));
        body.addView(new Sample(context, profile), new LinearLayout.LayoutParams(-1, dp(128)));
        int count = profile.changesFrom(AppearanceProfile.capture());
        TextView summary = new TextView(context);
        summary.setPadding(0, dp(12), 0, 0);
        summary.setTextSize(15);
        summary.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        ArrayList<String> features = new ArrayList<>();
        if (profile.enabled(QUICK)) features.add(getString(R.string.RegramQuickTheme));
        if (profile.enabled(MONO)) features.add("MonoColor UI");
        if (profile.enabled(LEFT)) features.add("AllLeft");
        if (profile.enabled(MENTIONS)) features.add("MentionAvatars");
        summary.setText((features.isEmpty() ? getString(R.string.RegramQuickOriginal) : TextUtils.join(", ", features))
                + "\n" + (count == 0 ? getString(R.string.RegramLookMatch) : getString(R.string.RegramLookChanges) + ": " + count));
        body.addView(summary);
        var dialog = new AlertDialog.Builder(context, getResourceProvider()).setTitle(title).setView(body)
                .setNegativeButton(getString(R.string.Close), null);
        if (count != 0) dialog.setPositiveButton(getString(undo ? R.string.Undo : R.string.Apply), (d, w) -> {
            if (!profile.apply(undo)) return;
            Theme.applyCommonTheme();
            Theme.applyDialogsTheme();
            Theme.applyChatTheme(false, true);
            StoriesUtilities.updateColors();
            for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
                if (!UserConfig.getInstance(i).isClientActivated()) continue;
                NotificationCenter.getInstance(i).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
                NotificationCenter.getInstance(i).postNotificationName(NotificationCenter.dialogsNeedReload);
            }
            if (parentLayout != null) parentLayout.rebuildAllFragmentViews(false, false);
            listView.adapter.update(false);
            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.RegramLookApplied)).show();
        });
        showDialog(dialog.create());
    }

    /** Sample the underlying theme, not the current adjustments. No temporary preference writes. */
    private static final class Sample extends View {
        private final AppearanceProfile profile;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Sample(Context context, AppearanceProfile profile) {
            super(context);
            this.profile = profile;
            paint.setTextSize(dp(14));
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas canvas) {
            boolean owner = QuickTheme.beginResolve();
            try {
                canvas.drawColor(tune(Theme.getColor(Theme.key_windowBackgroundGray)));
                message(canvas, false, dp(10));
                message(canvas, true, dp(70));
            } finally {
                QuickTheme.endResolve(owner);
            }
        }
        private int tune(int color) {
            return profile.enabled(QUICK) ? QuickTheme.transform(color, profile.get(CONTRAST), profile.get(SATURATION), profile.get(BRIGHTNESS)) : color;
        }
        private void message(Canvas canvas, boolean own, int top) {
            boolean out = own && !profile.enabled(LEFT);
            boolean quick = profile.enabled(QUICK);
            int color = profile.get(out ? OUT_COLOR : IN_COLOR);
            if (!quick || color == 0) color = Theme.getColor(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble);
            int alpha = profile.get(out ? OUT_ALPHA : IN_ALPHA);
            if (alpha < 0) alpha = profile.get(AppearanceProfile.Field.ALPHA);
            paint.setColor(tune(color));
            if (quick) paint.setAlpha(paint.getAlpha() * (100 - alpha) / 100);
            int left = out ? dp(40) : dp(8), right = getWidth() - (out ? dp(8) : dp(40));
            int radius = dp(quick && profile.get(RADIUS) >= 0 ? profile.get(RADIUS) : 16);
            canvas.drawRoundRect(left, top, right, top + dp(48), radius, radius, paint);
            paint.setColor(Theme.getColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
            String label = getString(own ? R.string.RegramQuickOutgoing : R.string.RegramQuickIncoming);
            float size = dp(14);
            paint.setTextSize(size);
            float width = paint.measureText(label);
            float space = Math.max(1, right - left - dp(24));
            if (width > space) paint.setTextSize(size * space / width);
            canvas.drawText(label, left + dp(12), top + dp(29), paint);
        }
    }
}
