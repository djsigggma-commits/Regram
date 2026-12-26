package app.regram.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.SeekBarView;

/** Live audition, with one commit on Apply. Dismissing in any other way discards the preview. */
public final class MusicSoundDialog extends LinearLayout {
    private static final int[][] PRESETS = {{0, 0, 0, 0, 0}, {5, 2, 0, -1, 0}, {-2, -1, 3, 2, 0}, {-1, 0, 0, 2, 4}};
    private final TextView[] labels = new TextView[MusicDsp.BANDS];
    private final SeekBarView[] bars = new SeekBarView[MusicDsp.BANDS];
    private final MusicSound.Meter token;
    private final TextCheckCell normalize;
    private final int[] gains;
    private final Theme.ResourcesProvider provider;

    public static void show(Activity activity, Theme.ResourcesProvider provider) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        MusicSoundDialog form = new MusicSoundDialog(activity, provider);
        AlertDialog dialog = new AlertDialog.Builder(activity, provider)
                .setTitle(getString(R.string.RegramMusicSound)).setView(form)
                .setPositiveButton(getString(R.string.Apply), (d, w) -> MusicSound.finish(form.token, true))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setNeutralButton(getString(R.string.Reset), null)
                .setOnDismissListener(d -> MusicSound.finish(form.token, false)).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            form.normalize.setChecked(false);
            form.setPreset(0);
        }));
        dialog.show();
    }

    private MusicSoundDialog(Activity activity, Theme.ResourcesProvider provider) {
        super(activity);
        this.provider = provider;
        token = MusicSound.begin();
        gains = MusicSound.current.draft();
        setOrientation(VERTICAL);
        addView(new Levels(activity), -1, dp(36));
        for (int i = 0; i < gains.length; i++) {
            int index = i;
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(22), 0, dp(16), 0);
            TextView label = labels[i] = new TextView(activity);
            label.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, provider));
            label.setTextSize(13);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(label, new LayoutParams(0, -2, 0.43f));
            SeekBarView bar = bars[i] = new SeekBarView(activity, true, provider);
            bar.setReportChanges(true);
            bar.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override public void onSeekBarDrag(boolean stop, float progress) {
                    int gain = Math.round(Math.max(0, Math.min(1, progress)) * (MusicDsp.RANGE * 2)) - MusicDsp.RANGE;
                    if (gain != gains[index]) {
                        gains[index] = gain;
                        preview();
                    }
                    update(index, stop);
                }
                @Override public int getStepsCount() { return MusicDsp.RANGE * 2; }
                @Override public CharSequence getContentDescription() { return labels[index].getText(); }
            });
            row.addView(bar, new LayoutParams(0, dp(46), 0.57f));
            addView(row, -1, -2);
            update(i, true);
        }
        TextSettingsCell presets = new TextSettingsCell(activity, 22, provider);
        presets.setText(getString(R.string.RegramSoundPreset), true);
        presets.setTextColor(Theme.getColor(Theme.key_dialogTextBlue, provider));
        presets.setOnClickListener(v -> new AlertDialog.Builder(activity, provider)
                .setTitle(getString(R.string.RegramSoundPreset))
                .setItems(new String[]{getString(R.string.RegramSoundFlat), getString(R.string.RegramSoundBass),
                        getString(R.string.RegramSoundVoice), getString(R.string.RegramSoundBright)}, (d, i) -> setPreset(i))
                .setNegativeButton(getString(R.string.Cancel), null).show());
        addView(presets, -1, -2);
        normalize = new TextCheckCell(activity, 22, true, provider);
        normalize.setTextAndCheck(getString(R.string.RegramSoundNormalize), MusicSound.current.normalize, false);
        normalize.setOnClickListener(v -> {
            normalize.setChecked(!normalize.isChecked());
            preview();
        });
        addView(normalize, -1, -2);
        TextView hint = new TextView(activity);
        hint.setTextSize(14);
        hint.setPadding(dp(22), dp(6), dp(22), dp(8));
        hint.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, provider));
        hint.setText(getString(R.string.RegramSoundHint));
        addView(hint, -1, -2);
    }

    private void update(int i, boolean snap) {
        String db = (gains[i] > 0 ? "+" : "") + gains[i];
        String label = LocaleController.formatString(R.string.RegramSoundBand, MusicDsp.frequency(i), db);
        labels[i].setText(label);
        bars[i].setContentDescription(label);
        if (snap) bars[i].setProgress((gains[i] + MusicDsp.RANGE) / (float) (2 * MusicDsp.RANGE));
    }

    private void preview() {
        MusicSound.change(token, new MusicDsp.Curve(gains, normalize.isChecked()));
    }

    private void setPreset(int index) {
        System.arraycopy(PRESETS[index], 0, gains, 0, gains.length);
        for (int i = 0; i < gains.length; i++) update(i, true);
        preview();
    }

    @Override protected void onDetachedFromWindow() {
        MusicSound.finish(token, false);
        super.onDetachedFromWindow();
    }

    private final class Levels extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] level = new float[2];
        private final int off = Theme.getColor(Theme.key_divider, provider);
        private final int on = Theme.getColor(Theme.key_dialogTextBlue, provider);
        private final int hot = Theme.getColor(Theme.key_text_RedRegular, provider);

        Levels(Context context) {
            super(context);
            setContentDescription(getString(R.string.RegramSoundMeter));
            paint.setTextSize(dp(11));
        }

        @Override protected void onDraw(Canvas canvas) {
            int peaks = token.read();
            float step = (getWidth() - dp(62)) / 24f;
            for (int i = 0; i < 2; i++) {
                int peak = i == 0 ? peaks >>> 16 : peaks & 65535;
                float value = peak == 0 ? 0 : (float) (24 + 10 * Math.log10(peak / 32768.0));
                level[i] = Math.max(0, Math.max(level[i] - 1.5f, value));
                int y = dp(10 + 15 * i);
                paint.setColor(on);
                canvas.drawText(i == 0 ? "L" : "R", dp(22), y + dp(4), paint);
                for (int j = 0; j < 24; j++) {
                    float x = dp(40) + step * j;
                    paint.setColor(j >= level[i] ? off : j == 23 ? hot : on);
                    canvas.drawRoundRect(x, y - dp(3), x + step - dp(2), y + dp(3), dp(1), dp(1), paint);
                }
            }
            if (MusicSound.preview == token && isShown()) postInvalidateDelayed(peaks != 0 || level[0] + level[1] > 0 ? 50 : 250);
        }
    }
}
