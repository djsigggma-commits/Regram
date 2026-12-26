package app.regram.chats;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Date;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import app.regram.chats.ChatTools.Template;

/** Account-local plain text, separate from Telegram Business quick replies. */
public final class ReplyTemplatesActivity extends UniversalFragment {
    private long owner;

    @Override public boolean onFragmentCreate() {
        owner = getUserConfig().getClientUserId();
        return owner > 0 && super.onFragmentCreate();
    }

    @Override protected CharSequence getTitle() { return getString(R.string.RegramTemplates); }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        var templates = ChatTools.templates(currentAccount, owner);
        items.add(UItem.asButton(-1, R.drawable.msg_add, getString(R.string.RegramNewTemplate), templates.size() + "/" + ChatTools.SLOTS)
                .setEnabled(templates.size() < ChatTools.SLOTS));
        items.add(UItem.asShadow(getString(R.string.RegramTemplateHint)));
        for (Template template : templates) {
            UItem item = UItem.asButtonWithSubtext(1 + template.slot, R.drawable.msg_edit, template.title, template.body.replace('\n', ' '), 0, 64);
            item.object2 = template;
            items.add(item);
        }
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -1) edit(null);
        else if (item.object2 instanceof Template template) edit(template);
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (!(item.object2 instanceof Template template)) return false;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.RegramDeleteTemplate))
                .setMessage(template.title).setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (d, w) -> {
                    ChatTools.save(currentAccount, owner, template, null, null);
                    listView.adapter.update(false);
                }).create());
        return true;
    }

    private EditTextBoldCursor input(LinearLayout form, boolean title, String value) {
        EditTextBoldCursor field = new EditTextBoldCursor(getParentActivity());
        field.setTextSize(16);
        field.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        field.setHint(getString(title ? R.string.RegramTemplateTitle : R.string.RegramTemplateBody));
        field.setSingleLine(title);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (title ? 0 : InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        field.setMaxLines(title ? 1 : 7);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(title ? ChatTools.TITLE_LIMIT : ChatTools.BODY_LIMIT)});
        field.setPadding(dp(24), dp(12), dp(24), dp(12));
        field.setText(value);
        field.setSelection(field.length());
        form.addView(field, -1, -2);
        return field;
    }

    private void edit(Template old) {
        if (!ChatTools.active(currentAccount, owner) || getParentActivity() == null) return;
        LinearLayout form = new LinearLayout(getParentActivity());
        form.setOrientation(LinearLayout.VERTICAL);
        var title = input(form, true, old == null ? "" : old.title);
        var body = input(form, false, old == null ? "" : old.body);
        TextView hint = new TextView(getParentActivity());
        hint.setPadding(dp(24), dp(6), dp(24), dp(8));
        hint.setTextSize(14);
        hint.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setText(getString(R.string.RegramTemplateVars));
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        form.addView(hint, -1, -2);
        var dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(old == null ? R.string.RegramNewTemplate : R.string.Edit))
                .setView(form).setPositiveButton(getString(R.string.Save), null).setNegativeButton(getString(R.string.Cancel), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!ChatTools.save(currentAccount, owner, old, title.getText().toString(), body.getText().toString())) {
                    hint.setTextColor(getThemedColor(Theme.key_text_RedRegular));
                    hint.setText(getString(R.string.RegramTemplateInvalid));
                    return;
                }
                AndroidUtilities.hideKeyboard(body);
                dialog.dismiss();
                listView.adapter.update(false);
            });
            title.requestFocus();
            AndroidUtilities.showKeyboard(title);
        });
        showDialog(dialog);
    }

    public static boolean available(ChatActivity chat) {
        ChatActivityEnterView input = chat.getChatActivityEnterView();
        return chat.getChatMode() == ChatActivity.MODE_DEFAULT && chat.canSendMessage() && input != null
                && input.isShown() && input.getEditField() != null && input.getEditField().isShown() && input.getEditField().isEnabled()
                && !input.isEditingMessage() && !input.isRecordingAudioVideo() && !input.isRecordLocked() && !input.hasAudioToSend();
    }

    public static void choose(ChatActivity chat) {
        int account = chat.getCurrentAccount();
        long owner = chat.getUserConfig().getClientUserId(), peer = chat.getDialogId();
        if (!available(chat) || owner == 0 || peer == 0) return;
        var templates = ChatTools.templates(account, owner);
        Runnable manage = () -> {
            var page = new ReplyTemplatesActivity();
            page.setCurrentAccount(account);
            chat.presentFragment(page);
        };
        if (templates.isEmpty()) { manage.run(); return; }
        String[] labels = new String[templates.size() + 1];
        for (int i = 0; i < templates.size(); i++) labels[i] = templates.get(i).title;
        labels[templates.size()] = getString(R.string.RegramManageTemplates);
        chat.showDialog(new AlertDialog.Builder(chat.getParentActivity(), chat.getResourceProvider()).setTitle(getString(R.string.RegramTemplates))
                .setItems(labels, (d, i) -> {
                    if (!ChatTools.active(account, owner) || chat.isPaused() || chat.getDialogId() != peer || chat.getCurrentAccount() != account) return;
                    if (i == templates.size()) { manage.run(); return; }
                    Template selected = templates.get(i);
                    String name = chat.getCurrentUser() != null ? UserObject.getFirstName(chat.getCurrentUser())
                            : chat.getCurrentChat() == null ? "" : chat.getCurrentChat().title;
                    Date now = new Date();
                    String expanded = selected.expand(name == null ? "" : name, android.text.format.DateFormat.getDateFormat(chat.getParentActivity()).format(now),
                            android.text.format.DateFormat.getTimeFormat(chat.getParentActivity()).format(now));
                    chat.showDialog(new AlertDialog.Builder(chat.getParentActivity(), chat.getResourceProvider()).setTitle(selected.title).setMessage(expanded)
                            .setNegativeButton(getString(R.string.Cancel), null).setPositiveButton(getString(R.string.RegramInsertTemplate), (preview, which) -> {
                                if (!ChatTools.active(account, owner) || chat.isPaused() || chat.getDialogId() != peer || chat.getCurrentAccount() != account) return;
                                if (!available(chat) || !chat.getChatActivityEnterView().insertLocalTemplate(expanded)) {
                                    BulletinFactory.of(chat).createSimpleBulletin(R.raw.info, getString(R.string.RegramTemplateUnavailable)).show();
                                }
                            }).create());
                }).setNegativeButton(getString(R.string.Cancel), null).create());
    }
}
