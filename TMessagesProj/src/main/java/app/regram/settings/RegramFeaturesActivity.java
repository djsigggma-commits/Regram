package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.Components.RecyclerListView;

import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/** Navigation only: feature preferences and shareable row keys belong to the destination screens. */
public final class RegramFeaturesActivity extends BaseNekoSettingsActivity {
    private static final int SEARCH = 1;
    private static final int APPEARANCE = 0xFF9861CD, CONNECTION = 0xFF3986D4,
            CAMERA = 0xFFDB7643, TOOLS = 0xFF239B85;
    private int appearanceHeader, connectionHeader, cameraHeader, toolsHeader;
    private int appearanceEnd, connectionEnd, cameraEnd, toolsEnd;
    private int nativeVisualRow, quickThemeRow, bluetoothCallsRow, dualCameraRow, roundVideoZoomRow;
    private int bypassRow, termuxRow, documentViewerRow, spenRow, creditsRow, fontsRow;

    @Override protected void updateRows() {
        super.updateRows();
        appearanceHeader = addRow();
        nativeVisualRow = addRow("nativeVisual", "OEAppearanceNativeVisual");
        quickThemeRow = addRow("quickTheme", "RegramQuickTheme");
        fontsRow = addRow("regram_fonts", "RegramFontsTitle");
        appearanceEnd = addRow();

        connectionHeader = addRow();
        bypassRow = addRow("tgWsProxy", "TgWsTitle");
        bluetoothCallsRow = addRow("RegramHdBluetoothCalls", "RegramHdBluetoothCallsTitle");
        connectionEnd = addRow();

        cameraHeader = addRow();
        dualCameraRow = addRow("rounddual_available", "RegramDualCameraTitle");
        roundVideoZoomRow = addRow("zoomSlider", "RegramRoundVideoZoomTitle");
        cameraEnd = addRow();

        toolsHeader = addRow();
        documentViewerRow = addRow("regramDocumentViewer", "RegramDocTitle");
        spenRow = addRow("regramSPen", "RegramSPenTitle");
        termuxRow = addRow("regramTermuxBridge", "RegramTermuxTitle");
        toolsEnd = addRow();
        creditsRow = addRow("regramCreatorsAndSources");
    }

    @Override public ActionBar createActionBar(Context context) {
        ActionBar bar = super.createActionBar(context);
        bar.createMenu().addItem(SEARCH, R.drawable.ic_ab_search_solar).setContentDescription(getString(R.string.Search));
        bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == SEARCH) showSettingsSearchDialog();
                else if (id == -1) finishFragment();
            }
        });
        return bar;
    }

    @Override protected String getActionBarTitle() { return getString(R.string.RegramFeatures); }
    @Override protected String getKey() { return "regram_features"; }
    @Override public int getSearchGuid() { return 23060; }
    @Override public int getSearchIcon() { return R.drawable.msg_theme; }
    @Override public String getSearchPrefix() { return "RegramFeatures"; }
    @Override protected BaseListAdapter createAdapter(Context context) { return new ListAdapter(context); }

    @Override protected void onItemClick(View view, int position, float x, float y) {
        if (position == nativeVisualRow) {
            presentFragment(new NativeVisualSettingsActivity());
        } else if (position == quickThemeRow) {
            presentFragment(new QuickThemeActivity());
        } else if (position == fontsRow) {
            presentFragment(new FontsSettingsActivity());
        } else if (position == bypassRow) {
            presentFragment(new TgWsSettingsActivity());
        } else if (position == bluetoothCallsRow) {
            presentFragment(new BluetoothCallAudioSettingsActivity());
        } else if (position == dualCameraRow) {
            presentFragment(new DualCameraSettingsActivity());
        } else if (position == roundVideoZoomRow) {
            presentFragment(new RoundVideoZoomSettingsActivity());
        } else if (position == documentViewerRow) {
            presentFragment(new NativeDocumentSettingsActivity());
        } else if (position == spenRow) {
            presentFragment(new NativeSPenSettingsActivity());
        } else if (position == termuxRow) {
            presentFragment(new TermuxBridgeActivity());
        } else if (position == creditsRow) {
            presentFragment(new app.regram.ui.RegramCreditsActivity());
        }
    }

    private final class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) { super(context); }

        @Override public int getItemViewType(int position) {
            if (position == appearanceHeader || position == connectionHeader || position == cameraHeader || position == toolsHeader) return TYPE_HEADER;
            if (position == appearanceEnd || position == connectionEnd || position == cameraEnd || position == toolsEnd) return TYPE_SHADOW;
            return TYPE_TEXT;
        }

        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            if (type != TYPE_TEXT) return super.onCreateViewHolder(parent, type);
            SettingsCategoryCell cell = new SettingsCategoryCell(mContext, getResourceProvider(), true);
            cell.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(cell);
        }

        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (holder.getItemViewType() == TYPE_SHADOW) return;
            if (holder.getItemViewType() == TYPE_HEADER) {
                ViewCompat.setAccessibilityHeading(holder.itemView, true);
                ((HeaderCell) holder.itemView).setText(getString(position == appearanceHeader ? R.string.RegramFeaturesAppearance
                        : position == connectionHeader ? R.string.RegramFeaturesConnection
                        : position == cameraHeader ? R.string.RegramFeaturesCamera : R.string.RegramFeaturesTools));
                return;
            }
            SettingsCategoryCell cell = (SettingsCategoryCell) holder.itemView;
            if (position == nativeVisualRow) {
                cell.setCategory(getString(R.string.OEAppearanceNativeVisual), getString(R.string.RegramFeaturesVisualHint), R.drawable.msg_theme, APPEARANCE, true);
            } else if (position == quickThemeRow) {
                cell.setCategory(getString(R.string.RegramQuickTheme), getString(R.string.RegramFeaturesThemeHint), R.drawable.msg_colors, APPEARANCE, true);
            } else if (position == fontsRow) {
                cell.setCategory(getString(R.string.RegramFontsTitle), getString(R.string.RegramFeaturesFontsHint), R.drawable.msg_text_outlined, APPEARANCE, false);
            } else if (position == bypassRow) {
                cell.setCategory(getString(R.string.TgWsTitle), getString(R.string.RegramFeaturesBypassHint), R.drawable.drawer_proxy_on, CONNECTION, true);
            } else if (position == bluetoothCallsRow) {
                cell.setCategory(getString(R.string.RegramHdBluetoothCallsTitle), getString(R.string.RegramFeaturesAudioHint), R.drawable.msg_call_bluetooth, CONNECTION, false);
            } else if (position == dualCameraRow) {
                cell.setCategory(getString(R.string.RegramDualCameraTitle), getString(R.string.RegramFeaturesDualHint), R.drawable.msg_camera, CAMERA, true);
            } else if (position == roundVideoZoomRow) {
                cell.setCategory(getString(R.string.RegramRoundVideoZoomTitle), getString(R.string.RegramFeaturesZoomHint), R.drawable.msg_zoomin, CAMERA, false);
            } else if (position == documentViewerRow) {
                cell.setCategory(getString(R.string.RegramDocTitle), getString(R.string.RegramFeaturesDocHint), R.drawable.msg_sendfile, TOOLS, true);
            } else if (position == spenRow) {
                cell.setCategory(getString(R.string.RegramSPenTitle), getString(R.string.RegramFeaturesPenHint), R.drawable.msg_edit, TOOLS, true);
            } else if (position == termuxRow) {
                cell.setCategory(getString(R.string.RegramTermuxTitle), getString(R.string.RegramFeaturesTermuxHint), R.drawable.iv_code, TOOLS, false);
            } else if (position == creditsRow) {
                cell.setCategory(getString(R.string.RegramCreatorsAndSources), getString(R.string.RegramFeaturesCreditsHint), R.drawable.msg_groups, 0xFF74859A, false);
            }
        }
    }
}
