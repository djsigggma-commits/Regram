package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.RecyclerListView;

import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/** Root re:gram settings: brand/search, personalization, then extra capabilities. */
public class OpenExteraSettingsActivity extends BaseNekoSettingsActivity {
    private static final int MENU_CLOUD = 1;
    private static final int MENU_SHORTCUTS = 2;
    private static final int TYPE_ABOUT = 100;
    private static final int TYPE_SECTION_HEADER = 101;

    private int aboutRow;
    private int categoriesHeaderRow;
    private int generalRow;
    private int appearanceRow;
    private int chatsRow;
    private int featuresHeaderRow;
    private int regramFeaturesRow;
    private int privacyRow;
    private int aiRow;
    private int pluginsRow;
    private int otherRow;
    private int categoriesDividerRow;

    @Override
    protected void updateRows() {
        super.updateRows();
        aboutRow = addRow("about");
        categoriesHeaderRow = addRow("categoriesHeader");
        generalRow = addRow("general");
        appearanceRow = addRow("appearance");
        chatsRow = addRow("chats");
        featuresHeaderRow = addRow("featuresHeader");
        regramFeaturesRow = addRow("regramFeatures", "RegramFeatures");
        privacyRow = addRow("privacy");
        aiRow = addRow("ai");
        pluginsRow = addRow("plugins");
        otherRow = addRow("other");
        categoriesDividerRow = addRow();
    }

    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        getMessagesController().getContentSettings(null);
        // Use the normal inset-aware toolbar: content never scrolls beneath transparent controls.
        updateSectionStyle();
        actionBar.createMenu().addItem(MENU_SHORTCUTS, R.drawable.msg_fave, getResourceProvider())
                .setContentDescription(getString(R.string.RegramShortcuts));
        actionBar.createMenu().addItem(MENU_CLOUD, R.drawable.cloud_sync, getResourceProvider())
                .setContentDescription(getString(R.string.RegramSettingsCloud));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_SHORTCUTS) {
                    presentFragment(new ShortcutsActivity());
                } else if (id == MENU_CLOUD) {
                    presentFragment(new OpenExteraCloudActivity());
                }
            }
        });
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        // Appearance can change the section radius while this fragment stays on the back stack.
        updateSectionStyle();
    }

    private void updateSectionStyle() {
        if (listView != null) {
            listView.setSections(AndroidUtilities.dp(16),
                    AndroidUtilities.dp(app.regram.appearance.AppearanceConfig.sectionRadius()), false);
        }
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.RegramSettingsTitle);
    }

    @Override
    public int getSearchGuid() {
        return 24000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_settings_old;
    }

    @Override
    public String getSearchPrefix() {
        return "OpenExtera";
    }

    @Override
    protected String getKey() {
        return "exteraless";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == generalRow) {
            presentFragment(new OpenExteraGeneralActivity());
        } else if (position == appearanceRow) {
            presentFragment(new OpenExteraAppearanceActivity());
        } else if (position == regramFeaturesRow) {
            presentFragment(new RegramFeaturesActivity());
        } else if (position == chatsRow) {
            presentFragment(new OpenExteraChatsActivity());
        } else if (position == privacyRow) {
            presentFragment(new OpenExteraAyuMomentsActivity());
        } else if (position == aiRow) {
            presentFragment(new OpenExteraAiHubActivity());
        } else if (position == pluginsRow) {
            presentFragment(new app.regram.plugins.ui.PluginsActivity());
        } else if (position == otherRow) {
            presentFragment(new OpenExteraOtherActivity());
        }
    }

    private class ListAdapter extends BaseListAdapter {
        ListAdapter(Context context) {
            super(context);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View view;
            if (viewType == TYPE_ABOUT) {
                AboutHeaderCell header = new AboutHeaderCell(mContext, getResourceProvider());
                header.setOnLogoClickListener(v -> showDialog(new app.regram.updater.UpdaterSheet(OpenExteraSettingsActivity.this)));
                header.setOnSearchClickListener(v -> showSettingsSearchDialog());
                header.setTag(RecyclerListView.TAG_NOT_SECTION);
                view = header;
            } else if (viewType == TYPE_SECTION_HEADER) {
                TextView header = new TextView(mContext);
                header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                header.setTypeface(AndroidUtilities.bold());
                header.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
                header.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(20),
                        AndroidUtilities.dp(24), AndroidUtilities.dp(10));
                header.setTag(RecyclerListView.TAG_NOT_SECTION);
                ViewCompat.setAccessibilityHeading(header, true);
                view = header;
            } else if (viewType == TYPE_TEXT) {
                view = new SettingsCategoryCell(mContext, getResourceProvider());
            } else {
                return super.onCreateViewHolder(parent, viewType);
            }
            view.setLayoutParams(new RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
            return new RecyclerListView.Holder(view);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            if (holder.getItemViewType() == TYPE_ABOUT) {
                ((AboutHeaderCell) holder.itemView).updateColors();
            } else if (holder.getItemViewType() == TYPE_SECTION_HEADER) {
                TextView header = (TextView) holder.itemView;
                header.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
                header.setText(getString(position == categoriesHeaderRow
                        ? R.string.RegramSettingsPersonalization : R.string.RegramSettingsCapabilities));
            } else if (holder.getItemViewType() == TYPE_TEXT) {
                SettingsCategoryCell cell = (SettingsCategoryCell) holder.itemView;
                if (position == generalRow) {
                    cell.setCategory(getString(R.string.OpenExteraGeneral), getString(R.string.RegramSettingsGeneralHint),
                            R.drawable.msg_settings_old, 0xFF518BE0, true);
                } else if (position == appearanceRow) {
                    cell.setCategory(getString(R.string.OpenExteraAppearance), getString(R.string.RegramSettingsAppearanceHint),
                            R.drawable.msg_theme, 0xFF9A72D6, true);
                } else if (position == chatsRow) {
                    cell.setCategory(getString(R.string.OpenExteraChats), getString(R.string.RegramSettingsChatsHint),
                            R.drawable.msg_discussion, 0xFF319C80, false);
                } else if (position == regramFeaturesRow) {
                    cell.setCategory(getString(R.string.RegramFeatures), getString(R.string.RegramSettingsFeaturesHint),
                            R.drawable.regram_settings_features, 0xFFE29A42, true);
                } else if (position == privacyRow) {
                    cell.setCategory(getString(R.string.OpenExteraPrivacy), getString(R.string.OEGeneralHidePhone),
                            R.drawable.ayu_ghost, 0xFF39A795, true);
                } else if (position == aiRow) {
                    cell.setCategory(getString(R.string.OpenExteraAiAndTranslate), getString(R.string.TranslatorSettings),
                            R.drawable.ai_chat, 0xFF8668D3, true);
                } else if (position == pluginsRow) {
                    cell.setCategory(getString(R.string.OpenExteraPlugins), getString(R.string.RegramSettingsPluginsHint),
                            R.drawable.msg_plugins, 0xFF6385D6, true);
                } else if (position == otherRow) {
                    cell.setCategory(getString(R.string.OpenExteraOther), getString(R.string.RegramSettingsOtherHint),
                            R.drawable.msg_fave, 0xFFD57090, false);
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_TEXT;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == aboutRow) {
                return TYPE_ABOUT;
            } else if (position == categoriesHeaderRow || position == featuresHeaderRow) {
                return TYPE_SECTION_HEADER;
            } else if (position == categoriesDividerRow) {
                return TYPE_SHADOW;
            }
            return TYPE_TEXT;
        }
    }
}
