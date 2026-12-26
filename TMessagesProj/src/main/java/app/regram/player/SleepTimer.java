package app.regram.player;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.os.SystemClock;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;

/** One main-thread timer for the shared player. Never retain a sheet, activity or message. */
public final class SleepTimer {
    private static final int[] MINUTES = { 5, 15, 30, 45, 60, 90, 120 };
    private static int owner = -1;
    private static long user, deadline;
    private static final Runnable END = SleepTimer::expire;

    private SleepTimer() {}

    private static boolean owns(int account) {
        return owner == account && user != 0 && user == UserConfig.getInstance(account).getClientUserId();
    }

    private static boolean music(MessageObject track, int account) {
        return track != null && track.currentAccount == account && track.isMusic() && !track.isVoice() && !track.isRoundVideo();
    }

    private static void expire() {
        MediaController player = MediaController.getInstance();
        MessageObject track = player.getPlayingMessageObject();
        boolean pause = owner >= 0 && owns(owner) && music(track, owner) && !player.isMessagePaused();
        cancel();
        if (pause) player.pauseMessage(track);
    }

    private static void cancel() {
        AndroidUtilities.cancelRunOnUIThread(END);
        deadline = user = 0;
        owner = -1;
    }

    private static void schedule(int account, int minutes) {
        cancel();
        if (minutes <= 0) return;
        user = UserConfig.getInstance(account).getClientUserId();
        owner = account;
        deadline = SystemClock.elapsedRealtime() + minutes * 60_000L;
        AndroidUtilities.runOnUIThread(END, minutes * 60_000L);
    }

    public static String label(int account) {
        String title = getString(R.string.RegramSleepTimer);
        if (!owns(account)) return title;
        long left = Math.max(1, deadline - SystemClock.elapsedRealtime());
        return title + " · " + LocaleController.formatPluralString("Minutes", (int) ((left + 59_999) / 60_000));
    }

    public static void show(Activity activity, int account) {
        if (activity == null || activity.isFinishing()) return;
        String[] choices = new String[MINUTES.length + (owns(account) ? 1 : 0)];
        for (int i = 0; i < MINUTES.length; i++) choices[i] = LocaleController.formatPluralString("Minutes", MINUTES[i]);
        if (choices.length > MINUTES.length) choices[MINUTES.length] = getString(R.string.RegramTimerOff);
        long id = UserConfig.getInstance(account).getClientUserId();
        new AlertDialog.Builder(activity).setTitle(label(account)).setItems(choices, (dialog, index) -> {
            if (id == 0 || id != UserConfig.getInstance(account).getClientUserId()) return;
            if (index == MINUTES.length && !owns(account)) return;
            schedule(account, index == MINUTES.length ? 0 : MINUTES[index]);
            android.widget.Toast.makeText(activity, index == MINUTES.length ? choices[index] : label(account),
                    android.widget.Toast.LENGTH_SHORT).show();
        }).setNegativeButton(getString(R.string.Cancel), null).show();
    }
}
