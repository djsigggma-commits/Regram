package app.regram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.MessageDrawable;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.SeekBarView;

import app.regram.appearance.BubbleShape;
import app.regram.appearance.QuickTheme;
import app.regram.chats.ChatsConfig;
import app.regram.chats.ChatTools;

/** A local draft, including during drags. Only Apply changes the drawables used by open chats. */
public final class BubbleEditorActivity extends BaseFragment {
    private static final int[] TITLES = {R.string.RegramRadiusIn, R.string.RegramRadiusOut, R.string.RegramRadiusJoined,
            R.string.RegramQuickIncomingTransparency, R.string.RegramQuickOutgoingTransparency};
    private final long dialog, owner;
    private final int[] values;
    private final TextView[] labels = new TextView[TITLES.length];
    private final SeekBarView[] bars = new SeekBarView[TITLES.length];

    public BubbleEditorActivity() {
        dialog = owner = 0;
        values = new int[]{BubbleShape.override(false), BubbleShape.override(true), BubbleShape.joined()};
    }

    public BubbleEditorActivity(long dialog, int account, long owner) {
        setCurrentAccount(account);
        this.dialog = dialog;
        this.owner = owner;
        ChatTools.Style saved = ChatTools.Style.load(account, owner, dialog);
        values = saved == null ? new int[]{-1, -1, -1, -1, -1} : saved.draft();
    }
    private Preview preview;
    private final Rect sliderBounds = new Rect();

    @Override public boolean isSwipeBackEnabled(MotionEvent event) {
        if (event != null) {
            for (SeekBarView bar : bars) {
                if (bar != null && bar.getGlobalVisibleRect(sliderBounds)
                        && sliderBounds.contains((int) event.getRawX(), (int) event.getRawY())) return false;
            }
        }
        return super.isSwipeBackEnabled(event);
    }

    @Override public View createView(Context context) {
        actionBar.setTitle(getString(dialog == 0 ? R.string.OEChatsBubbleEditor : R.string.RegramChatStyle));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        ScrollView scroll = new ScrollView(context);
        fragmentView = scroll;
        scroll.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows, -1, -2);
        preview = new Preview(context);
        preview.setContentDescription(getString(R.string.RegramQuickPreview));
        rows.addView(preview, -1, dp(200));
        for (int i = 0; i < values.length; i++) {
            int index = i;
            TextView label = labels[i] = new TextView(context);
            label.setPadding(dp(21), dp(12), dp(21), 0);
            label.setTextSize(15);
            label.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            rows.addView(label, -1, -2);
            SeekBarView bar = bars[i] = new SeekBarView(context, true, getResourceProvider());
            bar.setReportChanges(true);
            bar.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override public void onSeekBarDrag(boolean stop, float progress) {
                    values[index] = Math.round(Math.max(0, Math.min(1, progress)) * steps(index)) - offset(index);
                    update(index, false);
                }
                @Override public void onSeekBarPressed(boolean pressed) {}
            });
            // Keep the first/last thumb position outside Android's edge gesture area.
            LinearLayout.LayoutParams track = new LinearLayout.LayoutParams(-1, dp(44));
            track.leftMargin = track.rightMargin = dp(20);
            rows.addView(bar, track);
            update(i, true);
        }
        TextSettingsCell apply = new TextSettingsCell(context);
        apply.setText(getString(R.string.Apply), true);
        apply.setOnClickListener(v -> {
            if (dialog != 0) {
                if (ChatTools.Style.save(currentAccount, owner, dialog, values)) finishFragment();
                return;
            }
            ChatsConfig.incomingRadius.setConfigInt(values[0]);
            ChatsConfig.outgoingRadius.setConfigInt(values[1]);
            ChatsConfig.joinedRadius.setConfigInt(values[2]);
            Theme.applyChatTheme(false, true);
            if (parentLayout != null) parentLayout.rebuildAllFragmentViews(false, false);
            finishFragment();
        });
        rows.addView(apply);
        TextSettingsCell reset = new TextSettingsCell(context);
        reset.setText(getString(R.string.Reset), false);
        reset.setOnClickListener(v -> {
            java.util.Arrays.fill(values, -1);
            if (dialog == 0) values[2] = 6;
            for (int i = 0; i < values.length; i++) update(i, true);
        });
        rows.addView(reset);
        TextView hint = new TextView(context);
        hint.setText(getString(dialog == 0 ? R.string.RegramRadiusHint : R.string.RegramChatStyleHint));
        hint.setTextSize(14);
        hint.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        hint.setPadding(dp(21), dp(12), dp(21), dp(24));
        rows.addView(hint);
        return scroll;
    }

    private int offset(int index) { return index == 2 && dialog == 0 ? 0 : 1; }
    private int steps(int index) { return (index >= 3 ? 80 : index == 2 ? BubbleShape.MAX_JOINED : BubbleShape.MAX_RADIUS) + offset(index); }

    private void update(int index, boolean moveThumb) {
        int value = values[index];
        String label = getString(TITLES[index]) + ": " + (value < 0 ? getString(R.string.RegramRadiusAuto) : value + (index >= 3 ? "%" : " dp"));
        labels[index].setText(label);
        bars[index].setContentDescription(label);
        if (moveThumb) bars[index].setProgress((value + offset(index)) / (float) steps(index));
        preview.invalidate();
    }

    private final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final MessageDrawable[] shapes = {new MessageDrawable(MessageDrawable.TYPE_TEXT, false, false),
                new MessageDrawable(MessageDrawable.TYPE_TEXT, true, false)};
        private final String[] samples = {getString(R.string.RegramQuickIncoming), getString(R.string.RegramQuickOutgoing)};

        Preview(Context context) { super(context); }

        @Override protected void onDraw(Canvas canvas) {
            canvas.drawColor(getThemedColor(Theme.key_windowBackgroundGray));
            for (int side = 0; side < 2; side++) {
                boolean out = side == 1;
                int inherited = dialog == 0 ? QuickTheme.bubbleRadius(SharedConfig.bubbleRadius) : BubbleShape.radius(out, SharedConfig.bubbleRadius);
                int radius = dp(values[side] < 0 ? inherited : values[side]);
                int joined = dp(values[2] < 0 ? BubbleShape.joined() : values[2]);
                int opacity = dialog != 0 && values[3 + side] >= 0 ? Math.round(255 * (100 - values[3 + side]) / 100f) : QuickTheme.bubbleAlpha(out);
                int width = Math.min(getWidth() - dp(36), Math.max(getWidth() * 2 / 3, dp(184)));
                for (int row = 0; row < 2; row++) {
                    int w = width - (row == side ? 0 : dp(24));
                    int x = out ? getWidth() - dp(12) - w : dp(12);
                    int y = dp(8 + side * 96 + row * 44);
                    MessageDrawable shape = shapes[side];
                    shape.setBounds(x, y, x + w, y + dp(44));
                    shape.setTopBottomNear(row == 1, row == 0);
                    paint.setColor(getThemedColor(out ? Theme.key_chat_outBubble : Theme.key_chat_inBubble));
                    paint.setAlpha(paint.getAlpha() * opacity / 255);
                    canvas.drawPath(shape.editorPath(radius, joined), paint);
                    paint.setColor(getThemedColor(out ? Theme.key_chat_messageTextOut : Theme.key_chat_messageTextIn));
                    String text = samples[side];
                    paint.setTextSize(dp(15));
                    float length = paint.measureText(text);
                    if (length > w - dp(42)) paint.setTextSize(dp(15) * (w - dp(42)) / length);
                    canvas.drawText(text, x + dp(out ? 17 : 23), y + dp(22) - (paint.ascent() + paint.descent()) / 2, paint);
                }
            }
        }
    }
}
