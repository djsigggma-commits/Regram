package app.regram.music;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;

import java.util.function.Consumer;

/** One playlist editor for home, track menus and search; keyboard and button share validation. */
final class MusicPlaylistDialog extends Dialog {
    private final MusicTheme theme;
    private final String title, initialName;
    private final Consumer<String> onSave;
    private EditTextBoldCursor input;
    private TextView save;
    private boolean submitted;
    private final Runnable focusInput = () -> {
        if (isShowing() && input != null) {
            input.requestFocus();
            AndroidUtilities.showKeyboard(input);
        }
    };

    MusicPlaylistDialog(Context context, Theme.ResourcesProvider provider, String title, String initialName, Consumer<String> onSave) {
        super(context, R.style.TransparentDialog);
        theme = provider instanceof MusicTheme ? (MusicTheme) provider : new MusicTheme(provider);
        this.title = title;
        this.initialName = initialName;
        this.onSave = onSave;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.55f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(22), dp(24), dp(10));
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{theme.colors.surfaceHigh, ColorUtils.blendARGB(theme.colors.surfaceContainer, theme.colors.surfaceHigh, 0.35f)});
        background.setCornerRadius(dp(32));
        content.setBackground(background);

        TextView heading = label(title, 22);
        heading.setTextColor(theme.colors.onSurface);
        content.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        input = new EditTextBoldCursor(getContext());
        input.setSingleLine(true);
        input.setTextSize(18);
        input.setTextColor(theme.colors.onSurface);
        input.setHintTextColor(theme.colors.onSurfaceVariant);
        input.setCursorColor(theme.colors.primary);
        input.setHint(getString(R.string.RegramMusicPlaylistName));
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(100)});
        input.setPadding(dp(16), dp(10), dp(16), dp(10));
        input.setBackground(Theme.createRoundRectDrawable(dp(20), theme.colors.surfaceContainer));
        input.setMinHeight(dp(48));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, -2);
        inputParams.topMargin = dp(18);
        content.addView(input, inputParams);
        if (initialName != null) {
            input.setText(initialName);
            input.setSelection(input.length());
        }

        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView cancel = button(getString(R.string.Cancel));
        cancel.setOnClickListener(v -> dismiss());
        buttons.addView(cancel, new LinearLayout.LayoutParams(-2, dp(48)));
        save = button(getString(R.string.OK));
        save.setOnClickListener(v -> submit());
        buttons.addView(save, new LinearLayout.LayoutParams(-2, dp(48)));
        LinearLayout.LayoutParams buttonsParams = new LinearLayout.LayoutParams(-1, dp(56));
        buttonsParams.topMargin = dp(12);
        content.addView(buttons, buttonsParams);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { updateSave(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            submit();
            return true;
        });
        updateSave();
        setContentView(content);
        setCanceledOnTouchOutside(true);
    }

    private TextView label(String value, int size) {
        TextView label = new TextView(getContext());
        label.setText(value);
        label.setTextSize(size);
        label.setTypeface(AndroidUtilities.bold());
        return label;
    }

    private TextView button(String value) {
        TextView button = label(value, 16);
        button.setTextColor(theme.colors.primary);
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(dp(64));
        button.setPadding(dp(16), 0, dp(16), 0);
        button.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), Color.TRANSPARENT,
                Theme.multAlpha(theme.colors.primary, 0.12f)));
        return button;
    }

    private void updateSave() {
        boolean valid = MusicLayout.cleanPlaylistName(input.getText()) != null;
        save.setEnabled(valid);
        save.setAlpha(valid ? 1f : 0.38f);
    }

    private void submit() {
        String name = MusicLayout.cleanPlaylistName(input.getText());
        if (name == null || submitted) return;
        submitted = true;
        onSave.accept(name);
        dismiss();
    }

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        if (window != null) {
            int available = getContext().getResources().getDisplayMetrics().widthPixels - dp(32);
            window.setLayout(Math.min(available, dp(560)), WindowManager.LayoutParams.WRAP_CONTENT);
            window.setGravity(Gravity.CENTER);
        }
        AndroidUtilities.runOnUIThread(focusInput, 80);
    }

    @Override protected void onStop() {
        AndroidUtilities.cancelRunOnUIThread(focusInput);
        if (input != null) AndroidUtilities.hideKeyboard(input);
        super.onStop();
    }
}
