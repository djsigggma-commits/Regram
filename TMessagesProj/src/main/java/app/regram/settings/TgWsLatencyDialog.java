package app.regram.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.util.Arrays;

import app.regram.proxy.TgWsProxy;

/** A test is always user-initiated. Chart refreshes read local counters only. */
final class TgWsLatencyDialog extends LinearLayout implements Runnable {
    private final BaseFragment host;
    private final TextView summary;
    private final Chart chart;
    private final AlertDialog dialog;
    private boolean testing, online;
    private long[] samples;

    static void show(BaseFragment host) {
        if (host.getParentActivity() == null) return;
        TgWsLatencyDialog content = new TgWsLatencyDialog(host);
        host.showDialog(content.dialog);
    }

    private TgWsLatencyDialog(BaseFragment host) {
        super(host.getParentActivity());
        this.host = host;
        setOrientation(VERTICAL);
        setPadding(dp(24), 0, dp(24), dp(6));
        chart = new Chart(getContext());
        addView(chart, new LayoutParams(LayoutParams.MATCH_PARENT, dp(112)));
        summary = new TextView(getContext());
        summary.setTextSize(15);
        summary.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        summary.setLineSpacing(dp(3), 1f);
        addView(summary, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        dialog = new AlertDialog.Builder(getContext(), host.getResourceProvider())
                .setTitle(getString(R.string.TgWsHistory)).setView(this)
                .setNegativeButton(getString(R.string.Close), null)
                .setNeutralButton(getString(R.string.Clear), null)
                .setPositiveButton(getString(R.string.TgWsRun), null).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                TgWsProxy.check(host.getConnectionsManager());
                run();
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                TgWsProxy.clearLatencyHistory();
                run();
            });
            run();
        });
    }

    @Override public void run() {
        removeCallbacks(this);
        if (!dialog.isShowing()) return;
        boolean active = TgWsProxy.state() == TgWsProxy.State.LISTENING;
        boolean pending = TgWsProxy.ping() == TgWsProxy.CHECKING;
        long[] history = TgWsProxy.latencyHistory();
        if (pending != testing || active != online || !Arrays.equals(samples, history)) {
            samples = history;
            testing = pending;
            online = active;
            chart.setVisibility(samples.length > 0 ? VISIBLE : GONE);
            chart.invalidate();
            summary.setText(testing ? getString(R.string.TgWsMeasuring) : describe(samples, online));
            setButton(AlertDialog.BUTTON_POSITIVE, active && !pending);
            setButton(AlertDialog.BUTTON_NEUTRAL, samples.length > 0 && !pending);
        }
        postDelayed(this, pending ? 250 : 1500);
    }

    private void setButton(int id, boolean enabled) {
        View button = dialog.getButton(id);
        button.setEnabled(enabled);
        button.setAlpha(enabled ? 1f : .45f);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(this);
        super.onDetachedFromWindow();
    }

    private static String describe(long[] values, boolean active) {
        if (!active) return getString(R.string.TgWsHistoryOff);
        if (values.length == 0) return getString(R.string.TgWsHistoryHint);
        long last = values[values.length - 1];
        int ok = 0;
        double sum = 0;
        for (long value : values) {
            if (value >= 0) {
                ok++;
                sum += value;
            }
        }
        String unit = " " + getString(R.string.TgWsMs);
        return getString(R.string.TgWsLatest) + ": " + (last < 0 ? "—" : last + unit)
                + "\n" + getString(R.string.TgWsMean) + ": " + (ok == 0 ? "—" : Math.round(sum / ok) + unit)
                + "\n" + getString(R.string.TgWsMisses) + ": " + (values.length - ok) + " / " + values.length;
    }

    private final class Chart extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Chart(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            if (samples == null || samples.length == 0) return;
            long max = 1;
            for (long value : samples) max = Math.max(value, max);
            float bottom = getHeight() - dp(16);
            float height = bottom - dp(6);
            float step = getWidth() / (float) Math.max(12, samples.length);
            float half = step * .33f;
            paint.setColor(host.getThemedColor(Theme.key_divider));
            paint.setStrokeWidth(dp(1));
            for (int i = 0; i <= 2; i++) {
                float y = bottom - height * i / 2;
                canvas.drawLine(0, y, getWidth(), y, paint);
            }
            for (int i = 0; i < samples.length; i++) {
                float x = step * (i + .5f);
                long value = samples[i];
                if (value < 0) {
                    paint.setColor(host.getThemedColor(Theme.key_text_RedRegular));
                    canvas.drawCircle(x, bottom - half, half, paint);
                } else {
                    paint.setColor(host.getThemedColor(Theme.key_dialogTextBlue));
                    if (i < samples.length - 1) paint.setAlpha(145);
                    float bar = Math.max(dp(3), height * value / max);
                    canvas.drawRoundRect(x - half, bottom - bar, x + half, bottom, dp(3), dp(3), paint);
                }
            }
        }
    }
}
