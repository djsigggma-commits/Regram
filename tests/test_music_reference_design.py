"""Reference-screen structure plus executable row, geometry, dialog and carousel policies.

Not screenshot/rasterization tests: Android hardware and the user's theme/font are not emulated.
"""
from pathlib import Path
import re

from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/regram/music'


def code(name):
    return (JAVA / f'{name}.java').read_text()


def test_reference_home_is_scrollable_large_title_with_no_duplicate_toolbar():
    screen = code('MusicActivity')
    create = method(screen, 'public View createView(Context context)')
    assert 'actionBar.setAddToContainer(section != HOME)' in create
    assert 'actionBar.setVisibility(section == HOME ? View.GONE : View.VISIBLE)' in create
    assert 'MusicLayout.TITLE_SP' in screen
    assert 'getString(R.string.RegramMusicNewPlaylist)' in screen
    assert 'GradientDrawable.Orientation.LEFT_RIGHT' in screen
    assert 'musicTheme.colors.primary' in screen and 'musicTheme.colors.onPrimary' in screen
    assert 'MusicLayout.topRadius(first)' in screen and 'MusicLayout.bottomRadius(last)' in screen
    assert 'bottomInset + tabs + miniPlayerPadding' in screen
    assert 'topInset + dp(16)' in screen and 'statusProtection' in screen
    assert 'MusicLayout.TRACK_COVER' in screen
    assert 'track.message.getDuration()' in screen
    assert 'row.type == HOME_TITLE' in screen  # Header colors also refresh on theme changes.
    assert 'getResources().getConfiguration().fontScale' in screen
    assert 'getBaseSimpleGlass().setViews(root, list, null, musicTheme)' in create
    # Keep ordinary View click/long-click handling; RecyclerListView otherwise synthesizes item touches.
    assert 'boolean allowSelectChildAtPosition(float x, float y) { return false; }' in create
    assert 'getBaseSimpleGlass().getGlassSource()' in screen
    assert 'getBaseSimpleGlass().getFrostedGlassSource()' in screen
    assert 'glassEngine.invalidateScroll()' in screen


def test_actual_home_rows_collections_refresh_and_group_boundaries(tmp_path):
    source = code('MusicActivity')
    constants = '\n'.join(re.findall(r'private static final int [^;]+;', source))
    methods = '\n'.join(method(source, signature) for signature in (
        'private void header(', 'private void carousel(', 'private void buildRows()', 'private static final class Row',
    ))
    resources = sorted(set(re.findall(r'R\.string\.(\w+)', methods)))
    fields = '\n'.join(f'static final int {name}={i};' for i, name in enumerate(resources))
    snapshot = method(code('MusicLibrary'), 'public static final class Snapshot')
    compile_run(tmp_path, {'RowsTest.java': '''import java.util.*;
class MusicLibrary {
 static class Track {long id,playedAt;boolean liked;Object message;boolean offline(){return id==2;}Track(long id){this.id=id;playedAt=id;liked=(id%2)==0;}}
 static class Playlist {long id;String name="P";ArrayList<Track> tracks=new ArrayList<>();}
 __SNAPSHOT__
 Snapshot snapshot=new Snapshot();boolean loading,endReached,loadError,lastRefresh;int recommendations;
 Snapshot state(){return snapshot;}ArrayList<Track> recommendations(boolean refresh){recommendations++;return snapshot.recent();}
 void loadMore(boolean refresh){lastRefresh=refresh;}
}
class MusicOnline {static boolean isExternal(Object message){return false;}}
class R {static class string {__RESOURCES__}}
public class RowsTest {
 __CONSTANTS__
 int section=HOME;long playlistId=1;MusicLibrary library=new MusicLibrary();
 int[] MIX_NAMES={1,2,3,4}; Object musicTheme,shown; Object getParentActivity(){return this;}
 void showDialog(Object dialog){shown=dialog;}
 static class AlertDialog {static class Builder {
  Builder(Object context,Object theme){} Builder setTitle(String title){return this;}
  Builder setItems(String[] labels,java.util.function.BiConsumer<Object,Integer> listener){assert labels.length==4;return this;}
  Object create(){return this;}
 }}
 static class Adapter {int changes;void notifyDataSetChanged(){changes++;}}
 static class Bar {void setTitle(String title){}}
 static class Glass {void invalidate(){}}Glass glassEngine=new Glass();
 Adapter adapter=new Adapter();Bar actionBar=new Bar();ArrayList<Row> rows=new ArrayList<>();
 ArrayList<MusicLibrary.Track> visibleTracks=new ArrayList<>(),recommendations;
 String getString(int id){return Integer.toString(id);}String title(){return "Music";}
 void openSearch(){}void open(int section,long id){}void promptPlaylist(Object playlist,Object track){}
 __METHODS__
 public static void main(String[] args){
  RowsTest t=new RowsTest();t.buildRows();assert t.rows.get(0).type==HOME_TITLE;
  assert t.rows.get(1).type==SEARCH && t.rows.get(2).type==FAVORITES;
  for(int i=1;i<=40;i++)t.library.snapshot.tracks.add(new MusicLibrary.Track(i));
  t.recommendations=null;t.buildRows();int[] expected={HOME_TITLE,SEARCH,FAVORITES,HEADER,CAROUSEL,HEADER,PLAYLISTS,HEADER,CAROUSEL,HEADER};
  for(int i=0;i<expected.length;i++)assert t.rows.get(i).type==expected[i] : i;
  assert t.rows.get(4).tracks.size()==12 && t.rows.get(4).carouselKey==RECENT;
  assert t.rows.get(5).actionLabel.equals(t.getString(R.string.RegramMixes));
  t.rows.get(5).action.run(); assert t.shown!=null; // Opens smart mixes, not a duplicate create dialog.
  assert t.rows.get(8).carouselKey==HOME;
  assert t.rows.get(10).first && !t.rows.get(10).last;
  assert t.rows.get(49).last && !t.rows.get(49).first;
  assert t.rows.size()==51; // No extra recommendation explanation between carousel and chat songs.
  int refreshes=t.library.recommendations;t.rows.get(7).action.run();
  assert t.library.recommendations==refreshes+1;
  t.library.endReached=true;t.buildRows();t.rows.get(t.rows.size()-1).action.run();assert t.library.lastRefresh;
  t.section=MIX;t.playlistId=0;t.buildRows();assert t.visibleTracks.size()==1 && t.visibleTracks.get(0).id==2;
  t.section=LIKED;t.playlistId=1;t.buildRows();assert t.visibleTracks.size()==20 && t.rows.get(0).first;
  t.section=RECENT;t.buildRows();assert t.visibleTracks.size()==40 && t.visibleTracks.get(0).id==40;
  MusicLibrary.Playlist p=new MusicLibrary.Playlist();p.id=1;p.tracks.add(t.library.snapshot.tracks.get(0));
  t.library.snapshot.playlists.add(p);t.section=PLAYLIST;t.buildRows();
  assert t.rows.size()==1 && t.rows.get(0).first && t.rows.get(0).last;
  t.library.snapshot.playlists.clear();t.buildRows();assert t.visibleTracks.isEmpty();
  t.section=HOME;t.library.loading=true;t.buildRows();assert t.rows.get(t.rows.size()-1).type==TEXT;
 }
}'''.replace('__SNAPSHOT__', snapshot).replace('__RESOURCES__', fields)
         .replace('__CONSTANTS__', constants).replace('__METHODS__', methods)}, 'RowsTest')


def test_responsive_geometry_and_playlist_name_validation(tmp_path):
    compile_run(tmp_path, {
        'app/regram/music/MusicLayout.java': code('MusicLayout'),
        'app/regram/music/GeometryTest.java': '''package app.regram.music;
public class GeometryTest {public static void main(String[] args){
 assert MusicLayout.TITLE_SP==32 && MusicLayout.SEARCH_HEIGHT==56;
 for(int width:new int[]{240,320,360,411,480,600,1200}){
  int cover=MusicLayout.coverSize(width);assert cover>=112&&cover<=160;
 }
 assert MusicLayout.coverSize(360)==115 && MusicLayout.coverSize(411)==133;
 for(boolean first:new boolean[]{false,true})for(boolean last:new boolean[]{false,true}){
  assert MusicLayout.topRadius(first)==(first?24:6);
  assert MusicLayout.bottomRadius(last)==(last?24:6);
 }
 for(CharSequence invalid:new CharSequence[]{null,"","  ","\\n\\t","a".repeat(101)})
  assert MusicLayout.cleanPlaylistName(invalid)==null;
 assert MusicLayout.cleanPlaylistName(new StringBuilder("  Mix  ")).equals("Mix");
 assert MusicLayout.cleanPlaylistName("a".repeat(100)).length()==100;
}}''',
    }, 'app.regram.music.GeometryTest')
    library = code('MusicLibrary')
    assert 'MusicLayout.cleanPlaylistName(name)' in method(library, 'private static String cleanName(')


def test_shared_playlist_dialog_validates_once_for_button_and_ime_and_cleans_keyboard(tmp_path):
    source = code('MusicPlaylistDialog')
    submit = method(source, 'private void submit()')
    update = method(source, 'private void updateSave()')
    compile_run(tmp_path, {
        'app/regram/music/MusicLayout.java': code('MusicLayout'),
        'app/regram/music/DialogTest.java': '''package app.regram.music;import java.util.function.Consumer;
public class DialogTest {
 static class Input {String text="";CharSequence getText(){return text;}}
 static class Button {boolean enabled;float alpha;void setEnabled(boolean b){enabled=b;}void setAlpha(float a){alpha=a;}}
 Input input=new Input();Button save=new Button();boolean submitted;int saves,dismisses;
 Consumer<String> onSave=name->{assert name.equals("Mix");saves++;};void dismiss(){dismisses++;}
 __SUBMIT__
 __UPDATE__
 public static void main(String[] args){
  DialogTest d=new DialogTest();d.updateSave();assert !d.save.enabled;d.submit();assert d.saves==0;
  d.input.text="   ";d.updateSave();assert !d.save.enabled;d.submit();assert d.dismisses==0;
  d.input.text=" Mix ";d.updateSave();assert d.save.enabled&&d.save.alpha==1f;
  d.submit();d.submit();assert d.saves==1 && d.dismisses==1;
 }
}'''.replace('__SUBMIT__', submit).replace('__UPDATE__', update),
    }, 'app.regram.music.DialogTest')
    assert 'EditorInfo.IME_ACTION_DONE' in source
    assert 'SOFT_INPUT_ADJUST_RESIZE' in source and 'setCornerRadius(dp(32))' in source
    assert 'cancelRunOnUIThread(focusInput)' in source and 'hideKeyboard(input)' in source
    assert 'new MusicPlaylistDialog(' in code('MusicActivity')
    assert 'new MusicPlaylistDialog(' in code('MusicSearchActivity')


def test_recycled_carousel_preserves_independent_recent_playlist_and_recommendation_offsets(tmp_path):
    source = code('MusicActivity')
    carousel = method(source, 'private final class Carousel extends RecyclerView')
    save = method(carousel, 'void savePosition()')
    bind = method(carousel, 'void bind(Row row)')
    compile_run(tmp_path, {'CarouselTest.java': '''import java.util.*;
public class CarouselTest {
 static final int PLAYLISTS=6,PLAYLIST=3;
 interface Parcelable {}
 static class Position implements Parcelable {int value;Position(int v){value=v;}}
 static class Manager {int position;Parcelable onSaveInstanceState(){return new Position(position);}
  void onRestoreInstanceState(Parcelable p){position=((Position)p).value;}void scrollToPositionWithOffset(int p,int offset){position=p;}}
 static class Row {int type,carouselKey;Row(int type,int key){this.type=type;carouselKey=key;}}
 static class Snapshot {ArrayList<String> playlists=new ArrayList<>();}
 static class Library {Snapshot s=new Snapshot();Snapshot state(){return s;}}
 static class Tiles {int updates;void notifyDataSetChanged(){updates++;}}
 static class StateMap extends HashMap<Integer,Parcelable> {void put(int key,Parcelable value){super.put(key,value);}}
 Manager manager=new Manager();Tiles tiles=new Tiles();Row boundRow;int key=-1;
 Library library=new Library();ArrayList<String> playlists=new ArrayList<>();StateMap carouselPositions=new StateMap();
 __SAVE__
 __BIND__
 public static void main(String[] args){
  CarouselTest t=new CarouselTest();Row recent=new Row(4,2),recommended=new Row(4,0),playlists=new Row(6,0);
  t.bind(recent);t.manager.position=5;t.bind(recent);assert t.manager.position==5;
  t.bind(recommended);assert t.manager.position==0;t.manager.position=7;
  t.bind(recent);assert t.manager.position==5;
  t.bind(recommended);assert t.manager.position==7;
  t.library.s.playlists.add("New list");t.bind(playlists);assert t.manager.position==0&&t.playlists.size()==1;
  t.manager.position=2;t.bind(recent);assert t.manager.position==5;
  t.bind(playlists);assert t.manager.position==2 && t.playlists.size()==1;
 }
}'''.replace('__SAVE__', save).replace('__BIND__', bind)}, 'CarouselTest')
    assert 'setNestedScrollingEnabled(false)' in carousel
    assert 'new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false)' in carousel
    assert 'removeAllViews' not in carousel
    assert '.cover.setMessage(null)' in carousel


def test_search_empty_state_chips_keyboard_and_native_lifecycle_are_not_cosmetic():
    search = code('MusicSearchActivity')
    assert 'query.isEmpty() ? 0 : tracks.size() + 1' in search  # No repeated empty-state footer.
    assert 'new WebView' not in search
    assert 'library.online().search(' in search
    assert 'if (initializing) return;' in search
    create = method(search, 'public View createView(')
    assert create.index('searchField.openSearch(false)') < create.index('searchField.getSearchField().setText(query)')
    assert create.index('searchField.getSearchField().setText(query)') < create.index('initializing = false;')
    assert 'searchField.openSearch(false)' in search
    transition = method(search, 'public void onTransitionAnimationEnd(')
    assert 'requestFocus()' in transition and 'showKeyboard(searchField.getSearchField())' in transition
    assert 'cancelSearch()' in method(search, 'private void setProvider(')
    assert 'progress.setVisibility(View.GONE)' in method(search, 'private void cancelSearch(')
    assert 'MusicLayout.TRACK_HEIGHT' in search
    assert 'onlineRequest.close()' in search
    assert 'onMusicPlaybackChanged' in search
    assert '"SoundCloud", "YouTube Music", "Bandcamp"' in search
    assert 'new TextView[SOURCES.length]' in search
    assert 'R.string.RegramMusicTelegram' in search  # App branding, not Margy Gram from the reference.


def test_music_palette_is_local_theme_aware_and_has_no_screenshot_color_literals():
    theme = code('MusicTheme')
    assert 'implements Theme.ResourcesProvider' in theme
    assert 'PlayerColors.noCoverSeed(parent)' in theme and 'PlayerColors.isDark(parent)' in theme
    assert 'return Theme.getColor(key, parent)' in theme
    for name in ('MusicActivity', 'MusicSearchActivity', 'MusicPlaylistDialog'):
        source = code(name)
        assert not re.search(r'0xFF[0-9A-Fa-f]{6}', source)
    assert 'Theme.setColor(' not in theme
    assert 'musicTheme = new MusicTheme(getResourceProvider())' in method(code('MusicActivity'), 'public void onResume()')


def test_actual_recycler_attachment_keeps_clickable_music_rows_enabled(tmp_path):
    """Run RecyclerListView's real attach policy with the real music adapter inheritance.

    View doubles only expose enabled/accessibility state; this is not an Android touch test.
    A plain RecyclerView.Adapter is a negative control reproducing the video regression.
    """
    activity = code('MusicActivity')
    recycler = (ROOT / 'TMessagesProj/src/main/java/org/telegram/ui/Components/RecyclerListView.java').read_text()
    declaration = re.search(r'private final class Adapter extends [^{]+', activity).group(0)
    adapter = method(activity, 'private final class Adapter extends ')
    enabled = method(adapter, 'public boolean isEnabled(') if 'public boolean isEnabled(' in adapter else ''
    selection = method(recycler, 'public abstract static class SelectionAdapter extends Adapter')
    attach = method(recycler, 'public void onChildAttachedToWindow(View child)')
    compile_run(tmp_path, {'AttachTest.java': '''
class View {
 boolean enabled=true;Object delegate;
 void setEnabled(boolean value){enabled=value;}
 void setAccessibilityDelegate(Object value){delegate=value;}
}
class RecyclerView {
 static class ViewHolder {View itemView;ViewHolder(View view){itemView=view;}}
 abstract static class Adapter<T extends ViewHolder> {}
 void onChildAttachedToWindow(View child) {}
}
class RecyclerListView extends RecyclerView {
 __SELECTION__
 RecyclerView.Adapter<?> adapter;boolean accessibilityEnabled=true;Object accessibilityDelegate=new Object();
 RecyclerView.Adapter<?> getAdapter(){return adapter;}
 ViewHolder findContainingViewHolder(View view){return new ViewHolder(view);}
 __ATTACH__
}
public class AttachTest {
 __DECLARATION__ {__ENABLED__}
 public static void main(String[] args){
  AttachTest host=new AttachTest();RecyclerListView list=new RecyclerListView();
  list.adapter=new RecyclerView.Adapter<RecyclerView.ViewHolder>(){};
  View broken=new View();list.onChildAttachedToWindow(broken);
  assert !broken.enabled : "Negative control must reproduce plain-adapter disabled rows";
  list.adapter=host.new Adapter();
  for(String row:new String[]{"search","liked collection","track","load more","carousel","hero","header"}){
   View view=new View();
   for(int reattach=0;reattach<3;reattach++){
    list.onChildAttachedToWindow(view);
    assert view.enabled : row+" disabled on attach "+reattach;
   }
   assert view.delegate==list.accessibilityDelegate;
  }
 }
}'''.replace('__SELECTION__', selection).replace('__ATTACH__', attach)
         .replace('__DECLARATION__', declaration).replace('__ENABLED__', enabled)}, 'AttachTest')


def test_parent_tab_swipes_do_not_steal_horizontal_cover_rows():
    swipe = method(code('MusicActivity'), 'public boolean canParentTabsSlide(')
    assert 'child instanceof Carousel' in swipe and 'getLocationOnScreen(location)' in swipe
    assert 'getRawX()' in swipe and 'getRawY()' in swipe
    assert 'return false' in swipe and 'return true' in swipe
