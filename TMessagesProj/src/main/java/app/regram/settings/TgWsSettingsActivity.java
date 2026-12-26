package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.Intent;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;
import android.widget.Toast;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.ProxyListActivity;

import java.util.Objects;

import app.regram.proxy.TgWsDiagnostics;
import app.regram.proxy.TgWsDomains;
import app.regram.proxy.TgWsEdits;
import app.regram.proxy.TgWsPolicy;
import app.regram.proxy.TgWsProxy;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

public final class TgWsSettingsActivity extends BaseNekoSettingsActivity {
    private enum Row {
        ENABLE(TYPE_CHECK, R.string.TgWsEnable), CURRENT(TYPE_DETAIL_SETTINGS, R.string.TgWsCurrent),
        PROFILE(TYPE_DETAIL_SETTINGS, R.string.TgWsProfile), DRAFT_INFO(TYPE_INFO_PRIVACY, R.string.TgWsDraftHint),
        CONNECTION_HEADER(TYPE_HEADER, R.string.TgWsConnection), CF_HEADER(TYPE_HEADER, R.string.TgWsCf),
        STORE(TYPE_SETTINGS, R.string.TgWsSaveConfig), CANCEL(TYPE_SETTINGS, R.string.Cancel),
        STATUS(TYPE_INFO_PRIVACY, 0), SECTIONS(TYPE_HEADER, R.string.TgWsSections),
        CONNECTION(TYPE_DETAIL_SETTINGS, R.string.TgWsConnection, R.string.TgWsConnectionHint),
        ROUTES(TYPE_DETAIL_SETTINGS, R.string.TgWsRoutes, R.string.TgWsRoutesHint),
        CF(TYPE_DETAIL_SETTINGS, R.string.TgWsCf, R.string.TgWsCfHint),
        DIAG(TYPE_DETAIL_SETTINGS, R.string.TgWsDiag, R.string.TgWsDiagHint),
        GAP(TYPE_SHADOW, 0), RECONNECT(TYPE_SETTINGS, R.string.TgWsReconnect),
        PROXIES(TYPE_SETTINGS, R.string.TgWsProxies), ABOUT(TYPE_INFO_PRIVACY, R.string.TgWsAbout),
        PORT(TYPE_SETTINGS, R.string.TgWsPort), DC(TYPE_SETTINGS, R.string.TgWsDc),
        POOL(TYPE_SETTINGS, R.string.TgWsPool), CONNECTION_INFO(TYPE_INFO_PRIVACY, R.string.TgWsConnectionInfo),
        WIFI(TYPE_DETAIL_SETTINGS, R.string.TgWsWifi), MOBILE(TYPE_DETAIL_SETTINGS, R.string.TgWsMobile),
        FALLBACK(TYPE_HEADER, R.string.TgWsTcp), WIFI_TCP(TYPE_CHECK, R.string.TgWsWifi),
        MOBILE_TCP(TYPE_CHECK, R.string.TgWsMobile), ROUTE_INFO(TYPE_INFO_PRIVACY, R.string.TgWsExplanation),
        MANUAL(TYPE_DETAIL_SETTINGS, R.string.TgWsManual), REFRESH(TYPE_SETTINGS, R.string.TgWsRefresh),
        CACHE(TYPE_SETTINGS, R.string.TgWsCache), TLS(TYPE_CHECK, R.string.TgWsTls),
        DOMAINS_INFO(TYPE_INFO_PRIVACY, R.string.TgWsDomainsInfo), WORKER_HEADER(TYPE_HEADER, R.string.TgWsWorker),
        WORKER(TYPE_DETAIL_SETTINGS, R.string.TgWsWorkerHost), TRANSPORT(TYPE_SETTINGS, R.string.TgWsTransport),
        WORKER_INFO(TYPE_INFO_PRIVACY, R.string.TgWsWorkerInfo),
        TEST(TYPE_SETTINGS, R.string.TgWsTest), HISTORY(TYPE_SETTINGS, R.string.TgWsHistory), STATS(TYPE_INFO_PRIVACY, 0),
        LOG(TYPE_CHECK, R.string.TgWsLog), VIEW_LOG(TYPE_SETTINGS, R.string.TgWsViewLog),
        EXPORT(TYPE_SETTINGS, R.string.TgWsExport), CLEAR(TYPE_SETTINGS, R.string.TgWsClear),
        LOG_INFO(TYPE_INFO_PRIVACY, R.string.TgWsLogInfo);

        final int type, title, hint;
        Row(int type, int title) { this(type, title, 0); }
        Row(int type, int title, int hint) { this.type = type; this.title = title; this.hint = hint; }
    }

    private enum Page {
        HOME(R.string.TgWsTitle, Row.ENABLE, Row.CURRENT, Row.STATUS, Row.SECTIONS, Row.CONNECTION, Row.ROUTES,
                Row.CF, Row.DIAG, Row.GAP, Row.RECONNECT, Row.PROXIES, Row.ABOUT),
        EDITOR(R.string.TgWsEdit, Row.PROFILE, Row.DRAFT_INFO, Row.WIFI, Row.MOBILE, Row.GAP,
                Row.FALLBACK, Row.WIFI_TCP, Row.MOBILE_TCP, Row.GAP, Row.CONNECTION_HEADER, Row.PORT, Row.DC,
                Row.POOL, Row.GAP, Row.CF_HEADER, Row.MANUAL, Row.TLS, Row.WORKER, Row.TRANSPORT, Row.GAP,
                Row.STORE, Row.CANCEL),
        CONNECTION(R.string.TgWsConnection, Row.PORT, Row.DC, Row.POOL, Row.CONNECTION_INFO),
        ROUTES(R.string.TgWsRoutes, Row.WIFI, Row.MOBILE, Row.GAP, Row.FALLBACK, Row.WIFI_TCP, Row.MOBILE_TCP, Row.ROUTE_INFO),
        CF(R.string.TgWsCf, Row.MANUAL, Row.REFRESH, Row.CACHE, Row.TLS, Row.DOMAINS_INFO, Row.WORKER_HEADER,
                Row.WORKER, Row.TRANSPORT, Row.WORKER_INFO),
        DIAG(R.string.TgWsDiag, Row.TEST, Row.HISTORY, Row.RECONNECT, Row.STATS, Row.LOG, Row.VIEW_LOG, Row.EXPORT, Row.CLEAR, Row.LOG_INFO);
        final int title;
        final Row[] rows;
        Page(int title, Row... rows) { this.title = title; this.rows = rows; }
    }

    private final Page page;
    private final TgWsEdits prefs = new TgWsEdits();
    private final String[] displayed;
    private boolean screenActive, fullRefreshPending;
    private TgWsDiagnostics stats = new TgWsDiagnostics("");

    public TgWsSettingsActivity() { this(Page.HOME); }
    private TgWsSettingsActivity(Page page) {
        this.page = page;
        displayed = new String[page.rows.length];
    }

    @Override protected void updateRows() {
        super.updateRows();
        for (Row row : page.rows) {
            if (row == Row.ENABLE) addRow("tgWsEnabled");
            else addRow();
        }
    }

    @Override protected String getActionBarTitle() { return getString(page.title); }
    @Override protected String getKey() { return "regram_tgws"; }
    @Override public int getSearchGuid() { return 23120; }
    @Override public int getSearchIcon() { return R.drawable.drawer_proxy_on; }
    @Override public String getSearchPrefix() { return "TgWs"; }
    @Override protected BaseListAdapter createAdapter(Context context) { return new ListAdapter(context); }

    @Override public ActionBar createActionBar(Context context) {
        ActionBar bar = super.createActionBar(context);
        if (page == Page.EDITOR) {
            bar.createMenu().addItemWithWidth(1, R.drawable.ic_ab_done, AndroidUtilities.dp(56), getString(R.string.TgWsSaveConfig));
            bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
                @Override public void onItemClick(int id) {
                    if (id == 1) saveConfig();
                    else if (id == -1) finishFragment();
                }
            });
        }
        return bar;
    }

    private boolean listBusy() {
        return listView == null || !listView.isAttachedToWindow() || listView.isComputingLayout()
                || listView.getScrollState() != RecyclerView.SCROLL_STATE_IDLE;
    }

    // Only this task may rebind a row. A transition, drag or layout defers the entire batch.
    private void requestRefresh() {
        if (!screenActive) return;
        AndroidUtilities.cancelRunOnUIThread(ticker);
        AndroidUtilities.runOnUIThread(ticker);
    }

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!screenActive || listAdapter == null) return;
            if (listBusy()) {
                AndroidUtilities.runOnUIThread(this, 100);
                return;
            }
            boolean live = (page == Page.HOME || page == Page.DIAG) && TgWsProxy.state() != TgWsProxy.State.OFF;
            if (live) stats = new TgWsDiagnostics(TgWsProxy.status());
            boolean all = fullRefreshPending;
            fullRefreshPending = false;
            for (int i = 0; i < page.rows.length; i++) {
                Row row = page.rows[i];
                // Section descriptions and labels are static between adapter binds.
                if (row.hint != 0 || row.type == TYPE_HEADER || row.type == TYPE_SHADOW) continue;
                String value = valueOf(row);
                if (!Objects.equals(displayed[i], value)) {
                    displayed[i] = value;
                    if (!all) listAdapter.notifyItemChanged(i);
                }
            }
            if (all) listAdapter.notifyDataSetChanged();
            if (live || page == Page.CF && TgWsDomains.result() == TgWsDomains.Result.BUSY) {
                AndroidUtilities.runOnUIThread(this, 1500);
            }
        }
    };

    @Override public void onResume() {
        super.onResume();
        screenActive = true;
        requestRefresh();
    }

    @Override public void onPause() {
        screenActive = false;
        AndroidUtilities.cancelRunOnUIThread(ticker);
        super.onPause();
    }

    @Override public void onFragmentDestroy() {
        screenActive = false;
        AndroidUtilities.cancelRunOnUIThread(ticker);
        super.onFragmentDestroy();
    }

    private static String routeName(int mode) {
        return TgWsPolicy.order(mode).replace("cf_proxy_ws", "Cloudflare").replace("cf_worker_ws", "Worker")
                .replace("direct_ws", getString(R.string.TgWsDirect)).replace("|", " → ");
    }

    private String statusText() {
        switch (TgWsProxy.state()) {
            case OFF: return getString(R.string.TgWsOff);
            case PAUSED: return getString(R.string.TgWsPaused);
            case STARTING: return getString(R.string.TgWsStarting);
            case FAILED: return getString(R.string.TgWsFailed);
        }
        if (stats.failed) return getString(R.string.TgWsFailed);
        int connection = getConnectionsManager().getConnectionState();
        boolean connected = stats.active > 0 && !stats.backend.equals("—") && (connection == ConnectionsManager.ConnectionStateConnected
                || connection == ConnectionsManager.ConnectionStateUpdating);
        return (connected ? getString(R.string.TgWsConnected) + " · " + stats.backend : getString(R.string.TgWsConnecting))
                + "\n↑ " + AndroidUtilities.formatFileSize(stats.up) + "   ↓ " + AndroidUtilities.formatFileSize(stats.down);
    }

    private String valueOf(Row row) {
        switch (row) {
            case CURRENT:
                String profile = TgWsProxy.profile();
                String network = !ApplicationLoader.isNetworkOnline() ? getString(R.string.TgWsOffline)
                        : getString(TgWsProxy.WIFI.equals(TgWsProxy.network()) ? R.string.TgWsWifi : R.string.TgWsProfileMobile);
                String pinned = profileIndex() == 0 ? "" : getString(R.string.TgWsProfile) + ": " + valueOf(Row.PROFILE) + "\n";
                return network + " · 127.0.0.1:" + TgWsProxy.currentPort() + "\n" + pinned
                        + routeName(prefs.getInt(profile, 0)) + (TgWsPolicy.tcp(TgWsProxy.preferences(), profile) ? " → TCP" : "");
            case PROFILE: return profiles()[profileIndex()];
            case STATUS: return statusText();
            case RECONNECT: return TgWsProxy.state().name();
            case PORT: return String.valueOf(prefs.getInt(TgWsProxy.PORT, TgWsPolicy.DEFAULT_PORT));
            case DC: return getString(prefs.getString(TgWsProxy.DC, "").isEmpty() ? R.string.TgWsDefault : R.string.TgWsCustom);
            case POOL:
                int size = TgWsPolicy.pool(prefs.getInt(TgWsProxy.POOL, 0));
                return size == 0 ? getString(R.string.TgWsNone) : String.valueOf(size);
            case WIFI: case MOBILE: return routeName(prefs.getInt(row == Row.WIFI ? TgWsProxy.WIFI : TgWsProxy.MOBILE, 0));
            case MANUAL:
                String manual = prefs.getString(TgWsProxy.MANUAL, "");
                return manual.isEmpty() ? getString(R.string.TgWsDefault) : manual.replace("\n", ", ");
            case REFRESH:
                switch (TgWsDomains.result()) {
                    case BUSY: return "…";
                    case UPDATED: return getString(R.string.TgWsUpdated);
                    case FAILED: return getString(R.string.TgWsUpdateError);
                    default: return "";
                }
            case CACHE:
                String cached = prefs.getString(TgWsProxy.DOMAINS, "");
                return cached.isEmpty() ? "0" : String.valueOf(cached.split("\\|").length);
            case WORKER: return prefs.getString(TgWsProxy.WORKER, getString(R.string.TgWsNotSet));
            case TRANSPORT: return prefs.getBoolean(TgWsProxy.LEGACY, false) ? "Legacy WebSocket" : "Chunk Relay";
            case TEST:
                long ping = TgWsProxy.ping();
                if (TgWsProxy.state() != TgWsProxy.State.LISTENING) return "—";
                if (ping == TgWsProxy.CHECKING) return "…";
                if (ping == TgWsProxy.NO_TEST) return "";
                return ping < 0 ? getString(R.string.TgWsUpdateError) : ping + " " + getString(R.string.TgWsMs);
            case STATS:
                if (TgWsProxy.state() != TgWsProxy.State.LISTENING) return statusText();
                return statusText() + "\n" + getString(R.string.TgWsSessions) + ": " + stats.active + " / " + stats.total
                        + "\n" + getString(R.string.TgWsLatency) + ": " + stats.connectMs + " " + getString(R.string.TgWsMs)
                        + "\n" + getString(R.string.TgWsRejected) + ": " + stats.rejected;
            default: return row.hint == 0 ? "" : getString(row.hint);
        }
    }

    private boolean available(Row row) {
        switch (row) {
            case TEST: return TgWsProxy.state() == TgWsProxy.State.LISTENING && TgWsProxy.ping() != TgWsProxy.CHECKING;
            case RECONNECT: return TgWsProxy.state() == TgWsProxy.State.LISTENING || TgWsProxy.state() == TgWsProxy.State.FAILED;
            case REFRESH: return TgWsDomains.result() != TgWsDomains.Result.BUSY;
            case CACHE: return !TgWsProxy.preferences().getString(TgWsProxy.DOMAINS, "").isEmpty();
            default: return true;
        }
    }

    private String toggleKey(Row row) {
        switch (row) {
            case ENABLE: return TgWsProxy.ENABLED;
            case WIFI_TCP: return TgWsProxy.WIFI + "_tcp";
            case MOBILE_TCP: return TgWsProxy.MOBILE + "_tcp";
            case LOG: return TgWsProxy.LOG;
            case TLS: return TgWsProxy.TLS;
            default: throw new IllegalArgumentException(row.name());
        }
    }

    private boolean checked(Row row) {
        boolean tcp = row == Row.WIFI_TCP || row == Row.MOBILE_TCP;
        return prefs.getBoolean(toggleKey(row), tcp && prefs.getBoolean(TgWsProxy.TCP, false));
    }

    @Override protected void onItemClick(View view, int position, float x, float y) {
        if (position < 0 || position >= page.rows.length || getParentActivity() == null) return;
        Row row = page.rows[position];
        if (!available(row)) return;
        if (row.type == TYPE_CHECK) {
            boolean value = !checked(row);
            if (row == Row.ENABLE) TgWsProxy.setEnabled(value);
            else if (row == Row.LOG) {
                TgWsProxy.preferences().edit().putBoolean(TgWsProxy.LOG, value).apply();
                TgWsProxy.updateLogging();
            } else {
                change(toggleKey(row), value);
            }
            ((TextCheckCell) view).setChecked(checked(row));
            if (row == Row.ENABLE || row == Row.LOG) requestRefresh();
            return;
        }
        switch (row) {
            case CURRENT: presentFragment(new TgWsSettingsActivity(Page.EDITOR)); return;
            case STORE: saveConfig(); return;
            case CANCEL: finishFragment(); return;
            case CONNECTION: presentFragment(new TgWsSettingsActivity(Page.CONNECTION)); return;
            case ROUTES: presentFragment(new TgWsSettingsActivity(Page.ROUTES)); return;
            case CF: presentFragment(new TgWsSettingsActivity(Page.CF)); return;
            case DIAG: presentFragment(new TgWsSettingsActivity(Page.DIAG)); return;
            case PROXIES: presentFragment(new ProxyListActivity()); return;
            case PORT: case DC: case MANUAL: case WORKER: edit(row); return;
            case PROFILE: case WIFI: case MOBILE: case POOL: case TRANSPORT: choose(row); return;
            case CACHE: showText(row, TgWsProxy.preferences().getString(TgWsProxy.DOMAINS, "").replace('|', '\n')); return;
            case REFRESH: TgWsDomains.update(); break;
            case RECONNECT: TgWsProxy.refresh(true); break;
            case TEST: TgWsProxy.check(getConnectionsManager()); break;
            case HISTORY: TgWsLatencyDialog.show(this); return;
            case VIEW_LOG: showText(row, TgWsDiagnostics.log()); return;
            case CLEAR: TgWsDiagnostics.clear(); toast(R.string.TgWsCleared); return;
            case EXPORT:
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, new TgWsDiagnostics(TgWsProxy.status()).report());
                getParentActivity().startActivity(Intent.createChooser(send, getString(row.title)));
                return;
            default: return;
        }
        requestRefresh();
    }

    private void toast(int message) {
        if (getParentActivity() != null) Toast.makeText(getParentActivity(), getString(message), Toast.LENGTH_LONG).show();
    }

    private void showText(Row row, String text) {
        showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(getString(row.title))
                .setMessage(text.isEmpty() ? getString(R.string.TgWsEmpty) : text).setPositiveButton(getString(R.string.OK), null).create());
    }

    private void change(String key, Object value) {
        prefs.put(key, value);
        if (page != Page.EDITOR && !prefs.commit()) toast(R.string.TgWsWorkerRequired);
        requestRefresh();
    }

    private void saveConfig() {
        if (!prefs.commit()) {
            toast(R.string.TgWsDraftWorker);
            return;
        }
        toast(R.string.TgWsSaved);
        finishFragment();
    }

    private String[] profiles() {
        return new String[]{getString(R.string.TgWsAutomatic), getString(R.string.TgWsWifi), getString(R.string.TgWsProfileMobile)};
    }

    private int profileIndex() {
        String profile = prefs.getString(TgWsProxy.PROFILE, "");
        return TgWsProxy.WIFI.equals(profile) ? 1 : TgWsProxy.MOBILE.equals(profile) ? 2 : 0;
    }

    private void choose(Row row) {
        String key = row == Row.WIFI ? TgWsProxy.WIFI : TgWsProxy.MOBILE;
        String[] options;
        int selected;
        int[] sizes = {0, 4, 6, 8};
        if (row == Row.PROFILE) {
            options = profiles();
            selected = profileIndex();
        } else if (row == Row.POOL) {
            options = new String[]{getString(R.string.TgWsNone), "4", "6", "8"};
            selected = 0;
            for (int i = 1; i < sizes.length; i++) if (sizes[i] == prefs.getInt(TgWsProxy.POOL, 0)) selected = i;
        } else if (row == Row.TRANSPORT) {
            options = new String[]{"Chunk Relay", "Legacy WebSocket"};
            selected = prefs.getBoolean(TgWsProxy.LEGACY, false) ? 1 : 0;
        } else {
            options = new String[TgWsPolicy.modeCount()];
            for (int i = 0; i < options.length; i++) options[i] = routeName(i);
            selected = TgWsPolicy.mode(prefs.getInt(key, 0));
        }
        showDialog(AlertsCreator.createSingleChoiceDialog(getParentActivity(), options, getString(row.title), selected, (dialog, which) -> {
            if (!screenActive) return;
            if (row == Row.PROFILE) change(TgWsProxy.PROFILE, which == 1 ? TgWsProxy.WIFI : which == 2 ? TgWsProxy.MOBILE : null);
            else if (row == Row.POOL) change(TgWsProxy.POOL, sizes[which]);
            else if (row == Row.TRANSPORT) change(TgWsProxy.LEGACY, which == 1);
            else if (page != Page.EDITOR && TgWsPolicy.usesWorker(which) && TgWsPolicy.hostname(prefs.getString(TgWsProxy.WORKER, "")).isEmpty()) {
                toast(R.string.TgWsWorkerRequired);
            } else change(key, which);
        }));
    }

    private void edit(Row row) {
        String key = row == Row.PORT ? TgWsProxy.PORT : row == Row.DC ? TgWsProxy.DC : row == Row.WORKER ? TgWsProxy.WORKER : TgWsProxy.MANUAL;
        boolean multiple = row == Row.DC || row == Row.MANUAL;
        EditTextBoldCursor field = new EditTextBoldCursor(getParentActivity());
        field.setTextSize(16);
        field.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        field.setSingleLine(!multiple);
        field.setMaxLines(multiple ? 7 : 1);
        field.setInputType(row == Row.PORT ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | (multiple ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16384)});
        field.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(8));
        field.setText(row == Row.PORT ? valueOf(row) : prefs.getString(key, row == Row.DC ? TgWsPolicy.DEFAULT_DC : ""));
        field.setHint(row == Row.PORT ? String.valueOf(TgWsPolicy.DEFAULT_PORT) : row == Row.WORKER
                ? "example.workers.dev" : row == Row.DC ? "2:149.154.167.51" : "example.org");
        AlertDialog dialog = new AlertDialog.Builder(getParentActivity()).setTitle(getString(row.title)).setView(field)
                .setNegativeButton(getString(R.string.Cancel), null).setPositiveButton(getString(page == Page.EDITOR ? R.string.OK : R.string.Save), null)
                .setNeutralButton(getString(R.string.Reset), (d, w) -> save(row, key, "")).create();
        dialog.setOnShowListener(d -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (save(row, key, field.getText().toString().trim())) dialog.dismiss();
            });
            field.requestFocus();
            AndroidUtilities.showKeyboard(field);
        });
        showDialog(dialog);
    }

    private boolean save(Row row, String key, String input) {
        if (!screenActive) return false;
        if (input.isEmpty()) {
            if (page != Page.EDITOR && row == Row.WORKER && (TgWsPolicy.usesWorker(prefs.getInt(TgWsProxy.WIFI, 0))
                    || TgWsPolicy.usesWorker(prefs.getInt(TgWsProxy.MOBILE, 0)))) {
                toast(R.string.TgWsWorkerInUse);
                return false;
            }
            change(key, null);
        } else if (row == Row.PORT) {
            int port = input.matches("[0-9]{1,5}") ? Integer.parseInt(input) : 0;
            if (!TgWsPolicy.validPort(port)) { toast(R.string.TgWsInvalidPort); return false; }
            change(key, port);
        } else {
            String result = row == Row.DC ? TgWsPolicy.dcAddresses(input) : row == Row.WORKER
                    ? TgWsPolicy.hostname(input) : TgWsPolicy.manualDomains(input).replace('|', '\n');
            if (result.isEmpty()) { toast(row == Row.DC ? R.string.TgWsInvalidDc : R.string.TgWsInvalidHost); return false; }
            change(key, result);
        }
        return true;
    }

    private final class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) { super(context); }
        @Override public void notifyDataSetChanged() {
            if (!screenActive || listBusy()) {
                fullRefreshPending = true;
                requestRefresh();
                return;
            }
            super.notifyDataSetChanged();
        }
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int pos = holder.getAdapterPosition();
            return pos >= 0 && pos < page.rows.length && available(page.rows[pos]) && super.isEnabled(holder);
        }
        @Override public int getItemViewType(int pos) { return page.rows[pos].type; }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int pos, boolean partial) {
            Row row = page.rows[pos];
            String title = row.title == 0 ? "" : getString(row.title);
            String value = displayed[pos] = valueOf(row);
            boolean divider = pos + 1 < page.rows.length && page.rows[pos + 1].type != TYPE_INFO_PRIVACY
                    && page.rows[pos + 1].type != TYPE_SHADOW;
            switch (row.type) {
                case TYPE_HEADER: ((HeaderCell) holder.itemView).setText(title); break;
                case TYPE_INFO_PRIVACY: ((TextInfoPrivacyCell) holder.itemView).setText(title.isEmpty() ? value : title); break;
                case TYPE_CHECK: ((TextCheckCell) holder.itemView).setTextAndCheck(title, checked(row), divider); break;
                case TYPE_DETAIL_SETTINGS:
                    TextDetailSettingsCell detail = (TextDetailSettingsCell) holder.itemView;
                    if (row == Row.CURRENT) {
                        detail.setTextAndValueAndIcon(title, value, R.drawable.msg_edit, divider);
                    } else {
                        detail.getTextView().setPadding(0, 0, 0, 0);
                        detail.setMultilineDetail(true);
                        detail.setTextAndValue(title, value, divider);
                    }
                    break;
                case TYPE_SETTINGS:
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    cell.setEnabled(available(row));
                    if (value.isEmpty() || row == Row.RECONNECT) cell.setText(title, divider);
                    else cell.setTextAndValue(title, value, divider);
                    break;
            }
        }
    }
}
