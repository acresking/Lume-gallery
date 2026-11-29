package il.luma.gallery;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import androidx.viewpager2.widget.ViewPager2;
import java.text.*;
import java.util.*;
import org.json.*;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class ModernActivity extends MainActivity {
  private final LinkedHashSet<String> selected = new LinkedHashSet<>();
  AiController ai;
  RecycleController recycle;
  private boolean galleryActive, hasStarted, mediaObserverRegistered;
  AppPrivacy privacy;
  CollageStudio collageStudio;
  PeoplePlaces peoplePlaces;
  final Map<String, String> placeDisplayNames = new java.util.concurrent.ConcurrentHashMap<>();
  MediaInfoSheet infoSheet;
  PlacesMap mapSheet;
  AutomaticPeople automaticPeople;
  String viewMode = "photos";
  SubjectStudio subjectStudio;
  PhotoStudio photoStudio;
  VideoStudio videoStudio;
  AudioStudio audioStudio;
  AudioPlayer audioPlayer;
  Media lastAudioMedia;
  SemanticGallery semanticGallery;
  StickerStudio stickers;
  private java.util.function.Consumer<ArrayList<Uri>> editorPicker;
  private String settingsQuery = "";
  private String settingsCategory = "הכול";
  private String lastRenderedTab = "", lastScreenKey = "";
  private final Map<String, Parcelable> timelinePositions = new HashMap<>();
  private final Map<String, Integer> pagePositions = new HashMap<>();
  private final Map<String, Double> semanticScores = new HashMap<>();
  private final Map<String, Double> similarScores = new HashMap<>();
  private Set<String> archived;
  private final Set<String> duplicates = new HashSet<>();
  private String collection = "", customAlbum = "", grouping = "days";
  private boolean selecting = false;
  private LinearLayout header, selectionBar, searchBox;
  private TextView title;
  private boolean floatingChrome;
  private LinearLayout dock;
  private int systemBottom;
  private Uri pendingRenameUri;
  private String pendingRenameName;
  private static final int HEADER_HEIGHT = 64;
  private static final int DOCK_HEIGHT = 62;
  private static final int DOCK_INSET = 10;
  private RecyclerView timeline;
  LinearLayout galleryChrome;
  private TimelineAdapter timelineAdapter;
  private final ArrayList<Object> timelineItems = new ArrayList<>();
  private final Map<String, ArrayList<Media>> dateGroups = new LinkedHashMap<>();
  private final Handler ui = new Handler(Looper.getMainLooper());
  private Runnable pendingSearch;
  private final Runnable refreshFromMedia =
      () -> {
        if (!galleryActive || destroyed || (recycle != null && recycle.busy)) return;
        load();
        if (recycle != null && recycle.bin != null && recycle.bin.isShowing()) recycle.bin.reload();
      };
  private final android.database.ContentObserver mediaObserver =
      new android.database.ContentObserver(ui) {
        @Override
        public void onChange(boolean self, Uri uri) {
          if (!galleryActive) return;
          ui.removeCallbacks(refreshFromMedia);
          ui.postDelayed(refreshFromMedia, 500);
        }
      };

  int muted;
  private ArrayList<Media> visible = new ArrayList<>();

  @Override
  public void onCreate(Bundle state) {
    android.content.SharedPreferences p = getSharedPreferences("luma", 0);
    if (!p.getBoolean("referenceLayout13", false)) {
      var edit =
          p.edit().putBoolean("referenceLayout13", true).putString("galleryViewMode", "photos");
      if (!p.contains("themeMode"))
        edit.putString("themeMode", "dark")
            .putBoolean("light", false)
            .putBoolean("oledBlack", true);
      edit.apply();
    }
    if (!p.contains("designV2"))
      p.edit().putBoolean("light", true).putBoolean("designV2", true).apply();
    if (!p.contains("organizeCharging")) p.edit().putBoolean("organizeCharging", false).apply();
    viewMode = p.getString("galleryViewMode", "photos");
    grouping =
        p.getInt("columns", 3) >= 15
            ? "years"
            : p.getInt("columns", 3) >= 9 ? "months" : p.getString("gridGrouping", "days");
    archived = new HashSet<>(p.getStringSet("archive", Collections.emptySet()));
    String theme = p.getString("themeMode", "");
    if (!theme.isEmpty())
      p.edit()
          .putBoolean(
              "light",
              theme.equals("light")
                  || (theme.equals("system")
                      && (getResources().getConfiguration().uiMode
                              & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                          != android.content.res.Configuration.UI_MODE_NIGHT_YES))
          .apply();
    if (state != null) {
      tab = state.getString("lume.tab", "media");
      album = state.getString("lume.album", "");
      collection = state.getString("lume.collection", "");
      customAlbum = state.getString("lume.custom", "");
      grouping = state.getString("lume.grouping", "days");
      filter = Math.max(0, Math.min(3, state.getInt("lume.filter", 0)));
      search = state.getString("lume.search", "");
      Parcelable position = state.getParcelable("lume.timeline");
      if (position != null) timelinePositions.put(screenKey(), position);
      pagePositions.put(screenKey(), state.getInt("lume.page", 0));
    }
    if (state != null) {
      pendingRenameUri = state.getParcelable("lume.renameUri");
      pendingRenameName = state.getString("lume.renameName");
    }
    super.onCreate(state);
    if (android.os.Build.VERSION.SDK_INT >= 31)
      getSplashScreen()
          .setOnExitAnimationListener(
              splash -> {
                if (!motion()) {
                  splash.remove();
                  return;
                }
                splash.animate().alpha(0).setDuration(170).withEndAction(splash::remove).start();
              });
    io.execute(() -> EditorFiles.clean(this));
    recycle = new RecycleController(this, state);
    stickers = new StickerStudio(this);
    semanticGallery = new SemanticGallery(this);
    ai = new AiController(this);
    peoplePlaces = new PeoplePlaces(this);
    automaticPeople = new AutomaticPeople(this);
    privacy = new AppPrivacy(this);
    try {
      PrivateData.migrateMetadata(this);
    } catch (Exception error) {
      Toast.makeText(this, "הצפנת נתונים קיימים טרם הושלמה; בדוק אחסון", Toast.LENGTH_LONG).show();
    }
    ai.worker.execute(() -> PrivateData.migrateCovers(this));
    AutoOrganizeJob.schedule(this);
    render();
    openLaunchMedia(getIntent());
  }

  private void openLaunchMedia(Intent intent) {
    if (intent == null) return;
    if (Intent.ACTION_VIEW.equals(intent.getAction()))
      root.post(() -> openMediaFile(intent.getData(), intent.getType()));
    else if (CarMusicService.SHOW_PLAYER.equals(intent.getAction())
        && !prefs.getBoolean("appLock", false))
      root.post(() -> openAudioPlayer(null, 0));
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    openLaunchMedia(intent);
  }

  @Override
  void applyColors() {
    boolean light = prefs.getBoolean("light", true);
    boolean black = prefs.getBoolean("oledBlack", true);
    bg = light ? 0xfffafafa : black ? Color.BLACK : 0xff100f20;
    card = light ? Color.WHITE : black ? 0xff15151b : 0xff1c1b30;
    ink = light ? 0xff202124 : 0xfff5f5f7;
    accent = light ? 0xff6d52c7 : 0xffbba6f7;
    muted = light ? 0xff777287 : 0xffa7a0bd;
    getWindow().setStatusBarColor(bg);
    getWindow().setNavigationBarColor(bg);
  }

  GradientDrawable rounded(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  LinearLayout row() {
    LinearLayout r = new LinearLayout(this);
    r.setOrientation(LinearLayout.HORIZONTAL);
    r.setGravity(Gravity.CENTER_VERTICAL);
    r.setBaselineAligned(false);
    r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    return r;
  }

  TextView label(String value, int size, int color, boolean bold) {
    TextView t = super.text(value, size);
    t.setTextColor(color);
    t.setTypeface(
        android.graphics.Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
    t.setPadding(0, 0, 0, 0);
    t.setTextDirection(View.TEXT_DIRECTION_RTL);
    return t;
  }

  @Override
  TextView text(String value, int size) {
    TextView t = label(value, size, ink, false);
    t.setPadding(dp(16), dp(8), dp(16), dp(8));
    return t;
  }

  ImageView icon(String name, int color, int size) {
    ImageView v = new ImageView(this);
    v.setImageDrawable(new GalleryIcons(name, color));
    v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
    return v;
  }

  View iconButton(String name, String description, Runnable click) {
    FrameLayout box = new FrameLayout(this);
    box.setContentDescription(description);
    box.setTooltipText(description);
    box.setFocusable(true);
    box.setBackground(GlassStyle.button(dp(24), floatingSurface(), false));
    pressAnimation(box);
    ImageView image = new ImageView(this);
    image.setImageDrawable(new GalleryIcons(name, ink));
    FrameLayout.LayoutParams im = new FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER);
    box.addView(image, im);
    box.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
    box.setOnClickListener(v -> click.run());
    return box;
  }

  @Override
  Button button(String s, Runnable click) {
    Button b = super.button(s, click);
    b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setMinHeight(dp(48));
    b.setMaxLines(2);
    b.setEllipsize(TextUtils.TruncateAt.END);
    b.setTextSize(14);
    b.setPadding(dp(10), dp(8), dp(10), dp(8));
    b.setTextColor(accent);
    b.setBackground(GlassStyle.button(dp(24),
        prefs.getBoolean("light", true) ? 0xffeee8fa : 0xff30283f, false));
    pressAnimation(b);
    return b;
  }

  @Override
  void action(LinearLayout list, String s, Runnable click) {
    FrameLayout r = new FrameLayout(this);
    r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    r.setPadding(dp(16), dp(14), dp(16), dp(14));
    r.setMinimumHeight(dp(64));
    r.setTag("settings-item:" + s);
    r.setBackground(
        GlassStyle.button(dp(18), card, false));
    String type =
        s.contains("סל")
            ? "trash"
            : s.contains("שמור") || s.contains("שמירת")
                ? "check"
                : s.contains("כלל")
                    ? "clean"
                    : s.contains("תיקיי")
                        ? "folder"
                        : s.contains("יצוא") || s.contains("המר")
                            ? "edit"
                            : s.contains("הרשא") ? "select" : "more";
    if (s.contains("AI") || s.contains("מודל") || s.contains("אינדקס")) type = "clean";
    else if (s.contains("מראה")) type = "settings";
    else if (s.contains("צפיפות")) type = "grid";
    else if (s.contains("כפול")) type = "photos";
    else if (s.contains("סדר")) type = "sort";
    else if (s.contains("רענון") || s.contains("מצגת")) type = "clock";
    FrameLayout badge = new FrameLayout(this);
    badge.setBackground(rounded(prefs.getBoolean("light", true) ? 0xfff0ebfa : 0xff30283f, 14));
    badge.addView(
        icon(type, accent, 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
    r.addView(
        badge,
        new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.START | Gravity.CENTER_VERTICAL));
    TextView t = label(s, 15, ink, false);
    FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
    lp.setMarginStart(dp(56));
    lp.setMarginEnd(dp(24));
    r.addView(t, lp);
    TextView chevron = label("‹", 25, muted, false);
    chevron.setGravity(Gravity.CENTER);
    chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    r.addView(
        chevron,
        new FrameLayout.LayoutParams(dp(20), dp(32), Gravity.END | Gravity.CENTER_VERTICAL));
    r.setOnClickListener(
        v -> {
          feedback(v);
          click.run();
        });
    pressAnimation(r);
    r.setFocusable(true);
    LinearLayout.LayoutParams margin = new LinearLayout.LayoutParams(-1, -2);
    margin.setMargins(dp(16), dp(4), dp(16), dp(4));
    list.addView(r, margin);
  }

  @Override
  void shell() {
    root = new FrameLayout(this);
    root.setBackgroundColor(bg);
    getWindow().setDecorFitsSystemWindows(false);
    getWindow().setNavigationBarContrastEnforced(false);
    header = row();
    header.setPadding(dp(14), 0, dp(14), 0);
    root.addView(header, new FrameLayout.LayoutParams(-1, dp(HEADER_HEIGHT), Gravity.TOP));
    body = column();
    root.addView(body, new FrameLayout.LayoutParams(-1, -1));
    dock = row();
    dock.setGravity(Gravity.CENTER_VERTICAL);
    nav = row();
    FrameLayout.LayoutParams dockPosition =
        new FrameLayout.LayoutParams(
            -1, dp(DOCK_HEIGHT), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
    dockPosition.setMargins(dp(12), 0, dp(12), dp(DOCK_INSET));
    root.addView(dock, dockPosition);
    setContentView(root);
    root.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          var safe =
              insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
          int previousBottom = systemBottom;
          systemBottom = safe.bottom;
          root.setPadding(safe.left, safe.top, safe.right, 0);
          layoutChrome();
          if (previousBottom != systemBottom && timeline != null && timeline.getParent() == body)
            timeline.invalidateItemDecorations();
          return WindowInsets.CONSUMED;
        });
    root.requestApplyInsets();
    status = label("", 12, muted, false);
    render();
  }

  @Override
  void render() {
    if (body == null) return;
    if (automaticPeople != null) automaticPeople.maybe();
    rememberPosition();
    if (selecting) viewMode = "photos";
    String currentKey = screenKey();
    cancelThumbnails(body);
    body.removeAllViews();
    header.removeAllViews();
    String heading =
        tab.equals("albums")
            ? "אלבומים"
            : tab.equals("rules")
                ? "ניקוי חכם"
                : tab.equals("settings") ? "הגדרות" : collectionTitle();
    boolean home =
        tab.equals("media") && collection.isEmpty() && album.isEmpty() && customAlbum.isEmpty();
    if (home) heading = "תמונות";
    floatingChrome = !selecting && (tab.equals("albums") || (home && !media.isEmpty()));
    layoutChrome();
    FrameLayout brand = new FrameLayout(this);
    ImageView mark = new ImageView(this);
    boolean scopedMedia = tab.equals("media") && !home;
    mark.setImageDrawable(
        scopedMedia ? new GalleryIcons("back", ink) : new BrandMark(getResources()));
    brand.addView(mark, new FrameLayout.LayoutParams(dp(37), dp(37), Gravity.CENTER));
    brand.setContentDescription(scopedMedia ? "חזרה לאוספים" : "אודות Lume Gallery");
    brand.setFocusable(true);
    brand.setOnClickListener(
        v -> {
          if (scopedMedia) onBackPressed();
          else aboutBrand();
        });
    if (scopedMedia || !floatingChrome)
      header.addView(brand, new LinearLayout.LayoutParams(dp(48), dp(48)));
    LinearLayout titles = column();
    title =
        label(
            selecting ? selected.size() + " נבחרו" : heading,
            home || tab.equals("albums") ? 30 : 25,
            ink,
            true);
    title.setMaxLines(1);
    title.setEllipsize(TextUtils.TruncateAt.END);
    titles.addView(title);
    status = label(media.size() + " פריטים · במכשיר", 12, muted, false);
    status.setMaxLines(1);
    status.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams sub = new LinearLayout.LayoutParams(-1, -2);
    sub.topMargin = dp(5);
    if (!floatingChrome || (home && grouping.equals("continuous"))) titles.addView(status, sub);
    LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(0, -2, 1);
    titleLp.setMargins(dp(8), 0, dp(6), 0);
    header.addView(titles, titleLp);
    if (selecting)
      header.addView(
          iconButton(
              "close",
              "סיום בחירה",
              () -> {
                selecting = false;
                selected.clear();
                render();
              }));
    else if (tab.equals("albums")) {
      header.addView(iconButton("search", "חיפוש בתמונות", this::searchDialog));
      header.addView(iconButton("more", "כל כלי הגלריה", this::allTools));
    } else if (tab.equals("media")) {
      header.addView(iconButton("search", "חיפוש", this::searchDialog));
      header.addView(iconButton("more", "תצוגה ומיון", this::displayMenu));
    } else header.addView(iconButton("info", "אודות ועזרה", this::aboutBrand));
    for (int i = 0; i < header.getChildCount(); i++) {
      View control = header.getChildAt(i);
      if (control == titles || control == brand) continue;
      control.setBackground(
          new RippleDrawable(
              ColorStateList.valueOf(0x226d52c7), rounded(floatingSurface(), 24), null));
      LinearLayout.LayoutParams actionPosition =
          (LinearLayout.LayoutParams) control.getLayoutParams();
      actionPosition.setMarginStart(dp(6));
      control.setLayoutParams(actionPosition);
      pressAnimation(control);
    }
    if (tab.equals("rules")) modernRules();
    else if (tab.equals("settings")) modernSettings();
    else if (tab.equals("albums")) albums();
    else gallery();
    drawNav();
    if (timeline != null && timeline.getParent() == body && timeline.getLayoutManager() != null) {
      Parcelable saved = timelinePositions.get(currentKey);
      if (saved != null) timeline.getLayoutManager().onRestoreInstanceState(saved);
    } else if (body.getChildCount() > 0 && body.getChildAt(0) instanceof ScrollView) {
      ScrollView page = (ScrollView) body.getChildAt(0);
      int y = pagePositions.getOrDefault(currentKey, 0);
      page.post(
          () -> {
            if (!destroyed) page.scrollTo(0, y);
          });
    }
    body.animate().cancel();
    body.setAlpha(1);
    body.setTranslationY(0);
    if (motion() && !lastScreenKey.isEmpty() && !currentKey.equals(lastScreenKey)) {
      body.setAlpha(.86f);
      body.setTranslationY(dp(6));
      body.animate()
          .alpha(1)
          .translationY(0)
          .setDuration(245)
          .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f))
          .start();
    }
    lastRenderedTab = tab;
    lastScreenKey = currentKey;
  }

  private int floatingSurface() {
    return prefs.getBoolean("light", true) ? 0xf5fbf8ff : 0xf524202e;
  }

  private void layoutChrome() {
    FrameLayout.LayoutParams content = (FrameLayout.LayoutParams) body.getLayoutParams();
    content.topMargin = floatingChrome ? 0 : dp(HEADER_HEIGHT);
    content.bottomMargin =
        floatingChrome ? 0 : systemBottom + (selecting ? 0 : dp(DOCK_HEIGHT + DOCK_INSET + 4));
    body.setLayoutParams(content);

    FrameLayout.LayoutParams dockPosition = (FrameLayout.LayoutParams) dock.getLayoutParams();
    dockPosition.bottomMargin = systemBottom + dp(DOCK_INSET);
    dock.setLayoutParams(dockPosition);
    dock.setVisibility(selecting ? View.GONE : View.VISIBLE);
    dock.setElevation(dp(7));
    getWindow().setNavigationBarColor(floatingChrome ? Color.TRANSPARENT : bg);

    header.setElevation(dp(3));
    if (floatingChrome && body.getChildCount() > 0 && body.getChildAt(0) instanceof ScrollView) {
      ScrollView page = (ScrollView) body.getChildAt(0);
      page.setPadding(0, dp(HEADER_HEIGHT), 0, dockClearance());
    }
    header.setBackground(
        floatingChrome
            ? new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {bg, bg, (bg & 0x00ffffff) | 0x99000000})
            : null);
  }

  private int dockClearance() {
    return systemBottom + dp(DOCK_HEIGHT + DOCK_INSET + 8);
  }

  String screenKey() {
    return tab
        + ":"
        + album
        + ":"
        + collection
        + ":"
        + customAlbum
        + ":"
        + grouping
        + ":"
        + search
        + ":"
        + viewMode
        + ":"
        + filter
        + (tab.equals("settings") ? ":" + settingsCategory : "");
  }

  void rememberPosition() {
    if (lastScreenKey.isEmpty() || body == null) return;
    if (timeline != null
        && timeline.getParent() == body
        && timeline.getLayoutManager() != null
        && !media.isEmpty()
        && timeline.isLaidOut())
      timelinePositions.put(lastScreenKey, timeline.getLayoutManager().onSaveInstanceState());
    else if (body.getChildCount() > 0
        && body.getChildAt(0) instanceof ScrollView
        && body.getChildAt(0).isLaidOut()
        && (!tab.equals("albums") || !media.isEmpty()))
      pagePositions.put(lastScreenKey, body.getChildAt(0).getScrollY());
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    rememberPosition();
    out.putParcelable("lume.renameUri", pendingRenameUri);
    out.putString("lume.renameName", pendingRenameName);
    if (recycle != null) recycle.save(out);
    out.putString("lume.tab", tab);
    out.putString("lume.album", album);
    out.putString("lume.collection", collection);
    out.putString("lume.custom", customAlbum);
    out.putString("lume.grouping", grouping);
    out.putString("lume.search", search);
    out.putInt("lume.filter", filter);
    out.putParcelable("lume.timeline", timelinePositions.get(screenKey()));
    out.putInt("lume.page", pagePositions.getOrDefault(screenKey(), 0));
    super.onSaveInstanceState(out);
  }

  void aboutBrand() {
    final AlertDialog[] popup = {null};
    LinearLayout content = column();
    content.setPadding(dp(24), dp(24), dp(24), dp(24));
    content.setBackground(rounded(bg, 28));
    ImageView logo = new ImageView(this);
    logo.setImageDrawable(new BrandMark(getResources()));
    LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(78), dp(78));
    logoLp.gravity = Gravity.CENTER;
    content.addView(logo, logoLp);
    TextView name = label("Lume Gallery", 27, ink, true);
    name.setGravity(Gravity.CENTER);
    LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-1, -2);
    nameLp.topMargin = dp(16);
    content.addView(name, nameLp);
    content.addView(
        text(
            "הגלריה שלך. האור שלך.\nגרסה "
                + installedVersion()
                + " · עיבוד מקומי ועריכה ששומרת את המקור.",
            14));
    action(
        content,
        "Lume AI · כלים חכמים",
        () -> {
          if (popup[0] != null) popup[0].dismiss();
          if (ai != null) ai.showManager();
        });
    action(
        content,
        "הגדרות ותצוגה",
        () -> {
          if (popup[0] != null) popup[0].dismiss();
          tab = "settings";
          render();
        });
    popup[0] =
        new PrivacyDialogBuilder(this).setView(content).setPositiveButton("סגירה", null).show();
  }

  String collectionTitle() {
    if (collection.startsWith("memory:")) return MemoryCollections.title(collection.substring(7));
    if (collection.startsWith("smart:")) {
      SmartCollections.Category category = SmartCollections.find(collection.substring(6));
      return category == null ? "קטגוריה חכמה" : category.title;
    }
    if (!customAlbum.isEmpty())
      return placeDisplayNames.getOrDefault(
          customAlbum, customAlbum.startsWith("מקום ") ? "מקום מהספרייה" : customAlbum);
    if (!album.isEmpty()) {
      String[] p = album.split("/");
      return p[p.length - 1];
    }
    switch (collection) {
      case "favorites":
        return "מועדפים";
      case "videos":
        return "סרטונים";
      case "screenshots":
        return "צילומי מסך";
      case "whatsapp":
        return "WhatsApp";
      case "archive":
        return "ארכיון";
      case "duplicates":
        return "כפילויות זהות";
      case "semantic":
        return "תוצאות חיפוש חכם";
      case "similar":
        return "תמונות דומות";
      default:
        return "תמונות";
    }
  }

  void drawNav() {
    dock.removeAllViews();
    nav.removeAllViews();
    boolean photos = tab.equals("media");
    boolean albums = tab.equals("albums");
    View start =
        photos
            ? floatingButton("grid", "צפיפות ופריסת תמונות", this::gridLayoutMenu)
            : albums
                ? floatingButton("settings", "הגדרות", this::openSettingsPage)
                : floatingButton("clean", "ניקוי חכם", () -> switchTab("rules"));
    View end =
        photos
            ? floatingButton("sort", "סינון תמונות", this::compactFilters)
            : floatingButton("plus", "אלבום חדש", () -> newAlbum(Collections.emptyList()));
    dock.addView(start, new LinearLayout.LayoutParams(dp(48), dp(48)));
    LinearLayout.LayoutParams center = new LinearLayout.LayoutParams(0, -1, 1);
    center.setMargins(dp(8), 0, dp(8), 0);
    dock.addView(nav, center);
    dock.addView(end, new LinearLayout.LayoutParams(dp(48), dp(48)));
    nav.setPadding(dp(6), dp(3), dp(6), dp(3));
    GradientDrawable shell = glassSurface(30, false);
    nav.setClipChildren(false);
    shell.setStroke(dp(1), prefs.getBoolean("light", true) ? 0x20453468 : 0x32c4aafa);

    nav.setBackground(shell);
    nav.setElevation(dp(2));
    String[][] items = {
      {"media", "תמונות", "photos"},
      {"albums", "אלבומים", "albums"},
      {"tools", "כלים", "clean"}
    };
    String previousTab = lastRenderedTab;
    int previousIndex = previousTab.equals("media") ? 0 : previousTab.equals("albums") ? 1 : -1;
    for (String[] item : items) {
      boolean active = tab.equals(item[0]);
      LinearLayout cell = column();
      cell.setGravity(Gravity.CENTER);
      FrameLayout pill = new FrameLayout(this);
      View sheen = new View(this);
      sheen.setBackground(glassSurface(24, true));
      sheen.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
      pill.setClipChildren(false);
      cell.setClipChildren(false);
      pill.addView(sheen, new FrameLayout.LayoutParams(-1, -1));
      ImageView image = new ImageView(this);
      image.setImageDrawable(new GalleryIcons(item[2], active ? accent : muted));
      pill.addView(image, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
      cell.addView(pill, new LinearLayout.LayoutParams(dp(52), dp(28)));
      TextView caption = label(item[1], 11, active ? accent : muted, active);
      caption.setMaxLines(1);
      caption.setEllipsize(TextUtils.TruncateAt.END);
      if (active && motion() && previousIndex >= 0 && !tab.equals(previousTab)) {
        sheen.setAlpha(0f);
        int destination = item[0].equals("media") ? 0 : 1;
        sheen.post(() -> {
          if (!sheen.isAttachedToWindow()) return;
          int direction = nav.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1 : 1;
          sheen.setTranslationX(direction * (previousIndex - destination) * cell.getWidth());
          sheen.setAlpha(.85f);
          sheen.animate().translationX(0).alpha(1).setDuration(290)
              .setInterpolator(new android.view.animation.DecelerateInterpolator(1.65f)).start();
        });
      }
      LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
      cp.topMargin = dp(4);
      cell.addView(caption, cp);
      cell.setFocusable(true);
      cell.setMinimumHeight(dp(48));
      cell.setContentDescription(item[1]);
      cell.setOnClickListener(
          v -> {
            feedback(v);
            if (item[0].equals("tools")) {
              allTools();
              return;
            }
            if (tab.equals(item[0])) {
              if (timeline != null && timeline.getParent() == body) {
                if (motion()) timeline.smoothScrollToPosition(0);
                else timeline.scrollToPosition(0);
              } else if (body.getChildCount() > 0 && body.getChildAt(0) instanceof ScrollView) {
                ScrollView page = (ScrollView) body.getChildAt(0);
                if (motion()) page.smoothScrollTo(0, 0);
                else page.scrollTo(0, 0);
              }
              return;
            }
            switchTab(item[0]);
          });
      cell.setSelected(active);
      pressAnimation(cell);
      nav.addView(cell, new LinearLayout.LayoutParams(0, -1, 1));
    }
  }

  private GradientDrawable glassSurface(int radius, boolean highlight) {
    boolean light = prefs.getBoolean("light", true);
    int[] colors = highlight
        ? (light ? new int[]{0xfcffffff, 0xd7d8c2ff, 0xd5ffffff}
            : new int[]{0xd780679d, 0xb54d3b69, 0xd545365c})
        : (light ? new int[]{0xf6ffffff, 0xdff1e8fc, 0xe5e9e1f5}
            : new int[]{0xe5433b56, 0xc51d1727, 0xe11d1828});
    GradientDrawable out = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
    out.setCornerRadius(dp(radius));
    out.setStroke(dp(1), light ? 0x78ffffff : 0x69b9a4d6);
    return out;
  }

  private View floatingButton(String icon, String caption, Runnable action) {
    View control = iconButton(icon, caption, action);
    control.setSelected(false);
    control.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(0x336d52c7), glassSurface(24, false), null));
    pressAnimation(control);
    return control;
  }

  private void switchTab(String destination) {
    tab = destination;
    collection = "";
    customAlbum = "";
    album = "";
    filter = 0;
    search = "";
    selected.clear();
    selecting = false;
    render();
  }

  private void openSettingsPage() {
    settingsQuery = "";
    switchTab("settings");
  }

  private void gridLayoutMenu() {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    LinearLayout container = column();
    container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    container.setPadding(dp(14), dp(4), dp(14), dp(12));
    scroll.addView(container);

    AlertDialog[] holder = new AlertDialog[1];
    Runnable dismiss =
        () -> {
          if (holder[0] != null) holder[0].dismiss();
        };

    int currentCols = prefs.getInt("columns", 3);
    addChoiceSection(
        container,
        "צפיפות רשת",
        new String[] {"2 עמודות", "3 עמודות", "5 עמודות", "פסיפס חודשים", "פסיפס שנים"},
        new boolean[] {
          viewMode.equals("photos") && currentCols == 2,
          viewMode.equals("photos") && currentCols == 3,
          viewMode.equals("photos") && currentCols == 5,
          viewMode.equals("photos") && currentCols == 9,
          viewMode.equals("photos") && currentCols == 15
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            applyGridDensity(2);
          },
          () -> {
            dismiss.run();
            applyGridDensity(3);
          },
          () -> {
            dismiss.run();
            applyGridDensity(5);
          },
          () -> {
            dismiss.run();
            applyGridDensity(9);
          },
          () -> {
            dismiss.run();
            applyGridDensity(15);
          }
        });

    addChoiceSection(
        container,
        "סוג קיבוץ",
        new String[] {"רשת רציפה", "קיבוץ לפי תאריך"},
        new boolean[] {grouping.equals("continuous"), !grouping.equals("continuous")},
        new Runnable[] {
          () -> {
            dismiss.run();
            viewMode = "photos";
            grouping = "continuous";
            prefs
                .edit()
                .putString("galleryViewMode", viewMode)
                .putString("gridGrouping", grouping)
                .apply();
            render();
          },
          () -> {
            dismiss.run();
            viewMode = "photos";
            grouping = "days";
            prefs
                .edit()
                .putString("galleryViewMode", viewMode)
                .putString("gridGrouping", grouping)
                .apply();
            render();
          }
        });

    holder[0] =
        new PrivacyDialogBuilder(this)
            .setTitle("פריסת תמונות")
            .setView(scroll)
            .setNegativeButton("סגירה", null)
            .create();
    holder[0].show();
  }

  void displayMenu() {
    new PrivacyDialogBuilder(this)
        .setTitle("תצוגה וארגון")
        .setItems(
            new String[] {
              "בחירת פריטים",
              "רשת מרווחת · 2 עמודות",
              "רשת רגילה · 3 עמודות",
              "רשת צפופה · 5 עמודות",
              sortOld ? "חדשים תחילה" : "ישנים תחילה",
              "רענון מדיה",
              "ניהול הרשאות",
              "AI מקומי · מודלים וכלים",
              "פסיפס חודשים · 9 עמודות",
              "פסיפס שנים · 15 עמודות",
              "כרטיסי חודשים",
              "כרטיסי שנים",
              "סינון תמונות וסרטונים"
            },
            (d, which) -> {
              if (which == 0) {
                tab = "media";
                selecting = true;
              } else if (which <= 3) {
                viewMode = "photos";
                grouping = "days";
                prefs
                    .edit()
                    .putInt("columns", which == 1 ? 2 : which == 2 ? 3 : 5)
                    .putString("galleryViewMode", viewMode)
                    .apply();
              } else if (which == 4) {
                sortOld = !sortOld;
                prefs.edit().putBoolean("old", sortOld).apply();
              } else if (which == 5) {
                load();
                return;
              } else if (which == 6) {
                permission();
                return;
              } else if (which == 7) {
                if (ai != null) ai.showManager();
                return;
              } else if (which == 8 || which == 9) {
                applyGridDensity(which == 8 ? 9 : 15);
                return;
              } else if (which == 12) {
                compactFilters();
                return;
              } else {
                viewMode = which == 10 ? "months" : "years";
                prefs.edit().putString("galleryViewMode", viewMode).apply();
              }
              render();
            })
        .show();
  }

  void openCollection(String key) {
    filter = 0;
    collection = key;
    customAlbum = "";
    album = "";
    tab = "media";
    search = "";
    selected.clear();
    selecting = false;
    render();
  }

  boolean inCollection(Media m) {
    String key = m.uri.toString();
    if (collection.startsWith("smart:")) {
      SmartCollections.Category category = SmartCollections.find(collection.substring(6));
      return category != null
          && !archived.contains(key)
          && ai != null
          && category.matches(m, ai.cached.get(key));
    }
    if (collection.equals("semantic"))
      return semanticScores.containsKey(key) && !archived.contains(key);
    if (collection.equals("similar")) return similarScores.containsKey(key);
    if (collection.equals("duplicates")) return duplicates.contains(key);
    boolean isArchived = archived.contains(key);
    if (collection.equals("archive")) return isArchived;
    if (isArchived
        && album.isEmpty()
        && customAlbum.isEmpty()
        && collection.isEmpty()
        && search.trim().isEmpty()) return false;
    switch (collection) {
      case "favorites":
        return favorites.contains(key);
      case "videos":
        return m.video();
      case "screenshots":
        return screenshot(m);
      case "whatsapp":
        return (m.path + " " + m.name).toLowerCase(Locale.ROOT).contains("whatsapp");
    }
    return true;
  }

  private boolean screenshot(Media m) {
    return (m.path + " " + m.name).toLowerCase(Locale.ROOT).contains("screenshot");
  }

  JSONArray personalAlbums() {
    try {
      return new JSONArray(PrivateData.read(this, "personalAlbums", "[]"));
    } catch (Exception e) {
      return new JSONArray();
    }
  }

  Set<String> albumMembers(String name) {
    JSONArray albums = personalAlbums();
    Set<String> result = new HashSet<>();
    for (int i = 0; i < albums.length(); i++) {
      JSONObject a = albums.optJSONObject(i);
      if (a != null && a.optString("name").equals(name)) {
        JSONArray members = a.optJSONArray("items");
        if (members != null)
          for (int j = 0; j < members.length(); j++) result.add(members.optString(j));
      }
    }
    return result;
  }

  ArrayList<Media> filtered() {
    ArrayList<Media> out = new ArrayList<>();
    Set<String> members =
        customAlbum.isEmpty() ? Collections.emptySet() : albumMembers(customAlbum);
    String needle = search.trim().toLowerCase(Locale.ROOT);
    long[] memoryRange =
        collection.startsWith("memory:")
            ? MemoryCollections.range(collection.substring(7), System.currentTimeMillis())
            : null;
    for (Media m : media) {
      if (memoryRange != null) {
        if (archived.contains(m.uri.toString()) || !MemoryCollections.matches(m, memoryRange))
          continue;
      } else if (!inCollection(m)) continue;
      if (!album.isEmpty() && !album.equals(m.path)) continue;
      if (!customAlbum.isEmpty() && !members.contains(m.uri.toString())) continue;
      if (filter == 1 && m.video()
          || filter == 2 && !m.video()
          || filter == 3 && !favorites.contains(m.uri.toString())) continue;
      if (!needle.isEmpty()) {
        String match =
            (m.name
                    + " "
                    + m.path
                    + " "
                    + new SimpleDateFormat("yyyy-MM-dd MMMM", new Locale("he"))
                        .format(new Date(m.date)))
                .toLowerCase(Locale.ROOT);
        if (!match.contains(needle) && (ai == null || !ai.search(m, needle))) continue;
      }
      out.add(m);
    }
    out.sort(
        (a, b) ->
            collection.equals("semantic")
                ? Double.compare(
                    semanticScores.getOrDefault(b.uri.toString(), 0d),
                    semanticScores.getOrDefault(a.uri.toString(), 0d))
                : collection.equals("similar")
                    ? Double.compare(
                        similarScores.getOrDefault(b.uri.toString(), 0d),
                        similarScores.getOrDefault(a.uri.toString(), 0d))
                    : sortOld ? Long.compare(a.date, b.date) : Long.compare(b.date, a.date));
    return out;
  }

  @Override
  void gallery() {
    if (selecting && prefs.getInt("columns", 3) > 5) prefs.edit().putInt("columns", 5).apply();

    galleryChrome = buildGalleryChrome();
    timeline = new GalleryGrid(this);
    int cols = viewMode.equals("photos") ? prefs.getInt("columns", 3) : 2;
    GridLayoutManager layout = new GridLayoutManager(this, cols);
    layout.setSpanSizeLookup(
        new GridLayoutManager.SpanSizeLookup() {
          public int getSpanSize(int position) {
            return timelineItems.get(position) instanceof Media ? 1 : layout.getSpanCount();
          }
        });
    timeline.setLayoutManager(layout);
    timeline.addOnItemTouchListener(new PinchGrid(this, timeline));
    timeline.setItemAnimator(null);
    timeline.setPadding(dp(2), floatingChrome ? dp(HEADER_HEIGHT) : 0, dp(2), 0);
    timeline.setClipToPadding(false);
    // Reserve clearance only after the last row. RecyclerView bottom padding
    // would also shorten the initial layout viewport on every long timeline.
    final boolean behindDock = floatingChrome;
    timeline.addItemDecoration(
        new RecyclerView.ItemDecoration() {
          @Override
          public void getItemOffsets(
              Rect out, View item, RecyclerView grid, RecyclerView.State state) {
            int position = grid.getChildAdapterPosition(item);
            int last = state.getItemCount() - 1;
            int span = layout.getSpanCount();
            if (position < 0 || position > last || position <= last - span) return;
            GridLayoutManager.SpanSizeLookup lookup = layout.getSpanSizeLookup();
            if (lookup.getSpanGroupIndex(position, span) == lookup.getSpanGroupIndex(last, span))
              out.bottom = behindDock ? dockClearance() : dp(12);
          }
        });
    timelineAdapter = new TimelineAdapter();
    timeline.setAdapter(timelineAdapter);
    if (floatingChrome && grouping.equals("continuous")) {
      timeline.addOnScrollListener(
          new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(RecyclerView grid, int dx, int dy) {
              int first = Math.max(0, layout.findFirstVisibleItemPosition());
              int last = layout.findLastVisibleItemPosition();
              for (int position = first; position <= last; position++) {
                Media item = gridMedia(position);
                if (item != null) {
                  String date = dateHeading(item.date);
                  if (!date.contentEquals(status.getText())) status.setText(date);
                  break;
                }
              }
            }
          });
    }
    body.addView(timeline, new LinearLayout.LayoutParams(-1, 0, 1));
    selectionBar = row();
    selectionBar.setPadding(dp(14), dp(8), dp(14), dp(8));
    body.addView(selectionBar);
    updateTimeline();
    updateSelectionBar();
    if (media.isEmpty()) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      empty.setPadding(dp(32), dp(20), dp(32), dp(28));
      empty.addView(icon("photos", accent, 48));
      TextView h = label("הזיכרונות שלך מתחילים כאן", 21, ink, true);
      h.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
      p.topMargin = dp(16);
      empty.addView(h, p);
      TextView hint = label("אפשר גישה לתמונות ולסרטונים כדי לראות אותם בגלריה.", 14, muted, false);
      hint.setGravity(Gravity.CENTER);
      hint.setPadding(0, dp(10), 0, dp(18));
      empty.addView(hint);
      empty.addView(button("בחירת תמונות וגישה לגלריה", this::permission));
      body.addView(empty, 0);
    }
  }

  LinearLayout buildGalleryChrome() {
    LinearLayout chrome = column();
    chrome.setTag("gallery-chrome");
    LinearLayout controls = row();
    controls.setContentDescription("קיבוץ תאריך ופעולות גלריה");
    controls.setPadding(dp(12), 0, dp(8), 0);
    controls.setMinimumHeight(dp(48));
    String[] labels = {"כל התמונות", "תמונות בלבד", "סרטונים בלבד", "מועדפים"};
    TextView scope = label(labels[Math.max(0, Math.min(3, filter))], 14, ink, true);
    scope.setMaxLines(1);
    scope.setEllipsize(TextUtils.TruncateAt.END);
    scope.setContentDescription("סינון בתוך האוסף הנוכחי");
    scope.setMinimumHeight(dp(48));
    scope.setGravity(Gravity.CENTER_VERTICAL);
    scope.setOnClickListener(v -> compactFilters());
    controls.addView(scope, new LinearLayout.LayoutParams(0, -2, 1));
    if (!floatingChrome && prefs.getBoolean("quickFilters", true))
      controls.addView(iconButton("sort", "סינון ותצוגה", this::compactFilters));
    controls.addView(iconButton("clock", "קפיצה לתאריך", this::dateJumpDialog));
    boolean showMoments =
        collection.isEmpty()
            && album.isEmpty()
            && customAlbum.isEmpty()
            && search.isBlank()
            && !selecting
            && prefs.getBoolean("showMemories", true)
            && prefs.getBoolean("memoriesPhotos", true)
            && !MemoryCollections.build(media, archived, System.currentTimeMillis()).isEmpty();
    if (showMoments) {
      boolean expanded = prefs.getBoolean("memoriesExpanded", false);
      View toggle =
          iconButton(
              "memories",
              expanded ? "צמצום רגעים" : "הרחבת רגעים",
              () -> {
                prefs.edit().putBoolean("memoriesExpanded", !expanded).apply();
                render();
              });
      toggle.setSelected(expanded);
      controls.addView(toggle);
    }
    if (!customAlbum.isEmpty())
      controls.addView(iconButton("more", "ניהול אלבום", this::manageAlbum));
    chrome.addView(controls);
    if (showMoments && prefs.getBoolean("memoriesExpanded", false)) drawMemories(chrome);
    return chrome;
  }

  void compactFilters() {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    LinearLayout container = column();
    container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    container.setPadding(dp(14), dp(4), dp(14), dp(12));
    scroll.addView(container);

    AlertDialog[] holder = new AlertDialog[1];
    Runnable dismiss =
        () -> {
          if (holder[0] != null) holder[0].dismiss();
        };

    addChoiceSection(
        container,
        "סינון מדיה",
        new String[] {"הכול", "תמונות בלבד", "סרטונים בלבד", "מועדפים"},
        new boolean[] {filter == 0, filter == 1, filter == 2, filter == 3},
        new Runnable[] {
          () -> {
            dismiss.run();
            setQuickFilter(0);
          },
          () -> {
            dismiss.run();
            setQuickFilter(1);
          },
          () -> {
            dismiss.run();
            setQuickFilter(2);
          },
          () -> {
            dismiss.run();
            setQuickFilter(3);
          }
        });

    addChoiceSection(
        container,
        "קיבוץ ומיון",
        new String[] {"לפי ימים", "לפי חודשים", "לפי שנים", sortOld ? "ישן לחדש" : "חדש לישן"},
        new boolean[] {
          grouping.equals("days"), grouping.equals("months"), grouping.equals("years"), false
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            grouping = "days";
            viewMode = "photos";
            prefs.edit().putString("galleryViewMode", viewMode).putString("gridGrouping", grouping).apply();
            render();
          },
          () -> {
            dismiss.run();
            grouping = "months";
            viewMode = "photos";
            prefs.edit().putString("galleryViewMode", viewMode).putString("gridGrouping", grouping).apply();
            render();
          },
          () -> {
            dismiss.run();
            grouping = "years";
            viewMode = "photos";
            prefs.edit().putString("galleryViewMode", viewMode).putString("gridGrouping", grouping).apply();
            render();
          },
          () -> {
            dismiss.run();
            sortOld = !sortOld;
            prefs.edit().putBoolean("old", sortOld).apply();
            render();
          }
        });

    addChoiceSection(
        container,
        "פעולות",
        new String[] {"בחירת פריטים", "תצוגה ומיון"},
        new boolean[] {false, false},
        new Runnable[] {
          () -> {
            dismiss.run();
            selecting = true;
            selected.clear();
            render();
          },
          () -> {
            dismiss.run();
            displayMenu();
          }
        });

    holder[0] =
        new PrivacyDialogBuilder(this)
            .setTitle("סינון ותצוגה")
            .setView(scroll)
            .setNegativeButton("סגירה", null)
            .create();
    holder[0].show();
  }

  private void addChoiceSection(
      LinearLayout parent,
      String headingText,
      String[] labels,
      boolean[] activeStates,
      Runnable[] actions) {
    TextView heading = label(headingText, 13, muted, true);
    heading.setPadding(dp(4), dp(10), dp(4), dp(6));
    parent.addView(heading);
    LinearLayout row = null;
    for (int i = 0; i < labels.length; i++) {
      if (i % 2 == 0) {
        row = row();
        parent.addView(row);
      }
      boolean active = activeStates[i];
      TextView chip = label(labels[i], 14, active ? Color.WHITE : ink, active);
      chip.setGravity(Gravity.CENTER);
      chip.setMaxLines(2);
      chip.setEllipsize(TextUtils.TruncateAt.END);
      chip.setMinimumHeight(dp(48));
      chip.setPadding(dp(10), dp(8), dp(10), dp(8));
      chip.setBackground(
          GlassStyle.button(
              dp(16), active ? accent : (card & 0x00ffffff) | 0xf2000000, active));
      Runnable action = actions[i];
      chip.setFocusable(true);
      chip.setSelected(active);
      chip.setOnClickListener(
          v -> {
            feedback(v);
            action.run();
          });
      pressAnimation(chip);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
      lp.setMargins(dp(4), dp(4), dp(4), dp(4));
      row.addView(chip, lp);
    }
    if (labels.length % 2 != 0 && row != null) {
      LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0, 1, 1);
      spacer.setMargins(dp(4), dp(4), dp(4), dp(4));
      row.addView(new View(this), spacer);
    }
  }

  boolean selectingForGrid() {
    return selecting;
  }

  Media gridMedia(int position) {
    return position >= 0
            && position < timelineItems.size()
            && timelineItems.get(position) instanceof Media
        ? (Media) timelineItems.get(position)
        : null;
  }

  int gridPosition(Media media) {
    for (int i = 0; i < timelineItems.size(); i++) {
      Media m = gridMedia(i);
      if (m != null && m.uri.equals(media.uri)) return i;
    }
    return -1;
  }

  void applyGridDensity(int columns) {
    rememberPosition();
    viewMode = "photos";
    grouping = columns >= 15 ? "years" : columns >= 9 ? "months" : "days";
    prefs
        .edit()
        .putInt("columns", columns)
        .putString("galleryViewMode", viewMode)
        .putString("gridGrouping", grouping)
        .apply();
    updateTimeline();
    lastScreenKey = screenKey();
  }

  void focusDenseMedia(Media media) {
    applyGridDensity(5);
    int index = gridPosition(media);
    if (index >= 0)
      ((GridLayoutManager) timeline.getLayoutManager()).scrollToPositionWithOffset(index, dp(8));
  }

  static long itemId(String key) {
    long hash = 0xcbf29ce484222325L;
    for (int i = 0; i < key.length(); i++) {
      hash ^= key.charAt(i);
      hash *= 0x100000001b3L;
    }
    return hash;
  }

  TextView galleryChip(String label, boolean active) {
    TextView chip = this.label(label, 13, active ? accent : muted, active);
    chip.setGravity(Gravity.CENTER);
    chip.setPadding(dp(16), dp(8), dp(16), dp(8));
    chip.setMinHeight(dp(48));
    chip.setFocusable(true);
    chip.setSelected(active);
    chip.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(0x226d52c7),
            rounded(active ? card : Color.TRANSPARENT, 20),
            null));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.setMargins(0, 0, dp(4), 0);
    chip.setLayoutParams(lp);
    return chip;
  }

  void setQuickFilter(int value) {
    filter = Math.max(0, Math.min(3, value));
    selected.clear();
    selecting = false;
    render();
  }

  int toggleDateGroup(String heading) {
    java.util.List<Media> group = dateGroups.getOrDefault(heading, new ArrayList<>());
    boolean all =
        !group.isEmpty() && group.stream().allMatch(m -> selected.contains(m.uri.toString()));
    if (group.isEmpty()) return selected.size();
    for (Media m : group)
      if (all) selected.remove(m.uri.toString());
      else selected.add(m.uri.toString());
    selecting = true;
    render();
    return selected.size();
  }

  boolean dateGroupSelected(String heading) {
    java.util.List<Media> group = dateGroups.get(heading);
    return group != null
        && !group.isEmpty()
        && group.stream().allMatch(m -> selected.contains(m.uri.toString()));
  }

  int nearestDatePosition(long date) {
    int best = -1;
    long distance = Long.MAX_VALUE;
    for (int i = 0; i < timelineItems.size(); i++)
      if (timelineItems.get(i) instanceof Media) {
        Media m = (Media) timelineItems.get(i);
        long difference = Math.abs(m.date - date);
        if (difference < distance) {
          distance = difference;
          best = i;
        }
      }
    if (best < 0) return -1;
    while (best > 0 && !(timelineItems.get(best) instanceof String)) best--;
    return best;
  }

  void dateJumpDialog() {
    if (visible.isEmpty()) {
      message("קפיצה לתאריך", "אין תמונות באוסף או במסנן הנוכחי");
      return;
    }
    Calendar initial = Calendar.getInstance();
    initial.setTimeInMillis(visible.get(0).date);
    DatePickerDialog dialog =
        new DatePickerDialog(
            this,
            (picker, year, month, day) -> {
              Calendar target = Calendar.getInstance();
              target.clear();
              target.set(year, month, day, 12, 0);
              if (!viewMode.equals("photos")) {
                viewMode = "photos";
                prefs.edit().putString("galleryViewMode", viewMode).apply();
                render();
              }
              int position = nearestDatePosition(target.getTimeInMillis());
              if (position >= 0 && timeline != null)
                ((GridLayoutManager) timeline.getLayoutManager())
                    .scrollToPositionWithOffset(position, 0);
            },
            initial.get(Calendar.YEAR),
            initial.get(Calendar.MONTH),
            initial.get(Calendar.DAY_OF_MONTH));
    dialog.setTitle("קפיצה לתמונה הקרובה לתאריך");
    AppPrivacy.apply(dialog.getWindow(), this);
    dialog.show();
  }

  String dateHeading(long time) {
    Date date = new Date(time);
    if (grouping.equals("years")) return new SimpleDateFormat("yyyy", Locale.ROOT).format(date);
    if (grouping.equals("months"))
      return new SimpleDateFormat("MMMM yyyy", new Locale("he")).format(date);
    Calendar today = Calendar.getInstance(), then = Calendar.getInstance();
    then.setTimeInMillis(time);
    if (today.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        && today.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) return "היום";
    today.add(Calendar.DAY_OF_YEAR, -1);
    if (today.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        && today.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) return "אתמול";
    return new SimpleDateFormat("d בMMMM yyyy", new Locale("he")).format(date);
  }

  void openOverviewDate(long date) {
    viewMode = viewMode.equals("years") ? "months" : "photos";
    prefs.edit().putString("galleryViewMode", viewMode).apply();
    grouping = "days";
    prefs.edit().putString("gridGrouping", grouping).apply();
    if (viewMode.equals("photos") && prefs.getInt("columns", 3) > 5)
      prefs.edit().putInt("columns", 5).apply();
    render();
    int position =
        timeline.getAdapter() instanceof CalendarOverview
            ? ((CalendarOverview) timeline.getAdapter()).nearest(date)
            : nearestDatePosition(date);
    if (position >= 0)
      ((GridLayoutManager) timeline.getLayoutManager()).scrollToPositionWithOffset(position, 0);
  }

  void updateTimeline() {
    visible = filtered();
    if (!viewMode.equals("photos") && !selecting && timeline != null) {
      timelineItems.clear();
      dateGroups.clear();
      GridLayoutManager layout = (GridLayoutManager) timeline.getLayoutManager();
      layout.setSpanSizeLookup(
          new GridLayoutManager.SpanSizeLookup() {
            public int getSpanSize(int p) {
              return p == 0 && galleryChrome != null ? 2 : 1;
            }
          });
      layout.setSpanCount(2);
      timeline.setAdapter(new CalendarOverview(this, visible, viewMode.equals("years")));
      if (status != null)
        status.setText(
            (viewMode.equals("years") ? "תצוגת שנים" : "תצוגת חודשים")
                + " · צבוט להתקרבות או התרחקות");
      return;
    }
    if (timeline != null) {
      GridLayoutManager layout = (GridLayoutManager) timeline.getLayoutManager();
      layout.setSpanCount(prefs.getInt("columns", 3));
      layout.setSpanSizeLookup(
          new GridLayoutManager.SpanSizeLookup() {
            public int getSpanSize(int p) {
              return timelineItems.get(p) instanceof Media ? 1 : layout.getSpanCount();
            }
          });
      if (timeline.getAdapter() != timelineAdapter) timeline.setAdapter(timelineAdapter);
    }
    timelineItems.clear();
    if (galleryChrome != null) timelineItems.add(galleryChrome);
    dateGroups.clear();
    String last = "";
    for (Media m : visible) {
      String h = dateHeading(m.date);
      dateGroups.computeIfAbsent(h, k -> new ArrayList<>()).add(m);
      if (!h.equals(last)) {
        if (selecting || (!grouping.equals("continuous") && !collection.equals("semantic")))
          timelineItems.add(h);
        last = h;
      }
      timelineItems.add(m);
    }
    if (visible.isEmpty() && !media.isEmpty()) timelineItems.add("לא נמצאו פריטים באוסף הזה");
    if (timelineAdapter != null) timelineAdapter.notifyDataSetChanged();
    if (status != null)
      status.setText(
          visible.size()
              + " פריטים · "
              + new String[] {"במכשיר", "תמונות", "סרטונים", "מועדפים"}
                  [Math.max(0, Math.min(3, filter))]
              + (prefs.getInt("columns", 3) >= 15
                  ? " · שנים"
                  : prefs.getInt("columns", 3) >= 9 ? " · חודשים" : ""));
  }

  static final class ThumbnailTicket {
    final android.os.CancellationSignal cancel = new android.os.CancellationSignal();
  }

  void cancelThumbnails(View view) {
    if (view.getTag() instanceof ThumbnailTicket) ((ThumbnailTicket) view.getTag()).cancel.cancel();
    if (view instanceof android.view.ViewGroup) {
      android.view.ViewGroup group = (android.view.ViewGroup) view;
      for (int i = 0; i < group.getChildCount(); i++) cancelThumbnails(group.getChildAt(i));
    }
  }

  void cacheThumbnail(String key, Bitmap bitmap) {
    synchronized (cache) {
      Bitmap previous = cache.get(key);
      if (previous == null
          || Math.max(previous.getWidth(), previous.getHeight())
              < Math.max(bitmap.getWidth(), bitmap.getHeight())) cache.put(key, bitmap);
    }
  }

  void thumbnail(ImageView image, Media media, int size) {
    if (image.getTag() instanceof ThumbnailTicket)
      ((ThumbnailTicket) image.getTag()).cancel.cancel();
    ThumbnailTicket ticket = new ThumbnailTicket();
    image.setTag(ticket);
    image.setImageDrawable(null);
    image.setBackgroundColor(card);
    String key = media.uri.toString();
    Bitmap cached = cache.get(key);
    if (cached != null) {
      image.setImageBitmap(cached);
      if (Math.max(cached.getWidth(), cached.getHeight()) >= size
          || (media.width > 0
              && media.height > 0
              && Math.max(media.width, media.height)
                  <= Math.max(cached.getWidth(), cached.getHeight()))) return;
    }
    thumbs.execute(
        () -> {
          if (ticket.cancel.isCanceled()) return;
          try {
            Bitmap bitmap =
                getContentResolver()
                    .loadThumbnail(media.uri, new android.util.Size(size, size), ticket.cancel);
            if (ticket.cancel.isCanceled()) return;
            cacheThumbnail(key, bitmap);
            runOnUiThread(
                () -> {
                  if (!destroyed && !ticket.cancel.isCanceled() && image.getTag() == ticket)
                    image.setImageBitmap(bitmap);
                });
          } catch (Exception ignored) {
          }
        });
  }

  final class TileHolder extends RecyclerView.ViewHolder {
    TileHolder(View v) {
      super(v);
    }
  }

  final class TimelineAdapter extends RecyclerView.Adapter<TileHolder> {
    TimelineAdapter() {
      setHasStableIds(true);
    }

    @Override
    public long getItemId(int p) {
      Object item = timelineItems.get(p);
      return item instanceof Media
          ? itemId("media:" + ((Media) item).uri)
          : item instanceof String ? itemId("date:" + item + ":" + p) : Long.MIN_VALUE;
    }

    @Override
    public int getItemViewType(int p) {
      return timelineItems.get(p) instanceof View
          ? 2
          : timelineItems.get(p) instanceof String ? 0 : 1;
    }

    @Override
    public TileHolder onCreateViewHolder(android.view.ViewGroup p, int type) {
      if (type == 2) {
        FrameLayout header = new FrameLayout(ModernActivity.this);
        header.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        return new TileHolder(header);
      }
      if (type == 0) {
        TextView text = label("", 16, ink, true);
        text.setPadding(dp(14), dp(6), dp(14), dp(5));
        text.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        return new TileHolder(text);
      }
      FrameLayout tile = new SquareTile(ModernActivity.this);
      int side =
          (getResources().getDisplayMetrics().widthPixels - dp(4)) / prefs.getInt("columns", 3);
      RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, side);
      lp.setMargins(0, 0, dp(1), dp(1));
      tile.setLayoutParams(lp);
      return new TileHolder(tile);
    }

    @Override
    public void onBindViewHolder(TileHolder holder, int p) {
      GalleryGrid.resetCell(holder.itemView);
      Object item = timelineItems.get(p);
      if (item instanceof View) {
        FrameLayout holderRoot = (FrameLayout) holder.itemView;
        holderRoot.removeAllViews();
        View chrome = (View) item;
        if (chrome.getParent() instanceof android.view.ViewGroup)
          ((android.view.ViewGroup) chrome.getParent()).removeView(chrome);
        holderRoot.addView(chrome, new FrameLayout.LayoutParams(-1, -2));
        return;
      }
      if (item instanceof String) {
        String heading = (String) item;
        holder.itemView.setTag("date:" + heading + ":" + p);
        TextView label = (TextView) holder.itemView;
        label.setText(
            heading
                + (selecting
                    ? (dateGroupSelected(heading) ? " · בטל בחירה" : " · בחר קבוצה")
                    : ""));
        label.setMinHeight(dp(selecting ? 48 : 36));
        label.setFocusable(true);
        label.setTextColor(selecting ? accent : ink);
        label.setContentDescription(heading + " · בחירת כל הפריטים בקבוצה או ביטול בחירתם");
        label.setOnClickListener(v -> toggleDateGroup(heading));
        label.setOnLongClickListener(
            v -> {
              toggleDateGroup(heading);
              return true;
            });
        return;
      }
      Media m = (Media) item;
      FrameLayout tile = (FrameLayout) holder.itemView;
      tile.setTag("media:" + m.uri);
      cancelThumbnails(tile);
      tile.removeAllViews();
      boolean checked = selected.contains(m.uri.toString());
      ImageView photo = new ImageView(ModernActivity.this);
      photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
      FrameLayout.LayoutParams imageLp = new FrameLayout.LayoutParams(-1, -1);
      if (checked) imageLp.setMargins(dp(5), dp(5), dp(5), dp(5));
      tile.setBackground(rounded(accent, 6));
      tile.addView(photo, imageLp);
      thumbnail(photo, m, prefs.getInt("columns", 3) >= 9 ? 96 : 360);
      if (m.video() && prefs.getInt("columns", 3) < 9) {
        TextView duration =
            label(
                m.duration > 0
                    ? String.format(
                        Locale.ROOT, "%d:%02d", m.duration / 60000, (m.duration / 1000) % 60)
                    : "וידאו",
                11,
                Color.WHITE,
                true);
        duration.setPadding(dp(6), dp(2), dp(6), dp(2));
        duration.setBackground(rounded(0x9e000000, 10));
        FrameLayout.LayoutParams durationLp =
            new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        durationLp.setMargins(dp(5), dp(5), dp(5), dp(5));
        tile.addView(duration, durationLp);
      }
      if (favorites.contains(m.uri.toString()) && !selecting && prefs.getInt("columns", 3) < 9) {
        ImageView heart = new ImageView(ModernActivity.this);
        heart.setImageDrawable(new GalleryIcons("heartFilled", 0xffff7aa8));
        heart.setPadding(dp(3), dp(3), dp(3), dp(3));
        heart.setBackground(rounded(0x66000000, 12));
        FrameLayout.LayoutParams h =
            new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.BOTTOM | Gravity.START);
        h.setMargins(dp(6), dp(6), dp(6), dp(6));
        tile.addView(heart, h);
      }
      if (selecting) {
        ImageView tick = new ImageView(ModernActivity.this);
        tick.setPadding(dp(4), dp(4), dp(4), dp(4));
        tick.setImageDrawable(new GalleryIcons(checked ? "check" : "select", Color.WHITE));
        tick.setBackground(rounded(checked ? accent : 0x55000000, 30));
        FrameLayout.LayoutParams pos =
            new FrameLayout.LayoutParams(dp(27), dp(27), Gravity.TOP | Gravity.END);
        pos.setMargins(dp(7), dp(7), dp(7), dp(7));
        tile.addView(tick, pos);
      }
      pressAnimation(tile);
      tile.setContentDescription(m.name + (checked ? " נבחר" : ""));
      tile.setOnClickListener(
          v -> {
            if (selecting) {
              feedback(v);
              toggle(m);
            } else if (prefs.getInt("columns", 3) >= 9) focusDenseMedia(m);
            else viewer(m);
          });
      tile.setOnLongClickListener(
          v -> {
            feedback(v);
            selecting = true;
            toggle(m);
            render();
            return true;
          });
    }

    @Override
    public void onViewRecycled(TileHolder holder) {
      GalleryGrid.resetCell(holder.itemView);
      cancelThumbnails(holder.itemView);
      super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
      return timelineItems.size();
    }
  }

  void toggle(Media m) {
    String key = m.uri.toString();
    if (!selected.add(key)) selected.remove(key);
    if (title != null) title.setText(selected.size() + " נבחרו");
    if (timelineAdapter != null) timelineAdapter.notifyDataSetChanged();
    updateSelectionBar();
  }

  void updateSelectionBar() {
    if (selectionBar == null) return;
    selectionBar.removeAllViews();
    selectionBar.setVisibility(selecting ? View.VISIBLE : View.GONE);
    if (!selecting) return;
    selectionBar.setBackground(GlassStyle.surface(dp(24), floatingSurface(), false));
    if (selectionBar.getLayoutParams() instanceof LinearLayout.LayoutParams lp) {
      lp.setMargins(dp(12), dp(4), dp(12), dp(8));
      selectionBar.setLayoutParams(lp);
    }
    addTool(
        selectionBar,
        "select",
        !visible.isEmpty() && visible.stream().allMatch(m -> selected.contains(m.uri.toString()))
            ? "בטל"
            : "הכול",
        this::toggleVisibleSelection);
    addTool(selectionBar, "share", "שיתוף", () -> share(new ArrayList<>(selected)));
    addTool(selectionBar, "plus", "לאלבום", () -> chooseAlbum(new ArrayList<>(selected)));
    addTool(selectionBar, "trash", "מחיקה", () -> trash(new ArrayList<>(selected)));
    addTool(selectionBar, "more", "עוד", this::selectionMore);
  }

  int toggleVisibleSelection() {
    boolean all =
        !visible.isEmpty() && visible.stream().allMatch(m -> selected.contains(m.uri.toString()));
    for (Media m : visible)
      if (all) selected.remove(m.uri.toString());
      else selected.add(m.uri.toString());
    title.setText(selected.size() + " נבחרו");
    timelineAdapter.notifyDataSetChanged();
    updateSelectionBar();
    return selected.size();
  }

  void addTool(LinearLayout parent, String icon, String caption, Runnable click) {
    LinearLayout tool = column();
    tool.setGravity(Gravity.CENTER);
    tool.addView(icon(icon, ink, 23));
    TextView label = label(caption, 11, ink, false);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
    lp.topMargin = dp(6);
    tool.addView(label, lp);
    tool.setPadding(0, dp(8), 0, dp(8));
    tool.setMinimumHeight(dp(52));
    tool.setContentDescription(caption);
    tool.setFocusable(true);
    tool.setOnClickListener(v -> click.run());
    parent.addView(tool, new LinearLayout.LayoutParams(0, -2, 1));
  }

  void selectionMore() {
    new PrivacyDialogBuilder(this)
        .setItems(
            new String[] {
              "הוסף למועדפים",
              collection.equals("archive") ? "הוצא מארכיון" : "העבר לארכיון",
              "הסר מהאלבום האישי",
              "צור קולאז׳"
            },
            (d, n) -> {
              if (selected.isEmpty()) return;
              if (n == 3) {
                startCollage();
                return;
              }
              if (n == 0) {
                favorites.addAll(selected);
                prefs.edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
              } else if (n == 1) {
                if (collection.equals("archive")) archived.removeAll(selected);
                else archived.addAll(selected);
                prefs.edit().putStringSet("archive", new HashSet<>(archived)).apply();
              } else {
                if (customAlbum.isEmpty()) {
                  message("אלבום אישי", "פתח אלבום אישי כדי להסיר ממנו פריטים");
                  return;
                }
                removeFromAlbum(customAlbum, selected);
              }
              selected.clear();
              selecting = false;
              render();
            })
        .show();
  }

  void share(ArrayList<String> ids) {
    if (ids.isEmpty()) {
      message("בחירת פריטים", "בחר לפחות פריט אחד");
      return;
    }
    ArrayList<Uri> uris = new ArrayList<>();
    for (String id : ids) uris.add(Uri.parse(id));
    Intent send =
        new Intent(ids.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE)
            .setType("*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
    ClipData clip = ClipData.newRawUri("Lume", uris.get(0));
    for (int i = 1; i < uris.size(); i++) clip.addItem(new ClipData.Item(uris.get(i)));
    send.setClipData(clip);
    if (ids.size() == 1) send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
    else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
    startActivity(Intent.createChooser(send, "שיתוף מדיה"));
  }

  void trash(ArrayList<String> ids) {
    if (ids.isEmpty()) return;
    recycle.request(MediaRecycle.Action.TRASH, ids);
  }

  @Override
  void trashScreen() {
    recycle.show();
  }

  void mediaOperationCompleted() {
    selected.clear();
    selecting = false;
  }

  @Override
  LinearLayout scroll() {
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    if (floatingChrome) {
      scroll.setClipToPadding(false);
      scroll.setPadding(0, dp(HEADER_HEIGHT), 0, dockClearance());
    }
    LinearLayout content = column();
    scroll.addView(content);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
    return content;
  }

  @Override
  void albums() {
    LinearLayout c = scroll();
    c.setPadding(dp(12), dp(4), dp(12), dp(16));
    if (prefs.getBoolean("collectionPinned", true)) drawPinnedCollections(c);
    if (prefs.getBoolean("collectionFolders", true)) drawDeviceFolders(c);
    if (prefs.getBoolean("collectionAlbums", true)) drawPersonalAlbums(c);
    if (prefs.getBoolean("collectionSmart", true)) drawSmartCollections(c);
    if (prefs.getBoolean("memoriesCollections", true)) drawMemories(c);
    if (prefs.getBoolean("collectionAI", true)) drawAiBanner(c);
    if (prefs.getBoolean("collectionCreate", true))
      action(c, "יצירת קולאז׳ · 2–6 תמונות", this::beginCollageSelection);
    if (prefs.getBoolean("collectionUtilities", true)) drawMediaUtilities(c);
    else action(c, "הכספת", () -> startActivity(new Intent(this, VaultActivity.class)));
  }

  void drawAiBanner(LinearLayout c) {
    LinearLayout smart = row();
    smart.setPadding(dp(16), dp(14), dp(16), dp(14));
    GradientDrawable glow =
        new GradientDrawable(
            GradientDrawable.Orientation.RIGHT_LEFT,
            prefs.getBoolean("light", true)
                ? new int[] {0xffeee8fb, 0xffe6f6f8}
                : new int[] {0xff302743, 0xff18313b});
    glow.setCornerRadius(dp(22));
    smart.setBackground(glow);
    ImageView emblem = new ImageView(this);
    emblem.setImageDrawable(new BrandMark(getResources()));
    smart.addView(emblem, new LinearLayout.LayoutParams(dp(40), dp(40)));
    LinearLayout words = column();
    words.addView(label("Lume AI", 18, ink, true));
    TextView supporting =
        label(
            ai == null
                ? "כלים חכמים במכשיר"
                : ai.installedSummary().replace("Lume AI · ", "").replace("Lume AI ", ""),
            12,
            muted,
            false);
    supporting.setMaxLines(2);
    LinearLayout.LayoutParams wordsLp = new LinearLayout.LayoutParams(0, -2, 1);
    wordsLp.setMargins(dp(12), 0, dp(12), 0);
    words.addView(supporting);
    smart.addView(words, wordsLp);
    smart.addView(icon("clean", accent, 23));
    smart.setOnClickListener(
        v -> {
          feedback(v);
          if (ai != null) ai.showManager();
        });
    pressAnimation(smart);
    LinearLayout.LayoutParams smartLp = new LinearLayout.LayoutParams(-1, -2);
    smartLp.setMargins(dp(4), dp(12), dp(4), dp(4));
    c.addView(smart, smartLp);
  }

  void drawPersonalAlbums(LinearLayout c) {
    LinearLayout heading = row();
    TextView personal = label("האלבומים שלי", 22, ink, true);
    heading.addView(personal, new LinearLayout.LayoutParams(0, -2, 1));
    heading.addView(iconButton("plus", "צור אלבום אישי", () -> newAlbum(Collections.emptyList())));
    LinearLayout.LayoutParams headingLp = new LinearLayout.LayoutParams(-1, -2);
    headingLp.topMargin = dp(18);
    c.addView(heading, headingLp);
    int columns = albumColumns();
    JSONArray albums = personalAlbums();
    LinearLayout pair = null;
    int cells = 0;
    for (int i = 0; i < albums.length(); i++) {
      JSONObject item = albums.optJSONObject(i);
      if (item == null || item.has("kind")) continue;
      if (cells % columns == 0) {
        pair = row();
        pair.setGravity(Gravity.TOP);
        c.addView(pair);
      }
      String name = item.optString("name");
      Set<String> ids = albumMembers(name);
      Media cover = null;
      int count = 0;
      for (Media m : media)
        if (ids.contains(m.uri.toString())) {
          count++;
          if (cover == null || m.uri.toString().equals(item.optString("cover"))) cover = m;
        }
      albumCard(pair, name, count, cover, () -> openNamedAlbum(name));
      cells++;
    }
    while (cells % columns != 0) {
      pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
      cells++;
    }
    if (cells == 0) {
      TextView empty = label("אלבומים אישיים שתיצור יופיעו כאן.", 13, muted, false);
      empty.setPadding(0, dp(2), 0, dp(14));
      c.addView(empty);
    }
  }

  void drawDeviceFolders(LinearLayout c) {
    TextView folders = label("במכשיר הזה", 22, ink, true);
    folders.setPadding(0, dp(18), 0, dp(12));
    c.addView(folders);
    LinkedHashMap<String, ArrayList<Media>> paths = new LinkedHashMap<>();
    for (Media m : media)
      paths.computeIfAbsent(m.path == null ? "" : m.path, k -> new ArrayList<>()).add(m);
    int columns = albumColumns();
    int cells = 0;
    LinearLayout pair = null;
    for (var entry : paths.entrySet()) {
      if (cells % columns == 0) {
        pair = row();
        pair.setGravity(Gravity.TOP);
        c.addView(pair);
      }
      String path = entry.getKey();
      String[] pieces = path.split("/");
      String name = pieces.length == 0 ? "מדיה" : pieces[pieces.length - 1];
      if (name.equalsIgnoreCase("Camera")) name = "מצלמה";
      else if (name.equalsIgnoreCase("Screenshots")) name = "צילומי מסך";
      else if (name.equalsIgnoreCase("Luma") || name.equalsIgnoreCase("Lume"))
        name = "Lume Gallery";
      albumCard(
          pair,
          name,
          entry.getValue().size(),
          entry.getValue().get(0),
          () -> {
            filter = 0;
            album = path;
            customAlbum = "";
            collection = "";
            tab = "media";
            search = "";
            render();
          });
      cells++;
    }
    while (cells % columns != 0) {
      pair.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
      cells++;
    }
    if (cells == 0) c.addView(text("אפשר גישה לתמונות כדי להציג את תיקיות המכשיר.", 13));
  }

  void drawMediaUtilities(LinearLayout c) {
    section(c, "סוגי מדיה");
    LinearLayout types = utilityGroup(c);
    utilityRow(types, "sound", "מוזיקה", -1, this::showMusicLibrary);
    if (lastAudioMedia != null) utilityRow(types, "play", "מתנגן עכשיו", -1, () -> openAudioPlayer(null, 0));
    utilityRow(types, "video", "סרטונים", countKind("video"), () -> openCollection("videos"));
    utilityRow(
        types,
        "screenshot",
        "צילומי מסך",
        countKind("screenshot"),
        () -> openCollection("screenshots"));
    utilityRow(
        types, "folder", "WhatsApp", countKind("whatsapp"), () -> openCollection("whatsapp"));

    section(c, "ניהול הגלריה");
    LinearLayout tools = utilityGroup(c);
    utilityRow(tools, "archive", "ארכיון", archived.size(), () -> openCollection("archive"));
    utilityRow(
        tools, "lock", "הכספת", -1, () -> startActivity(new Intent(this, VaultActivity.class)));
    utilityRow(
        tools,
        "clean",
        "ניקוי חכם",
        -1,
        () -> {
          tab = "rules";
          render();
        });
    utilityRow(tools, "trash", "סל שחזור", -1, this::trashScreen);
  }

  private LinearLayout utilityGroup(LinearLayout parent) {
    LinearLayout group = column();
    group.setBackground(GlassStyle.surface(dp(22), (card & 0x00ffffff) | 0xf2000000, false));
    group.setClipToOutline(true);
    parent.addView(group, new LinearLayout.LayoutParams(-1, -2));
    return group;
  }

  private void utilityRow(
      LinearLayout group, String glyph, String name, int count, Runnable click) {
    if (group.getChildCount() > 0) {
      View line = new View(this);
      line.setBackgroundColor((muted & 0x00ffffff) | 0x22000000);
      LinearLayout.LayoutParams divider = new LinearLayout.LayoutParams(-1, dp(1));
      divider.setMargins(dp(14), 0, dp(14), 0);
      group.addView(line, divider);
    }
    LinearLayout entry = row();
    entry.setMinimumHeight(dp(52));
    entry.setPadding(dp(14), dp(6), dp(14), dp(6));
    entry.addView(icon(glyph, accent, 22));
    LinearLayout.LayoutParams caption = new LinearLayout.LayoutParams(0, -2, 1);
    caption.setMargins(dp(10), 0, dp(10), 0);
    entry.addView(label(name, 15, ink, true), caption);
    if (count >= 0) entry.addView(label(String.valueOf(count), 13, muted, false));
    entry.addView(icon("chevron", muted, 18));
    entry.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(0x226d52c7), null, new ColorDrawable(Color.WHITE)));
    entry.setFocusable(true);
    entry.setOnClickListener(v -> click.run());
    pressAnimation(entry);
    group.addView(entry, new LinearLayout.LayoutParams(-1, -2));
  }

  private static final String[][] PINNED = {
    {"favorites", "מועדפים", "heart"},
    {"people", "אנשים", "people"},
    {"places", "מקומות", "place"},
    {"screenshots", "צילומי מסך", "screenshot"},
    {"videos", "סרטונים", "video"},
    {"recent", "השבוע האחרון", "clock"},
    {"archive", "ארכיון", "archive"},
    {"trash", "סל שחזור", "trash"},
    {"collage", "קולאז׳", "edit"}
  };

  ArrayList<String> pinnedCollections() {
    Set<String> saved =
        prefs.getStringSet(
            "pinnedCollections", new HashSet<>(Arrays.asList("favorites", "people", "places")));
    ArrayList<String> keys = new ArrayList<>();
    for (String[] item : PINNED) if (saved.contains(item[0]) && keys.size() < 6) keys.add(item[0]);
    if (keys.isEmpty()) keys.addAll(Arrays.asList("favorites", "people", "places"));
    return keys;
  }

  void openPinned(String key) {
    if (key.equals("people")) peoplePlaces.open("person");
    else if (key.equals("places")) peoplePlaces.open("place");
    else if (key.equals("trash")) trashScreen();
    else if (key.equals("collage")) beginCollageSelection();
    else openCollection(key.equals("recent") ? "memory:week" : key);
  }

  void drawPinnedCollections(LinearLayout c) {
    LinearLayout heading = row();
    heading.addView(label("המוצמדים שלי", 20, ink, true), new LinearLayout.LayoutParams(0, -2, 1));
    heading.addView(iconButton("edit", "התאמת קיצורים מוצמדים", this::editPinnedCollections));
    c.addView(heading);
    Set<String> active = new HashSet<>(pinnedCollections());
    LinearLayout cards = null;
    int count = 0, columns = albumColumns();
    for (String[] item : PINNED) {
      if (!active.contains(item[0])) continue;
      if (count % columns == 0) {
        cards = row();
        cards.setGravity(Gravity.TOP);
        c.addView(cards);
      }
      String key = item[0];
      Media cover = null;
      int size = 0;
      long weekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
      for (Media m : media) {
        String uri = m.uri.toString();
        boolean isArchived = archived.contains(uri);
        boolean included =
            key.equals("archive")
                ? isArchived
                : !isArchived
                    && switch (key) {
                      case "favorites" -> favorites.contains(uri);
                      case "recent" -> m.date >= weekAgo;
                      case "screenshots" -> screenshot(m);
                      case "videos" -> m.video();
                      default -> false;
                    };
        if (!included) continue;
        if (cover == null) cover = m;
        size++;
      }
      albumCard(cards, item[1], size == 0 ? -1 : size, cover, item[2], () -> openPinned(key));
      count++;
    }
    while (count % columns != 0) {
      cards.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
      count++;
    }
  }

  void editPinnedCollections() {
    Set<String> selectedPins = new HashSet<>(pinnedCollections());
    String[] names = new String[PINNED.length];
    boolean[] checks = new boolean[PINNED.length];
    for (int i = 0; i < PINNED.length; i++) {
      names[i] = PINNED[i][1];
      checks[i] = selectedPins.contains(PINNED[i][0]);
    }
    AlertDialog dialog =
        new PrivacyDialogBuilder(this)
            .setTitle("בחר עד שישה קיצורים")
            .setMultiChoiceItems(
                names,
                checks,
                (d, index, on) -> {
                  if (on && selectedPins.size() >= 6) {
                    ((AlertDialog) d).getListView().setItemChecked(index, false);
                    Toast.makeText(this, "אפשר להצמיד עד שישה קיצורים", Toast.LENGTH_SHORT).show();
                    return;
                  }
                  if (on) selectedPins.add(PINNED[index][0]);
                  else selectedPins.remove(PINNED[index][0]);
                })
            .setNegativeButton("ביטול", null)
            .setPositiveButton("שמור", null)
            .create();
    dialog.setOnShowListener(
        v ->
            dialog
                .getButton(DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(
                    w -> {
                      if (selectedPins.isEmpty()) {
                        Toast.makeText(this, "בחר לפחות קיצור אחד", Toast.LENGTH_SHORT).show();
                        return;
                      }
                      prefs
                          .edit()
                          .putStringSet("pinnedCollections", new HashSet<>(selectedPins))
                          .apply();
                      dialog.dismiss();
                      render();
                    }));
    dialog.show();
  }

  void drawMemories(LinearLayout parent) {
    if (!prefs.getBoolean("showMemories", true)) return;
    ArrayList<MemoryCollections.Memory> memories =
        MemoryCollections.build(media, archived, System.currentTimeMillis());
    if (memories.isEmpty()) return;
    TextView title = label("רגעים מהספרייה", 18, ink, true);
    title.setPadding(dp(16), dp(8), dp(16), dp(8));
    parent.addView(title);
    HorizontalScrollView scroll = new HorizontalScrollView(this);
    scroll.setHorizontalScrollBarEnabled(false);
    scroll.setContentDescription("זיכרונות לפי תאריכים");
    LinearLayout cards = row();
    cards.setPadding(dp(12), 0, dp(12), dp(10));
    for (var memory : memories) {
      FrameLayout card = new FrameLayout(this);
      card.setBackground(rounded(this.card, 22));
      card.setClipToOutline(true);
      ImageView image = new ImageView(this);
      image.setScaleType(ImageView.ScaleType.CENTER_CROP);
      card.addView(image, new FrameLayout.LayoutParams(-1, -1));
      thumbnail(image, memory.items.get(0), 360);
      View shade = new View(this);
      shade.setBackground(
          new GradientDrawable(
              GradientDrawable.Orientation.TOP_BOTTOM, new int[] {Color.TRANSPARENT, 0xe6000000}));
      card.addView(shade, new FrameLayout.LayoutParams(-1, -1));
      TextView text =
          label(memory.title + "\n" + memory.items.size() + " פריטים", 14, Color.WHITE, true);
      text.setPadding(dp(12), dp(8), dp(12), dp(10));
      card.addView(text, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
      card.setContentDescription(memory.title + " · " + memory.items.size() + " פריטים");
      card.setFocusable(true);
      card.setOnClickListener(v -> openCollection("memory:" + memory.id));
      pressAnimation(card);
      LinearLayout.LayoutParams lp =
          new LinearLayout.LayoutParams(
              memories.size() == 1
                  ? getResources().getDisplayMetrics().widthPixels - dp(32)
                  : dp(158),
              dp(104));
      lp.setMargins(dp(4), 0, dp(4), 0);
      cards.addView(card, lp);
    }
    scroll.addView(cards);
    parent.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
  }

  void beginCollageSelection() {
    tab = "media";
    album = "";
    collection = "";
    customAlbum = "";
    search = "";
    filter = 1;
    selected.clear();
    selecting = true;
    render();
    status.setText("בחר 2–6 תמונות, ואז עוד ← צור קולאז׳");
  }

  void startCollage() {
    if (selected.size() < 2 || selected.size() > 6) {
      message("קולאז׳", "בחר בין 2 ל־6 תמונות. אפשר ליצור קולאז׳ דרך עוד בשורת הבחירה.");
      return;
    }
    ArrayList<Media> photos = new ArrayList<>();
    for (String uri : selected) {
      Media found = null;
      for (Media m : media)
        if (m.uri.toString().equals(uri)) {
          found = m;
          break;
        }
      if (found == null || found.video()) {
        message("קולאז׳", "הקולאז׳ דורש תמונות זמינות בלבד; סרטונים אינם נתמכים.");
        return;
      }
      photos.add(found);
    }
    if (collageStudio != null && collageStudio.isShowing()) return;
    collageStudio = new CollageStudio(this, photos);
    selected.clear();
    selecting = false;
    render();
    collageStudio.show();
  }

  int albumColumns() {
    int requested = prefs.getInt("albumColumns", 3) == 2 ? 2 : 3;
    return getResources().getConfiguration().screenWidthDp < 360
            && getResources().getConfiguration().fontScale > 1.3f
        ? 2
        : requested;
  }

  void drawSmartCollections(LinearLayout c) {
    TextView heading = label("קטגוריות חכמות", 22, ink, true);
    heading.setPadding(0, dp(22), 0, dp(6));
    c.addView(heading);
    TextView hint = label("קיבוץ משוער לפי תוכן · עיבוד מקומי", 12, muted, false);
    hint.setPadding(0, 0, 0, dp(10));
    c.addView(hint);
    Map<SmartCollections.Category, ArrayList<Media>> groups =
        SmartCollections.groups(media, ai == null ? Collections.emptyMap() : ai.cached, archived);
    int cells = 0, columns = albumColumns();
    LinearLayout row = null;
    for (var entry : groups.entrySet()) {
      if (entry.getValue().isEmpty()) continue;
      if (cells % columns == 0) {
        row = row();
        row.setGravity(Gravity.TOP);
        c.addView(row);
      }
      SmartCollections.Category category = entry.getKey();
      albumCard(
          row,
          category.title,
          entry.getValue().size(),
          entry.getValue().get(0),
          () -> openCollection("smart:" + category.id));
      cells++;
    }
    while (cells % columns != 0) {
      row.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
      cells++;
    }
    if (cells == 0)
      c.addView(
          text(
              "לאחר סריקת Lume AI יופיעו כאן תמונות לפי תוכן. הזיהוי עשוי לטעות ואפשר לצפות תמיד"
                  + " בכל הקבצים המקוריים.",
              13));
    action(
        c,
        "סרוק קטגוריות במכשיר",
        () -> {
          if (ai != null && ai.require("classify")) ai.startIndex();
        });
  }

  void compactShortcut(LinearLayout parent, String glyph, String caption, Runnable click) {
    LinearLayout cell = column();
    cell.setGravity(Gravity.CENTER);
    cell.setPadding(dp(6), dp(13), dp(6), dp(13));
    cell.setBackground(GlassStyle.button(dp(20), (card & 0x00ffffff) | 0xf2000000, false));
    FrameLayout symbol = new FrameLayout(this);
    symbol.setBackground(rounded(prefs.getBoolean("light", true) ? 0xfff1ecfb : 0xff302a44, 16));
    ImageView image = new ImageView(this);
    image.setImageDrawable(new GalleryIcons(glyph, accent));
    symbol.addView(image, new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
    cell.addView(symbol, new LinearLayout.LayoutParams(dp(44), dp(40)));
    TextView label = label(caption, 13, ink, true);
    label.setMaxLines(2);
    label.setGravity(Gravity.CENTER);
    LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
    labelLp.topMargin = dp(9);
    cell.addView(label, labelLp);
    cell.setContentDescription(caption);
    cell.setFocusable(true);
    cell.setOnClickListener(
        v -> {
          feedback(v);
          click.run();
        });
    pressAnimation(cell);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
    lp.setMargins(dp(4), 0, dp(4), dp(4));
    parent.addView(cell, lp);
  }

  int countKind(String kind) {
    int count = 0;
    for (Media m : media) {
      if (kind.equals("video") && m.video()
          || kind.equals("screenshot")
              && (m.path + " " + m.name).toLowerCase(Locale.ROOT).contains("screenshot")
          || kind.equals("whatsapp")
              && (m.path + " " + m.name).toLowerCase(Locale.ROOT).contains("whatsapp")) count++;
    }
    return count;
  }

  void shortcut(LinearLayout parent, String icon, String name, int count, Runnable click) {
    LinearLayout box = column();
    box.setPadding(dp(16), dp(16), dp(16), dp(16));
    box.setBackground(rounded(card, 20));
    box.addView(icon(icon, accent, 24));
    TextView caption = label(name, 15, ink, true);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.topMargin = dp(12);
    box.addView(caption, lp);
    if (count >= 0) {
      TextView sub = label(count + " פריטים", 12, muted, false);
      LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
      subLp.topMargin = dp(3);
      box.addView(sub, subLp);
    }
    box.setOnClickListener(v -> click.run());
    box.setFocusable(true);
    LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, -2, 1);
    bp.setMargins(dp(4), dp(5), dp(4), dp(5));
    pressAnimation(box);
    parent.addView(box, bp);
  }

  void albumCard(LinearLayout parent, String name, int count, Media cover, Runnable click) {
    albumCard(parent, name, count, cover, "albums", click);
  }

  private void albumCard(
      LinearLayout parent,
      String name,
      int count,
      Media cover,
      String fallbackIcon,
      Runnable click) {
    LinearLayout cell = column();
    FrameLayout square = new FrameLayout(this);
    square.setBackground(GlassStyle.surface(dp(18), (card & 0x00ffffff) | 0xf2000000, false));
    square.setClipToOutline(true);
    int columns = albumColumns();
    int height =
        Math.max(
            dp(64),
            (getResources().getDisplayMetrics().widthPixels - dp(24 + 10 * columns)) / columns);
    ImageView image = new ImageView(this);
    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
    square.addView(image, new FrameLayout.LayoutParams(-1, -1));
    if (cover != null) {
      thumbnail(image, cover, height);
      View scrim = new View(this);
      scrim.setBackground(
          new GradientDrawable(
              GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x00000000, 0x38000000}));
      square.addView(
          scrim, new FrameLayout.LayoutParams(-1, dp(42), Gravity.BOTTOM));
    } else {
      ImageView folder = new ImageView(this);
      folder.setImageDrawable(new GalleryIcons(fallbackIcon, accent));
      square.addView(folder, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
    }
    cell.addView(square, new LinearLayout.LayoutParams(-1, height));
    TextView label = label(name, 15, ink, true);
    label.setGravity(Gravity.CENTER);
    label.setMaxLines(2);
    label.setEllipsize(TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.topMargin = dp(10);
    cell.addView(label, lp);
    TextView sub = label(count >= 0 ? String.valueOf(count) : "", 12, muted, false);
    sub.setGravity(Gravity.CENTER);
    LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(-1, -2);
    countLp.topMargin = dp(3);
    cell.addView(sub, countLp);
    cell.setOnClickListener(v -> click.run());
    cell.setFocusable(true);
    LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
    cp.setMargins(dp(5), dp(6), dp(5), dp(12));
    pressAnimation(cell);
    parent.addView(cell, cp);
  }

  List<Media> semanticCandidates() {
    ArrayList<Media> candidates = new ArrayList<>();
    for (Media item : media) if (!archived.contains(item.uri.toString())) candidates.add(item);
    return candidates;
  }

  void showSemanticResults(Map<String, Double> results) {
    semanticScores.clear();
    semanticScores.putAll(results);
    viewMode = "photos";
    openCollection("semantic");
  }

  void searchDialog() {
    tab = "media";
    render();
    searchBox = row();
    searchBox.setPadding(dp(12), dp(3), dp(8), dp(3));
    searchBox.setBackground(GlassStyle.surface(dp(24), floatingSurface(), false));
    searchBox.addView(icon("search", muted, 22));
    EditText query = new EditText(this);
    query.setSingleLine(true);
    query.setTextColor(ink);
    query.setTextSize(16);
    query.setHintTextColor(muted);
    query.setBackgroundColor(Color.TRANSPARENT);
    query.setHint("תאריך, שם או תגית AI שאונדקסה");
    query.setText(search);
    query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
    searchBox.addView(query, new LinearLayout.LayoutParams(0, dp(48), 1));
    searchBox.addView(
        iconButton(
            "clean",
            "חיפוש חכם לפי תוכן",
            () -> {
              ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                  .hideSoftInputFromWindow(query.getWindowToken(), 0);
              if (semanticGallery != null) semanticGallery.show();
            }));
    searchBox.addView(
        iconButton(
            "close",
            "סגירת חיפוש",
            () -> {
              search = "";
              ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                  .hideSoftInputFromWindow(query.getWindowToken(), 0);
              render();
            }));
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
    lp.setMargins(dp(22), 0, dp(22), dp(8));
    if (floatingChrome && timeline != null) {
      lp.topMargin = dp(HEADER_HEIGHT);
      timeline.setPadding(
          timeline.getPaddingLeft(), 0, timeline.getPaddingRight(), timeline.getPaddingBottom());
    }
    body.addView(searchBox, 0, lp);
    query.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int a, int c, int n) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            rememberPosition();
            search = s.toString();
            lastScreenKey = screenKey();
            if (pendingSearch != null) ui.removeCallbacks(pendingSearch);
            pendingSearch =
                () -> {
                  if (tab.equals("media")) updateTimeline();
                };
            ui.postDelayed(pendingSearch, 180);
          }

          public void afterTextChanged(Editable e) {}
        });
    query.setOnEditorActionListener(
        (v, a, event) -> {
          ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
              .hideSoftInputFromWindow(query.getWindowToken(), 0);
          query.clearFocus();
          return true;
        });
    query.requestFocus();
    ui.postDelayed(
        () ->
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT),
        150);
  }

  void chooseAlbum(ArrayList<String> ids) {
    if (ids.isEmpty()) {
      message("בחירת תמונות", "בחר תמונות או סרטונים להוספה לאלבום");
      return;
    }
    JSONArray albums = personalAlbums();
    String[] names = new String[albums.length() + 1];
    names[0] = "אלבום חדש";
    for (int i = 0; i < albums.length(); i++)
      names[i + 1] = albums.optJSONObject(i).optString("name");
    new PrivacyDialogBuilder(this)
        .setTitle("הוספה לאלבום")
        .setItems(
            names,
            (d, n) -> {
              if (n == 0) newAlbum(ids);
              else addToAlbum(names[n], ids);
            })
        .show();
  }

  void newAlbum(java.util.List<String> ids) {
    EditText name = new EditText(this);
    name.setSingleLine();
    name.setHint("שם האלבום");
    name.setPadding(dp(24), dp(16), dp(24), dp(16));
    AlertDialog d =
        new PrivacyDialogBuilder(this)
            .setTitle("אלבום חדש")
            .setView(name)
            .setNegativeButton("ביטול", null)
            .setPositiveButton("יצירה", null)
            .create();
    d.setOnShowListener(
        v ->
            d.getButton(DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(
                    w -> {
                      String value = name.getText().toString().trim();
                      if (value.isEmpty()) {
                        name.setError("הכנס שם לאלבום");
                        return;
                      }
                      JSONArray albums = personalAlbums();
                      for (int i = 0; i < albums.length(); i++)
                        if (albums.optJSONObject(i).optString("name").equals(value)) {
                          name.setError("קיים אלבום בשם הזה");
                          return;
                        }
                      try {
                        albums.put(
                            new JSONObject().put("name", value).put("items", new JSONArray(ids)));
                        prefs
                            .edit()
                            .putString("personalAlbums", PrivateData.encrypt(albums.toString()))
                            .apply();
                        d.dismiss();
                        selected.clear();
                        selecting = false;
                        tab = "albums";
                        render();
                      } catch (Exception e) {
                        message("לא ניתן ליצור אלבום", e.getMessage());
                      }
                    }));
    d.show();
  }

  void addToAlbum(String name, java.util.List<String> ids) {
    try {
      JSONArray albums = personalAlbums();
      for (int i = 0; i < albums.length(); i++) {
        JSONObject a = albums.getJSONObject(i);
        if (a.optString("name").equals(name)) {
          Set<String> members = albumMembers(name);
          members.addAll(ids);
          a.put("items", new JSONArray(members));
        }
      }
      prefs.edit().putString("personalAlbums", PrivateData.encrypt(albums.toString())).apply();
      selected.clear();
      selecting = false;
      render();
      Toast.makeText(this, "הפריטים נוספו לאלבום", Toast.LENGTH_SHORT).show();
    } catch (Exception e) {
      message("אלבום", e.getMessage());
    }
  }

  void removeFromAlbum(String name, Set<String> ids) {
    try {
      JSONArray albums = personalAlbums();
      for (int i = 0; i < albums.length(); i++) {
        JSONObject a = albums.getJSONObject(i);
        if (a.optString("name").equals(name)) {
          Set<String> members = albumMembers(name);
          members.removeAll(ids);
          a.put("items", new JSONArray(members));
        }
      }
      prefs.edit().putString("personalAlbums", PrivateData.encrypt(albums.toString())).apply();
    } catch (Exception e) {
      message("אלבום", e.getMessage());
    }
  }

  void manageAlbum() {
    String name = customAlbum;
    new PrivacyDialogBuilder(this)
        .setTitle(name)
        .setItems(
            new String[] {"הוספת תמונות", "שינוי שם", "מחיקת האלבום בלבד"},
            (d, n) -> {
              if (n == 0) {
                customAlbum = "";
                collection = "";
                album = "";
                selecting = true;
                render();
                message("הוספה לאלבום", "בחר פריטים, לחץ על לאלבום ובחר את " + name);
              } else if (n == 1) {
                EditText value = new EditText(this);
                value.setText(name);
                new PrivacyDialogBuilder(this)
                    .setTitle("שם האלבום")
                    .setView(value)
                    .setPositiveButton(
                        "שמירה",
                        (a, b) -> {
                          String updated = value.getText().toString().trim();
                          if (updated.isEmpty()) return;
                          try {
                            JSONArray albums = personalAlbums();
                            for (int i = 0; i < albums.length(); i++)
                              if (albums.getJSONObject(i).optString("name").equals(updated)
                                  && !updated.equals(name)) {
                                message("שם תפוס", "קיים כבר אלבום בשם הזה");
                                return;
                              }
                            for (int i = 0; i < albums.length(); i++)
                              if (albums.getJSONObject(i).optString("name").equals(name))
                                albums.getJSONObject(i).put("name", updated);
                            prefs
                                .edit()
                                .putString("personalAlbums", PrivateData.encrypt(albums.toString()))
                                .apply();
                            customAlbum = updated;
                            render();
                          } catch (Exception e) {
                            message("אלבום", e.getMessage());
                          }
                        })
                    .setNegativeButton("ביטול", null)
                    .show();
              } else
                new PrivacyDialogBuilder(this)
                    .setMessage("למחוק את האלבום? התמונות והסרטונים יישארו בגלריה.")
                    .setPositiveButton(
                        "מחק אלבום",
                        (a, b) -> {
                          JSONArray albums = personalAlbums();
                          for (int i = albums.length() - 1; i >= 0; i--)
                            if (albums.optJSONObject(i).optString("name").equals(name))
                              albums.remove(i);
                          prefs
                              .edit()
                              .putString("personalAlbums", PrivateData.encrypt(albums.toString()))
                              .apply();
                          customAlbum = "";
                          tab = "albums";
                          render();
                        })
                    .setNegativeButton("ביטול", null)
                    .show();
            })
        .show();
  }

  void removeRepeatedHeading(int count) {
    if (body.getChildCount() > 0 && body.getChildAt(0) instanceof ScrollView) {
      LinearLayout content = (LinearLayout) ((ScrollView) body.getChildAt(0)).getChildAt(0);
      for (int i = 0; i < count && content.getChildCount() > 0; i++)
        if (content.getChildAt(0) instanceof TextView) content.removeViewAt(0);
    }
  }

  void modernRules() {
    super.rules();
    removeRepeatedHeading(2);
  }

  void modernSettings() {
    LinearLayout c = scroll();
    c.setPadding(0, dp(4), 0, dp(28));
    TextView intro = label("הגדרות הגלריה", 22, ink, true);
    intro.setPadding(dp(24), dp(18), dp(24), dp(4));
    c.addView(intro);
    EditText find = new EditText(this);
    find.setSingleLine(true);
    find.setTextColor(ink);
    find.setHintTextColor(muted);
    find.setTextSize(15);
    find.setHint("חיפוש בהגדרות");
    find.setContentDescription("חיפוש בהגדרות");
    find.setPadding(dp(18), dp(12), dp(18), dp(12));
    find.setBackground(rounded(card, 24));
    LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(-1, -2);
    searchLp.setMargins(dp(16), dp(12), dp(16), dp(6));
    c.addView(find, searchLp);
    find.setText(settingsQuery);
    HorizontalScrollView categoryScroll = new HorizontalScrollView(this);
    categoryScroll.setHorizontalScrollBarEnabled(false);
    LinearLayout categories = row();
    categories.setPadding(dp(16), dp(6), dp(16), dp(6));
    for (String category : new String[] {"הכול", "תצוגה", "אוספים", "ספרייה", "אחסון", "פרטיות"}) {
      TextView chip = galleryChip(category, category.equals(settingsCategory));
      chip.setOnClickListener(
          v -> {
            settingsCategory = category;
            settingsQuery = "";
            render();
          });
      categories.addView(chip);
    }
    categoryScroll.addView(categories);
    c.addView(categoryScroll);
    section(c, "מסך התמונות והצופה");
    action(
        c,
        "סוג התצוגה · תמונות, חודשים ושנים",
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("סוג תצוגת הספרייה")
                .setSingleChoiceItems(
                    new String[] {"רשת תמונות", "כרטיסי חודשים", "כרטיסי שנים"},
                    viewMode.equals("years") ? 2 : viewMode.equals("months") ? 1 : 0,
                    (d, n) -> {
                      viewMode = new String[] {"photos", "months", "years"}[n];
                      prefs.edit().putString("galleryViewMode", viewMode).apply();
                      d.dismiss();
                      render();
                    })
                .show());
    preference(c, "מפות רשת בתוך האפליקציה · OpenStreetMap", "mapNetwork", true);
    preference(c, "צביטה לשינוי צפיפות התמונות", "pinchGrid", true);
    preference(c, "רגעים מעל התמונות", "memoriesPhotos", true);
    preference(c, "מסננים מהירים מעל התמונות", "quickFilters", true);
    preference(c, "פס תמונות ממוזערות בצופה", "viewerFilmstrip", true);
    preference(c, "החלקה למעלה לפתיחת פרטים", "swipeDetails", true);
    preference(c, "רמז להחלקה בצופה", "gestureHint", true);
    preference(c, "הצגת מיקום בקובץ בחלונית הפרטים", "detailsLocation", true);
    section(c, "התאמה אישית של אוספים");
    preference(c, "קיצורים נעוצים", "collectionPinned", true);
    preference(c, "תיקיות במכשיר", "collectionFolders", true);
    preference(c, "האלבומים שלי", "collectionAlbums", true);
    preference(c, "קטגוריות חכמות", "collectionSmart", true);
    preference(c, "רגעים במסך האוספים", "memoriesCollections", true);
    preference(c, "כרטיס Lume AI", "collectionAI", true);
    preference(c, "קיצור ליצירת קולאז׳", "collectionCreate", true);
    preference(c, "סוגי מדיה וכלי ארגון", "collectionUtilities", true);
    action(c, "עריכת הקיצורים הנעוצים", this::editPinnedCollections);
    action(c, "כל כלי הגלריה", this::allTools);
    section(c, "תצוגה ותנועה");
    action(
        c,
        "מראה · " + (prefs.getBoolean("light", true) ? "בהיר" : "כהה"),
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("מראה האפליקציה")
                .setItems(
                    new String[] {"לפי המכשיר", "בהיר", "כהה"},
                    (d, n) -> {
                      prefs
                          .edit()
                          .putString("themeMode", n == 0 ? "system" : n == 1 ? "light" : "dark")
                          .apply();
                      recreate();
                    })
                .show());
    action(
        c,
        "צפיפות רשת · " + prefs.getInt("columns", 3) + " עמודות",
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("צפיפות תמונות")
                .setItems(
                    new String[] {
                      "2 · גדולות",
                      "3 · מאוזן",
                      "4 · קומפקטי",
                      "5 · צפוף",
                      "9 · פסיפס חודשים",
                      "15 · פסיפס שנים"
                    },
                    (d, n) -> {
                      prefs
                          .edit()
                          .putInt("columns", new int[] {2, 3, 4, 5, 9, 15}[n])
                          .putString("galleryViewMode", "photos")
                          .apply();
                      viewMode = "photos";
                      grouping = n >= 5 ? "years" : n == 4 ? "months" : "days";
                      prefs.edit().putString("gridGrouping", grouping).apply();
                      render();
                    })
                .show());
    action(
        c,
        "צפיפות אלבומים · " + prefs.getInt("albumColumns", 3) + " עמודות",
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("תצוגת אלבומים")
                .setItems(
                    new String[] {"2 · שערים גדולים", "3 · קומפקטי, מותאם לגודל הטקסט"},
                    (d, n) -> {
                      prefs.edit().putInt("albumColumns", n == 0 ? 2 : 3).apply();
                      render();
                    })
                .show());
    preference(c, "רקע שחור במראה כהה", "oledBlack", true);
    preference(c, "הפעלת רגעים לפי תאריכים", "showMemories", true);
    preference(c, "אנימציות ומעברים", "motion", true);
    preference(c, "משוב רטט עדין בבחירה", "haptics", true);
    preference(c, "השאר מסך דולק בצפייה", "viewerAwake", true);
    action(
        c,
        "קצב מצגת · " + prefs.getInt("slideshowSeconds", 4) + " שניות",
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("זמן לכל תמונה")
                .setItems(
                    new String[] {"2 שניות", "4 שניות", "6 שניות", "10 שניות"},
                    (d, n) -> {
                      prefs.edit().putInt("slideshowSeconds", new int[] {2, 4, 6, 10}[n]).apply();
                      render();
                    })
                .show());
    section(c, "הספרייה שלך");
    action(
        c,
        "AI מקומי · מודלים, תגיות וכלי דיוקן",
        () -> {
          if (ai != null) ai.showManager();
        });
    action(c, "איתור קבצים כפולים זהים", this::findDuplicates);
    action(
        c,
        "סדר תמונות · " + (sortOld ? "ישנים תחילה" : "חדשים תחילה"),
        () -> {
          sortOld = !sortOld;
          prefs.edit().putBoolean("old", sortOld).apply();
          render();
        });
    action(c, "בחירת מדיה והרשאות", this::permission);
    action(c, "רענון הספרייה", this::load);
    section(c, "אחסון ושחזור");
    long used = 0;
    java.io.File[] files = Store.trash(this).listFiles();
    if (files != null) for (java.io.File f : files) used += f.length();
    action(
        c,
        "סל המכשיר · גיבויי ניקוי: " + android.text.format.Formatter.formatFileSize(this, used),
        this::trashScreen);
    action(
        c,
        "מגבלת גיבויי הניקוי · " + prefs.getInt("trashLimit", 2048) + "MB",
        () ->
            new PrivacyDialogBuilder(this)
                .setTitle("הניקוי ייעצר כשהסל מלא")
                .setItems(
                    new String[] {"512MB", "2GB", "5GB", "10GB"},
                    (d, n) -> {
                      prefs
                          .edit()
                          .putInt("trashLimit", new int[] {512, 2048, 5120, 10240}[n])
                          .apply();
                      render();
                    })
                .show());
    action(
        c,
        "כללי ניקוי אוטומטי",
        () -> {
          tab = "rules";
          render();
        });
    if (transformer != null)
      action(
          c,
          "ביטול יצוא סרטון פעיל",
          () -> {
            transformer.cancel();
            transformer = null;
            if (exportFile != null) exportFile.delete();
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            render();
          });
    section(c, "סידור אוטומטי");
    preference(
        c, "שמות עיר ומדינה · שירות המיקום של Android, עשוי להשתמש ברשת", "placeNames", true);
    preference(c, "סידור אנשים אוטומטי בזמן שימוש", "autoOrganizeForeground", true);
    preference(c, "אנשים — סריקה אוטומטית במכשיר", "autoPeople", true);
    preference(c, "מקומות — קריאת GPS אוטומטית", "autoPlaces", true);
    preference(c, "עיבוד רק בזמן טעינה", "organizeCharging", true);
    action(
        c,
        "הרשאת מיקום בתמונות",
        () ->
            requestPermissions(
                new String[] {android.Manifest.permission.ACCESS_MEDIA_LOCATION}, 44));
    action(c, "מצב סידור אוטומטי", () -> message("סידור אוטומטי", AutoOrganizeJob.status(this)));
    section(c, "אבטחה ופרטיות");
    action(
        c,
        "כספת מוצפנת · כניסה עם סיסמת המכשיר",
        () -> startActivity(new Intent(this, VaultActivity.class)));
    c.addView(text("צילום והקלטת מסך מותרים בגלריה הרגילה וחסומים בכספת בלבד.", 13));
    action(
        c,
        prefs.getBoolean("appLock", false) ? "נעילת מכשיר פעילה · שינוי" : "הפעל נעילת אפליקציה",
        () -> privacy.toggleLock());
    action(
        c,
        "פרטי הגנות הפרטיות",
        () ->
            message(
                "הפרטיות שלך",
                "אין העלאת מדיה או עיבוד בענן. נתוני הפנים והאלבומים מוצפנים בנוסף; אינדקס החיפוש"
                    + " וגיבויי הניקוי נשמרים באחסון הפרטי של Android. נעילת האפליקציה מגינה על"
                    + " הממשק; התמונות המקוריות נשארות בגלריית המכשיר. שיתוף המקור עשוי לכלול"
                    + " מיקום. אפשר לאפס קבוצות ולכבות סידור אוטומטי."));
    action(
        c,
        "קוד פתוח ותרומה לפרויקט",
        () ->
            startActivity(
                new Intent(
                    Intent.ACTION_VIEW, Uri.parse("https://github.com/acresking/Lume-gallery"))));
    section(c, "פרטיות ואודות");
    c.addView(
        text(
            "Lume Gallery 15.0.0 · המדיה נשארת במכשיר\n"
                + "האינטרנט משמש להורדת מודלים, לשמות מקומות ולמפות OpenStreetMap בתוך האפליקציה."
                + " אין העלאת תמונות או מודעות.\n"
                + "גיבויי הניקוי הפרטיים יימחקו בהסרת האפליקציה. יכולות AI הן הערכה; בדוק תוצאה"
                + " לפני שמירת עותק.",
            13));
    filterSettings(c, settingsQuery);
    find.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            settingsQuery = s.toString();
            filterSettings(c, settingsQuery);
          }

          public void afterTextChanged(Editable s) {}
        });
  }

  void section(LinearLayout c, String name) {
    TextView heading = label(name, 17, ink, true);
    heading.setPadding(dp(24), dp(24), dp(24), dp(10));
    heading.setTag("settings-section:" + name);
    c.addView(heading);
  }

  void preference(LinearLayout c, String label, String key, boolean fallback) {
    FrameLayout item = new FrameLayout(this);
    item.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    item.setPadding(dp(16), dp(12), dp(12), dp(12));
    item.setMinimumHeight(dp(64));
    item.setTag("settings-item:" + label);
    item.setBackground(rounded(card, 18));
    TextView name = label(label, 15, ink, false);
    FrameLayout.LayoutParams nameLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL);
    nameLp.setMarginEnd(dp(78));
    item.addView(name, nameLp);
    Switch setting = new Switch(this);
    setting.setContentDescription(label);
    setting.setButtonTintList(ColorStateList.valueOf(accent));
    setting.setThumbTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {accent, muted}));
    setting.setTrackTintList(
        new ColorStateList(
            new int[][] {new int[] {android.R.attr.state_checked}, new int[] {}},
            new int[] {0x666d52c7, 0x44777788}));
    setting.setTextSize(15);
    setting.setTextColor(ink);
    setting.setPadding(dp(4), 0, dp(4), 0);
    setting.setChecked(prefs.getBoolean(key, fallback));
    setting.setOnCheckedChangeListener(
        (v, on) -> {
          prefs.edit().putBoolean(key, on).apply();
          if (on && (key.equals("memoriesPhotos") || key.equals("memoriesCollections")))
            prefs.edit().putBoolean("showMemories", true).apply();
          if (key.equals("protectScreen")) AppPrivacy.apply(getWindow(), this);
          if (key.equals("oledBlack")) {
            applyColors();
            root.setBackgroundColor(bg);
            render();
          }
          if (automaticPeople != null
              && (key.equals("autoPeople")
                  || key.equals("organizeCharging")
                  || key.equals("autoOrganizeForeground"))) {
            automaticPeople.pause();
            automaticPeople.resume();
          }
          if (key.equals("autoPeople")
              || key.equals("autoPlaces")
              || key.equals("organizeCharging")) AutoOrganizeJob.schedule(this);
        });
    item.addView(
        setting,
        new FrameLayout.LayoutParams(dp(64), dp(48), Gravity.END | Gravity.CENTER_VERTICAL));
    item.setOnClickListener(v -> setting.setChecked(!setting.isChecked()));
    LinearLayout.LayoutParams itemLp = new LinearLayout.LayoutParams(-1, -2);
    itemLp.setMargins(dp(16), dp(4), dp(16), dp(4));
    c.addView(item, itemLp);
  }

  boolean motion() {
    return prefs.getBoolean("motion", true)
        && android.animation.ValueAnimator.areAnimatorsEnabled();
  }

  void pressAnimation(View view) {
    if (!motion()) return;
    android.animation.StateListAnimator states = new android.animation.StateListAnimator();
    android.animation.AnimatorSet down = new android.animation.AnimatorSet();
    down.playTogether(
        android.animation.ObjectAnimator.ofFloat(view, "scaleX", .975f),
        android.animation.ObjectAnimator.ofFloat(view, "scaleY", .975f));
    down.setDuration(100);
    android.animation.AnimatorSet up = new android.animation.AnimatorSet();
    up.playTogether(
        android.animation.ObjectAnimator.ofFloat(view, "scaleX", 1f),
        android.animation.ObjectAnimator.ofFloat(view, "scaleY", 1f));
    up.setDuration(160);
    up.setInterpolator(new android.view.animation.DecelerateInterpolator());
    states.addState(new int[] {android.R.attr.state_pressed}, down);
    states.addState(new int[] {}, up);
    view.setStateListAnimator(states);
  }

  void feedback(View view) {
    if (prefs.getBoolean("haptics", true))
      view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
  }

  void openNamedAlbum(String name) {
    filter = 0;
    if (ai != null && ai.manager != null && ai.manager.isShowing()) ai.manager.dismiss();
    customAlbum = name;
    collection = "";
    album = "";
    search = "";
    tab = "media";
    selected.clear();
    selecting = false;
    render();
  }

  @Override
  public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
    super.onRequestPermissionsResult(code, permissions, grants);
    AutoOrganizeJob.schedule(this);
    if (code == 11) maybeRequestMediaLocation();
    if (code == MusicCatalog.PERMISSION && MusicCatalog.allowed(this)) showMusicLibrary();
    if (code == 44
        && grants.length > 0
        && grants[0] == android.content.pm.PackageManager.PERMISSION_GRANTED
        && peoplePlaces != null) peoplePlaces.scanPlaces();
  }

  void maybeRequestMediaLocation() {
    if (prefs.getBoolean("autoPlaces", true)
        && MediaAccess.canRead(this)
        && !prefs.getBoolean("locationAsked", false)
        && !prefs.getBoolean("appLock", false)) {
      prefs.edit().putBoolean("locationAsked", true).apply();
      if (checkSelfPermission(android.Manifest.permission.ACCESS_MEDIA_LOCATION)
          != android.content.pm.PackageManager.PERMISSION_GRANTED)
        requestPermissions(new String[] {android.Manifest.permission.ACCESS_MEDIA_LOCATION}, 44);
    }
  }

  void showSimilar(Map<String, Double> values) {
    similarScores.clear();
    similarScores.putAll(values);
    openCollection("similar");
  }

  void findDuplicates() {
    status.setText("סורק קבצים זהים…");
    ArrayList<Media> snapshot = new ArrayList<>(media);
    work(
        () -> {
          Map<Long, ArrayList<Media>> sizes = new HashMap<>();
          for (Media m : snapshot)
            if (m.size > 0) sizes.computeIfAbsent(m.size, k -> new ArrayList<>()).add(m);
          Map<String, ArrayList<Media>> hashes = new HashMap<>();
          int skipped = 0;
          for (ArrayList<Media> group : sizes.values())
            if (group.size() > 1)
              for (Media m : group) {
                try {
                  String hash =
                      android.util.Base64.encodeToString(
                          Store.digest(getContentResolver().openInputStream(m.uri)),
                          android.util.Base64.NO_WRAP);
                  hashes.computeIfAbsent(hash, k -> new ArrayList<>()).add(m);
                } catch (Exception e) {
                  skipped++;
                }
              }
          Set<String> found = new HashSet<>();
          for (ArrayList<Media> group : hashes.values())
            if (group.size() > 1) for (Media m : group) found.add(m.uri.toString());
          final int failed = skipped;
          runOnUiThread(
              () -> {
                duplicates.clear();
                duplicates.addAll(found);
                openCollection("duplicates");
                message(
                    "בדיקת כפילויות",
                    found.size()
                        + " קבצים עם תוכן זהה נמצאו. מוצגים גם המקור וגם העותקים. בחר ידנית מה"
                        + " לשמור ומה למחוק.\n"
                        + failed
                        + " קבצים לא נבדקו עקב שגיאת גישה.");
              });
        });
  }

  @Override
  void videoEditor(Media media) {
    openVideoWork(media, "trim");
  }

  void openVideoWork(Media media, String mode) {
    if (videoStudio != null) videoStudio.dismiss();
    videoStudio = new VideoStudio(this, media);
    videoStudio.mode = mode;
    videoStudio.show();
  }

  private void showMusicLibrary() {
    if (!MusicCatalog.allowed(this)) {
      new PrivacyDialogBuilder(this).setTitle("מוזיקה במכשיר")
          .setMessage("אפשר לבחור קובץ אחד, או לאפשר גישה כדי להציג את ספריית המוזיקה גם ב־Android Auto.")
          .setPositiveButton("אפשר גישה", (d, n) ->
              requestPermissions(new String[] {MusicCatalog.permission()}, MusicCatalog.PERMISSION))
          .setNeutralButton("בחר קובץ", (d, n) -> pickAudioFile())
          .setNegativeButton("ביטול", null).show();
      return;
    }
    io.execute(() -> {
      List<MusicCatalog.Song> songs = MusicCatalog.read(this);
      runOnUiThread(() -> {
        if (destroyed || isFinishing()) return;
        String[] labels = new String[songs.size()];
        for (int i = 0; i < labels.length; i++) {
          var song = songs.get(i);
          labels[i] = song.title() + (song.artist().isBlank() ? "" : " · " + song.artist());
        }
        PrivacyDialogBuilder dialog = new PrivacyDialogBuilder(this);
        dialog.setTitle("מוזיקה במכשיר").setNegativeButton("סגירה", null)
            .setPositiveButton("מתנגן עכשיו", (d, n) -> openAudioPlayer(null, 0))
            .setNeutralButton("בחר קובץ", (d, n) -> pickAudioFile());
        if (labels.length == 0) dialog.setMessage("אין כרגע קובצי שמע בספריית המכשיר.");
        else dialog.setItems(labels, (d, n) -> openAudioQueue(songs, n));
        dialog.show();
      });
    });
  }

  private void pickAudioFile() {
    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
        .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        MediaFileActions.PICK);
  }

  private void pickMediaFile() {
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
        MediaFileActions.PICK);
  }

  private void openMediaFile(Uri uri, String mime) {
    io.execute(
        () -> {
          try {
            Media file = MediaFileActions.read(this, uri, mime);
            runOnUiThread(
                () -> {
                  if (!destroyed && !isFinishing()) openPickedMedia(file);
                });
          } catch (Exception e) {
            runOnUiThread(() -> message("פתיחת קובץ", e.getMessage()));
          }
        });
  }

  private void openPickedMedia(Media file) {
    if (file.mime.startsWith("audio/")) openAudioPlayer(file, 0);
    else new Viewer(file, Collections.singletonList(file)).show();
  }

  void openAudioPlayer(Media file, long position) {
    if (file != null) lastAudioMedia = file;
    if (audioPlayer != null) audioPlayer.dismiss();
    audioPlayer = new AudioPlayer(this, file, position);
    audioPlayer.show();
  }

  void openAudioQueue(java.util.List<MusicCatalog.Song> songs, int index) {
    if (songs == null || index < 0 || index >= songs.size()) return;
    Media file = songs.get(index).fileMedia();
    lastAudioMedia = file;
    if (audioPlayer != null) audioPlayer.dismiss();
    audioPlayer = new AudioPlayer(this, file, 0, songs, index);
    audioPlayer.show();
  }

  void openAudioEditor(Media file, long position) {
    if (audioStudio != null) audioStudio.dismiss();
    audioStudio = new AudioStudio(this, file, position);
    audioStudio.show();
  }

  void renameMedia(Media item, String next, boolean requestPermission) {
    renameUri(item.uri, next, requestPermission, item);
  }

  private void renameUri(Uri uri, String next, boolean requestPermission, Media item) {
    io.execute(
        () -> {
          try {
            MediaFileActions.rename(this, uri, next);
            runOnUiThread(
                () -> {
                  if (destroyed) return;
                  if (item != null) item.name = next;
                  load();
                  Toast.makeText(this, "שם הקובץ עודכן", Toast.LENGTH_SHORT).show();
                });
          } catch (SecurityException denied) {
            runOnUiThread(
                () -> {
                  if (destroyed || isFinishing()) return;
                  if (requestPermission
                      && "media".equals(uri.getAuthority())
                      && pendingRenameUri == null) {
                    try {
                      List<Uri> targets =
                          MediaRecycle.validated(Collections.singletonList(uri.toString()));
                      var consent = MediaStore.createWriteRequest(getContentResolver(), targets);
                      pendingRenameUri = uri;
                      pendingRenameName = next;
                      startIntentSenderForResult(
                          consent.getIntentSender(), MediaFileActions.WRITE, null, 0, 0, 0);
                      return;
                    } catch (Exception e) {
                      pendingRenameUri = null;
                      pendingRenameName = null;
                    }
                  }
                  message("שינוי שם", "ספק הקובץ לא נתן הרשאת שינוי. אפשר לייצא עותק עם שם חדש.");
                });
          } catch (Exception e) {
            runOnUiThread(() -> message("שינוי שם", e.getMessage()));
          }
        });
  }

  @Override
  void photoEditor(Media media) {
    openPhotoWork(media, "adjust");
  }

  void openPhotoWork(Media media, String mode) {
    if (photoStudio != null) photoStudio.dismiss();
    photoStudio = new PhotoStudio(this, media);
    photoStudio.mode = mode;
    photoStudio.show();
  }

  void pickEditorVideos(java.util.function.Consumer<ArrayList<Uri>> result) {
    editorPicker = result;
    startActivityForResult(
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("video/*")
            .addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        71);
  }

  @Override
  void viewer(Media m) {
    new Viewer(m).show();
  }

  final class Viewer extends Dialog {
    final ArrayList<Media> pages;
    int current;
    ViewPager2 pager;
    LinearLayout top, tools, film;
    HorizontalScrollView strip;
    TextView gestureHint;
    androidx.media3.exoplayer.ExoPlayer activeVideo;
    androidx.media3.ui.PlayerView videoControls;
    VideoView platformVideo;
    boolean controls = true;
    final Handler slideshowHandler = new Handler(Looper.getMainLooper());
    boolean slideshow = false;
    final Runnable advance =
        new Runnable() {
          public void run() {
            if (!isShowing() || !slideshow) return;
            pager.setCurrentItem((current + 1) % pages.size(), motion());
            slideshowHandler.postDelayed(this, prefs.getInt("slideshowSeconds", 4) * 1000L);
          }
        };

    Viewer(Media first) {
      this(first, ModernActivity.this.filtered());
    }

    Viewer(Media first, java.util.List<Media> subset) {
      super(ModernActivity.this, android.R.style.Theme_Material_NoActionBar);
      pages = new ArrayList<>(subset);
      if (!pages.contains(first)) {
        pages.clear();
        pages.add(first);
      }
      current = pages.indexOf(first);
    }

    @Override
    protected void onCreate(Bundle b) {
      super.onCreate(b);
      if (prefs.getBoolean("viewerAwake", true))
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
      LinearLayout content = column();
      content.setBackgroundColor(Color.BLACK);
      content.setOnApplyWindowInsetsListener(
          (v, i) -> {
            android.graphics.Insets bars = i.getInsets(WindowInsets.Type.systemBars());
            content.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return i;
          });
      top = row();
      top.setPadding(dp(8), dp(4), dp(8), dp(4));
      content.addView(top);
      pager = new ViewPager2(ModernActivity.this);
      pager.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
      pager.setOffscreenPageLimit(1);
      pager.setAdapter(
          new RecyclerView.Adapter<TileHolder>() {
            public TileHolder onCreateViewHolder(android.view.ViewGroup p, int type) {
              DetailSwipeFrame frame = new DetailSwipeFrame(ModernActivity.this);
              frame.setLayoutParams(new RecyclerView.LayoutParams(-1, -1));
              return new TileHolder(frame);
            }

            public void onBindViewHolder(TileHolder h, int pos) {
              FrameLayout frame = (FrameLayout) h.itemView;
              frame.removeAllViews();
              Media m = pages.get(pos);
              DetailSwipeFrame swipe = (DetailSwipeFrame) frame;
              swipe.allowed = () -> prefs.getBoolean("swipeDetails", true);
              swipe.open =
                  () -> {
                    if (isShowing() && pages.get(current) == m) details(m);
                  };
              if (!m.video()) {
                if (m.mime.equals("image/gif")
                    || m.mime.equals("image/webp")
                    || m.mime.equals("image/apng")) {
                  showAnimated(frame, m);
                  return;
                }
                ZoomPhotoView image = photoSurface(frame, m);
                thumbs.execute(
                    () -> {
                      try {
                        Bitmap bitmap = decode(m.uri, 2200);
                        runOnUiThread(
                            () -> {
                              if (isShowing()) image.setBitmap(bitmap);
                            });
                      } catch (Exception e) {
                        runOnUiThread(() -> unavailable(frame, "התמונה אינה קריאה במכשיר הזה"));
                      }
                    });
              } else {
                ImageView cover = new ImageView(ModernActivity.this);
                cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
                frame.addView(cover, new FrameLayout.LayoutParams(-1, -1));
                thumbnail(cover, m, 1200);
                ImageView play = new ImageView(ModernActivity.this);
                play.setImageDrawable(new GalleryIcons("play", Color.WHITE));
                play.setPadding(dp(18), dp(18), dp(18), dp(18));
                play.setBackground(rounded(0x99000000, 60));
                FrameLayout.LayoutParams lp =
                    new FrameLayout.LayoutParams(dp(78), dp(78), Gravity.CENTER);
                frame.addView(play, lp);
                play.setContentDescription("נגן סרטון");
                play.setOnClickListener(v -> playVideo(frame, m));
              }
            }

            public int getItemCount() {
              return pages.size();
            }
          });
      content.addView(pager, new LinearLayout.LayoutParams(-1, 0, 1));
      strip = new HorizontalScrollView(ModernActivity.this);
      strip.setHorizontalScrollBarEnabled(false);
      film = row();
      film.setGravity(Gravity.CENTER);
      strip.addView(film);
      content.addView(strip, new LinearLayout.LayoutParams(-1, dp(64)));
      strip.setVisibility(prefs.getBoolean("viewerFilmstrip", true) ? View.VISIBLE : View.GONE);
      TextView hint = label("החלק למעלה לפרטים", 12, 0xffb7b2c6, false);
      gestureHint = hint;
      hint.setGravity(Gravity.CENTER);
      hint.setPadding(dp(12), dp(5), dp(12), dp(5));
      hint.setContentDescription("פתיחת פרטי מדיה");
      hint.setOnClickListener(v -> details(pages.get(current)));
      hint.setVisibility(
          prefs.getBoolean("gestureHint", true) && prefs.getBoolean("swipeDetails", true)
              ? View.VISIBLE
              : View.GONE);
      content.addView(hint);
      tools = row();
      tools.setPadding(dp(5), dp(3), dp(5), dp(3));
      tools.setBackground(GlassStyle.surface(dp(28), 0xeb211d2a, false));
      LinearLayout.LayoutParams toolPosition = new LinearLayout.LayoutParams(-1, -2);
      toolPosition.setMargins(dp(12), dp(5), dp(12), dp(10));
      content.addView(tools, toolPosition);
      setContentView(content);
      pager.registerOnPageChangeCallback(
          new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int p) {
              if (current == p && top.getChildCount() > 0) return;
              releaseVideo();
              current = p;
              refresh();
            }
          });
      pager.setCurrentItem(current, false);
      refresh();
      getWindow().setStatusBarColor(Color.BLACK);
      getWindow().setNavigationBarColor(Color.BLACK);
      getWindow().getDecorView().setSystemUiVisibility(0);
    }

    private void unavailable(FrameLayout frame, String text) {
      if (!isShowing() || !frame.isAttachedToWindow()) return;
      TextView error = label(text, 15, Color.WHITE, true);
      error.setGravity(Gravity.CENTER);
      error.setPadding(dp(16), dp(12), dp(16), dp(12));
      error.setBackground(rounded(0xdd201a2e, 18));
      frame.addView(error, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    private ZoomPhotoView photoSurface(FrameLayout frame, Media item) {
      ZoomPhotoView image = new ZoomPhotoView(ModernActivity.this);
      ((DetailSwipeFrame) frame).allowed =
          () -> prefs.getBoolean("swipeDetails", true) && !image.isZoomed();
      image.setContentDescription(item.name + " · לחיצה ארוכה להפרדת אדם");
      image.setOnClickListener(v -> toggleControls());
      image.subjectHeld =
          (x, y) -> SubjectStudio.begin(ModernActivity.this, item, x, y, Viewer.this::isShowing);
      frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
      return image;
    }

    private void showAnimated(FrameLayout frame, Media item) {
      ImageView image = new ImageView(ModernActivity.this);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      image.setContentDescription(item.name);
      image.setOnClickListener(v -> toggleControls());
      frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
      thumbs.execute(
          () -> {
            try {
              Drawable drawable =
                  ImageDecoder.decodeDrawable(
                      ImageDecoder.createSource(getContentResolver(), item.uri),
                      (decoder, info, source) -> {
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        float scale = Math.min(1f, 1600f / Math.max(w, h));
                        decoder.setTargetSize(
                            Math.max(1, (int) (w * scale)), Math.max(1, (int) (h * scale)));
                      });
              runOnUiThread(
                  () -> {
                    if (!isShowing() || image.getParent() != frame) return;
                    if (drawable instanceof BitmapDrawable still) {
                      frame.removeView(image);
                      photoSurface(frame, item).setBitmap(still.getBitmap());
                      return;
                    }
                    image.setImageDrawable(drawable);
                    if (drawable instanceof AnimatedImageDrawable animation)
                      image.addOnAttachStateChangeListener(
                          new View.OnAttachStateChangeListener() {
                            @Override
                            public void onViewAttachedToWindow(View view) {
                              animation.start();
                            }

                            @Override
                            public void onViewDetachedFromWindow(View view) {
                              animation.stop();
                            }
                          });
                    if (image.isAttachedToWindow()
                        && drawable instanceof AnimatedImageDrawable animation) animation.start();
                  });
            } catch (Exception e) {
              runOnUiThread(
                  () -> {
                    if (image.getParent() == frame)
                      unavailable(frame, "התמונה אינה קריאה במכשיר הזה");
                  });
            }
          });
    }

    private void playVideo(FrameLayout frame, Media item) {
      releaseVideo();
      var player = PlaybackEngines.local(ModernActivity.this);
      var playerView = new androidx.media3.ui.PlayerView(ModernActivity.this);
      activeVideo = player;
      videoControls = playerView;
      playerView.setPlayer(player);
      frame.addView(playerView, new FrameLayout.LayoutParams(-1, -1));
      player.addListener(
          new androidx.media3.common.Player.Listener() {
            @Override
            public void onPlayerError(androidx.media3.common.PlaybackException error) {
              if (activeVideo != player) return;
              releaseVideo();
              playPlatformVideo(frame, item);
            }
          });
      player.setMediaItem(androidx.media3.common.MediaItem.fromUri(item.uri));
      player.prepare();
      player.play();
    }

    private void playPlatformVideo(FrameLayout frame, Media item) {
      if (!isShowing() || !frame.isAttachedToWindow()) return;
      VideoView video = new VideoView(ModernActivity.this);
      platformVideo = video;
      MediaController controls = new MediaController(ModernActivity.this);
      controls.setAnchorView(video);
      video.setMediaController(controls);
      frame.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
      video.setOnErrorListener(
          (player, what, extra) -> {
            if (platformVideo == video) {
              releaseVideo();
              message("ניגון סרטון", "הקובץ או הקידוד אינם נתמכים במכשיר הזה.");
            }
            return true;
          });
      video.setOnPreparedListener(
          player -> {
            if (platformVideo == video && isShowing()) video.start();
          });
      video.setVideoURI(item.uri);
    }

    private void releaseVideo() {
      if (platformVideo != null) {
        VideoView video = platformVideo;
        platformVideo = null;
        video.stopPlayback();
        if (video.getParent() instanceof ViewGroup parent) parent.removeView(video);
      }
      if (activeVideo == null) return;
      var player = activeVideo;
      activeVideo = null;
      videoControls.setPlayer(null);
      if (videoControls.getParent() instanceof ViewGroup parent) parent.removeView(videoControls);
      videoControls = null;
      player.release();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
      super.onWindowFocusChanged(focus);
      if (!focus && activeVideo != null) activeVideo.pause();
      if (!focus && platformVideo != null) platformVideo.pause();
    }

    @Override
    public void show() {
      AppPrivacy.apply(getWindow(), ModernActivity.this);
      getWindow().setWindowAnimations(motion() ? R.style.GalleryViewerMotion : 0);
      super.show();
      getWindow().setLayout(-1, -1);
    }

    void toggleControls() {
      controls = !controls;
      for (View view : new View[] {top, tools, strip, gestureHint}) {
        view.animate().cancel();
        if (controls) {
          if (view == strip && !prefs.getBoolean("viewerFilmstrip", true)) continue;
          if (view == gestureHint
              && (!prefs.getBoolean("gestureHint", true)
                  || !prefs.getBoolean("swipeDetails", true))) continue;
          view.setVisibility(View.VISIBLE);
          view.setAlpha(motion() ? 0 : 1);
          if (motion()) view.animate().alpha(1).setDuration(160).start();
        } else if (motion())
          view.animate()
              .alpha(0)
              .setDuration(140)
              .withEndAction(
                  () -> {
                    if (!controls) view.setVisibility(View.GONE);
                  })
              .start();
        else view.setVisibility(View.GONE);
      }
      WindowInsetsController insets = getWindow().getInsetsController();
      if (insets != null) {
        insets.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (controls) insets.show(WindowInsets.Type.systemBars());
        else insets.hide(WindowInsets.Type.systemBars());
      }
    }

    void whiteTool(LinearLayout row, String icon, String caption, Runnable click) {
      LinearLayout t = column();
      t.setGravity(Gravity.CENTER);
      t.setMinimumHeight(dp(64));
      t.setBackground(
          GlassStyle.button(dp(20), 0xf2292235, false));
      t.setPadding(dp(3), dp(4), dp(3), dp(4));
      ImageView image = icon(icon, icon.equals("heartFilled") ? 0xffff92b6 : Color.WHITE, 23);
      t.setSelected(icon.equals("heartFilled"));
      t.addView(image);
      TextView name = label(caption, 11, Color.WHITE, false);
      name.setMaxLines(2);
      name.setEllipsize(TextUtils.TruncateAt.END);
      name.setGravity(Gravity.CENTER);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
      lp.topMargin = dp(8);
      t.addView(name, lp);
      t.setContentDescription(caption);
      t.setFocusable(true);
      t.setOnClickListener(v -> click.run());
      pressAnimation(t);
      LinearLayout.LayoutParams toolLp = new LinearLayout.LayoutParams(0, -2, 1);
      toolLp.setMargins(dp(3), 0, dp(3), 0);
      row.addView(t, toolLp);
    }

    void refresh() {
      Media m = pages.get(current);
      top.removeAllViews();
      View close = iconButton("close", "סגירת תמונה", this::dismiss);
      ((ImageView) ((FrameLayout) close).getChildAt(0))
          .setImageDrawable(new GalleryIcons("close", Color.WHITE));
      top.addView(close);
      LinearLayout date = column();
      TextView day =
          label(
              new SimpleDateFormat("d בMMMM yyyy", new Locale("he")).format(new Date(m.date)),
              15,
              Color.WHITE,
              true);
      day.setGravity(Gravity.CENTER);
      date.addView(day);
      TextView count =
          label(
              slideshow
                  ? "מצגת פעילה · הקש לעצירה"
                  : (current + 1) + " מתוך " + pages.size(),
              11,
              slideshow ? 0xffbba6f7 : 0xffa4a4aa,
              slideshow);
      count.setGravity(Gravity.CENTER);
      if (slideshow) {
        count.setPadding(dp(8), dp(2), dp(8), dp(2));
        count.setOnClickListener(
            v -> {
              slideshow = false;
              slideshowHandler.removeCallbacks(advance);
              refresh();
            });
      }
      date.addView(count);
      top.addView(date, new LinearLayout.LayoutParams(0, -2, 1));
      View more = iconButton("more", "אפשרויות תמונה", () -> photoMenu(m));
      ((ImageView) ((FrameLayout) more).getChildAt(0))
          .setImageDrawable(new GalleryIcons("more", Color.WHITE));
      top.addView(more);
      tools.removeAllViews();
      whiteTool(
          tools,
          "share",
          "שיתוף",
          () -> share(new ArrayList<>(Collections.singletonList(m.uri.toString()))));
      whiteTool(
          tools,
          favorites.contains(m.uri.toString()) ? "heartFilled" : "heart",
          favorites.contains(m.uri.toString()) ? "במועדפים" : "מועדפים",
          () -> {
            if (!favorites.add(m.uri.toString())) favorites.remove(m.uri.toString());
            prefs.edit().putStringSet("favorites", new HashSet<>(favorites)).apply();
            refresh();
          });
      whiteTool(
          tools,
          "edit",
          "עריכה",
          () -> {
            dismiss();
            if (m.video()) videoEditor(m);
            else photoEditor(m);
          });
      whiteTool(
          tools,
          "trash",
          "מחיקה",
          () -> {
            dismiss();
            trash(new ArrayList<>(Collections.singletonList(m.uri.toString())));
          });
      whiteTool(tools, "info", "פרטים", () -> details(m));
      film.removeAllViews();
      for (int i = Math.max(0, current - 4); i < Math.min(pages.size(), current + 5); i++) {
        final int position = i;
        FrameLayout frame = new FrameLayout(ModernActivity.this);
        frame.setPadding(dp(2), dp(2), dp(2), dp(2));
        frame.setBackground(
            i == current
                ? GlassStyle.surface(dp(8), 0xee3b3158, true)
                : rounded(Color.TRANSPARENT, 6));
        frame.setClipToOutline(true);
        ImageView image = new ImageView(ModernActivity.this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        thumbnail(image, pages.get(i), 120);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(54));
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
        film.addView(frame, lp);
        frame.setOnClickListener(v -> pager.setCurrentItem(position, motion()));
      }
    }

    void photoMenu(Media m) {
      ArrayList<String> options =
          new ArrayList<>(
              Arrays.asList(
                  "הוסף לאלבום",
                  archived.contains(m.uri.toString()) ? "הוצא מארכיון" : "העבר לארכיון",
                  "הגדר כטפט",
                  "פתח באפליקציה אחרת"));
      options.add(slideshow ? "עצור מצגת" : "הפעל מצגת");
      options.add("AI מקומי · תגיות, דמיון ורקע");
      if (!customAlbum.isEmpty()) options.add("הגדר כשער האלבום");
      options.add("עריכת קובץ · שם והמרה");
      new PrivacyDialogBuilder(ModernActivity.this)
          .setTitle(m.name)
          .setItems(
              options.toArray(new String[0]),
              (d, n) -> {
                if (n == options.size() - 1) {
                  dismiss();
                  MediaFileActions.edit(ModernActivity.this, m);
                } else if (n == 0)
                  chooseAlbum(new ArrayList<>(Collections.singletonList(m.uri.toString())));
                else if (n == 1) {
                  if (!archived.add(m.uri.toString())) archived.remove(m.uri.toString());
                  prefs.edit().putStringSet("archive", new HashSet<>(archived)).apply();
                  dismiss();
                  render();
                } else if (n == 2) {
                  if (m.video()) {
                    message("טפט", "אפשר להגדיר תמונה כטפט");
                    return;
                  }
                  try {
                    Intent crop =
                        WallpaperManager.getInstance(ModernActivity.this)
                            .getCropAndSetWallpaperIntent(m.uri);
                    crop.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(crop);
                  } catch (Exception e) {
                    message("טפט", e.getMessage());
                  }
                } else if (n == 3)
                  startActivity(
                      Intent.createChooser(
                          new Intent(Intent.ACTION_VIEW)
                              .setDataAndType(m.uri, m.mime)
                              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                          "פתיחה באמצעות"));
                else if (n == 4) {
                  slideshow = !slideshow;
                  slideshowHandler.removeCallbacks(advance);
                  if (slideshow)
                    slideshowHandler.postDelayed(
                        advance, prefs.getInt("slideshowSeconds", 4) * 1000L);
                  refresh();
                } else if (n == 5) {
                  dismiss();
                  if (ai != null) ai.tools(m);
                } else {
                  try {
                    JSONArray albums = personalAlbums();
                    for (int i = 0; i < albums.length(); i++)
                      if (albums.getJSONObject(i).optString("name").equals(customAlbum))
                        albums.getJSONObject(i).put("cover", m.uri.toString());
                    prefs
                        .edit()
                        .putString("personalAlbums", PrivateData.encrypt(albums.toString()))
                        .apply();
                    Toast.makeText(ModernActivity.this, "שער האלבום עודכן", Toast.LENGTH_SHORT)
                        .show();
                  } catch (Exception e) {
                    message("שער אלבום", e.getMessage());
                  }
                }
              })
          .show();
    }

    @Override
    public void dismiss() {
      slideshow = false;
      slideshowHandler.removeCallbacksAndMessages(null);
      releaseVideo();
      super.dismiss();
      if (!destroyed) render();
    }
  }

  void detailEntry(LinearLayout content, String key, String value) {
    TextView label = label(key, 12, muted, false);
    label.setPadding(0, dp(18), 0, dp(4));
    content.addView(label);
    TextView text = label(value == null ? "לא זמין" : value, 15, ink, false);
    text.setTextIsSelectable(true);
    content.addView(text);
  }

  void openMap(double lat, double lon) {
    if (mapSheet != null) mapSheet.dismiss();
    mapSheet = new PlacesMap(this, lat, lon);
    mapSheet.show();
  }

  String installedVersion() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Exception ignored) {
      return "16.0.0";
    }
  }

  void openPlacesMap() {
    java.util.Set<String> visible = new java.util.HashSet<>();
    for (Media media : filtered()) visible.add(media.uri.toString());
    org.json.JSONArray albums = personalAlbums();
    for (int i = 0; i < albums.length(); i++) {
      org.json.JSONObject item = albums.optJSONObject(i);
      if (item == null || !"place".equals(item.optString("kind"))) continue;
      org.json.JSONArray members = item.optJSONArray("items");
      boolean matches = false;
      if (members != null)
        for (int j = 0; j < members.length(); j++)
          if (visible.contains(members.optString(j))) {
            matches = true;
            break;
          }
      if (!matches) continue;
      try {
        String[] point = item.optString("id").replace("place:", "").split(",");
        double
            lat =
                item.has("latitude")
                    ? item.optDouble("latitude")
                    : Double.parseDouble(point[0].trim()),
            lon =
                item.has("longitude")
                    ? item.optDouble("longitude")
                    : Double.parseDouble(point[1].trim());
        if (!LocationNames.valid(lat, lon)) continue;
        openMap(lat, lon);
        mapSheet.loadLibrary();
        return;
      } catch (Exception ignored) {
      }
    }
    message(
        "המקומות שלך",
        "אין מקום שמור באוסף המסונן הנוכחי. אפשר לשנות מסנן או לסרוק נתוני מיקום ולוודא שיש GPS"
            + " והרשאה לקריאתו.");
  }

  void details(Media m) {
    if (infoSheet != null) infoSheet.dismiss();
    infoSheet = new MediaInfoSheet(this, m);
    infoSheet.show();
  }

  void filterSettings(LinearLayout c, String query) {
    String needle = query.trim().toLowerCase(Locale.ROOT);
    View heading = null;
    boolean matched = false;
    boolean categoryMatch = true;
    for (int i = 0; i < c.getChildCount(); i++) {
      View v = c.getChildAt(i);
      String tag = v.getTag() instanceof String ? (String) v.getTag() : "";
      if (tag.startsWith("settings-section:")) {
        if (heading != null) heading.setVisibility(matched ? View.VISIBLE : View.GONE);
        heading = v;
        String name = tag.substring("settings-section:".length());
        categoryMatch =
            !needle.isEmpty()
                || settingsCategory.equals("הכול")
                || (settingsCategory.equals("תצוגה")
                    && (name.contains("תצוגה") || name.contains("הצופה")))
                || (settingsCategory.equals("אוספים") && name.contains("אוספים"))
                || (settingsCategory.equals("ספרייה")
                    && (name.contains("הספרייה") || name.contains("אוטומטי")))
                || (settingsCategory.equals("אחסון") && name.contains("אחסון"))
                || (settingsCategory.equals("פרטיות")
                    && (name.contains("פרטיות") || name.contains("אבטחה")));
        matched = false;
      } else if (tag.startsWith("settings-item:")) {
        boolean show =
            categoryMatch
                && (needle.isEmpty()
                    || tag.toLowerCase(Locale.ROOT).contains(needle)
                    || (heading != null
                        && heading.getTag().toString().toLowerCase(Locale.ROOT).contains(needle)));
        v.setVisibility(show ? View.VISIBLE : View.GONE);
        matched |= show;
      } else if (heading != null) {
        boolean show =
            categoryMatch
                && (needle.isEmpty()
                    || heading.getTag().toString().toLowerCase(Locale.ROOT).contains(needle));
        v.setVisibility(show ? View.VISIBLE : View.GONE);
        matched |= show;
      }
    }
    if (heading != null) heading.setVisibility(matched ? View.VISIBLE : View.GONE);
  }

  void allTools() {
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    LinearLayout container = column();
    container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    container.setPadding(dp(14), dp(4), dp(14), dp(12));
    scroll.addView(container);

    AlertDialog[] holder = new AlertDialog[1];
    Runnable dismiss =
        () -> {
          if (holder[0] != null) holder[0].dismiss();
        };

    addToolCategory(
        container,
        "ארגון וחיפוש",
        new String[][] {
          {"people", "אנשים"},
          {"place", "מקומות"},
          {"photos", "כפולים זהים"},
          {"search", "חיפוש חכם לפי תוכן"}
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            openPinned("people");
          },
          () -> {
            dismiss.run();
            openPinned("places");
          },
          () -> {
            dismiss.run();
            findDuplicates();
          },
          () -> {
            dismiss.run();
            semanticGallery.show();
          }
        });

    addToolCategory(
        container,
        "יצירה ועריכה",
        new String[][] {
          {"collage", "קולאז׳"},
          {"sticker", "סטודיו סטיקרים"},
          {"plus", "אלבום חדש"},
          {"folder", "פתח קובץ מהמכשיר"}
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            beginCollageSelection();
          },
          () -> {
            dismiss.run();
            stickers.showPack();
          },
          () -> {
            dismiss.run();
            newAlbum(Collections.emptyList());
          },
          () -> {
            dismiss.run();
            pickMediaFile();
          }
        });

    addToolCategory(
        container,
        "ספרייה ופרטיות",
        new String[][] {
          {"heartFilled", "מועדפים"},
          {"video", "סרטונים"},
          {"screenshot", "צילומי מסך"},
          {"folder", "WhatsApp"},
          {"sound", "מוזיקה"},
          {"archive", "ארכיון"},
          {"trash", "סל שחזור"},
          {"lock", "כספת מוצפנת"}
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            openCollection("favorites");
          },
          () -> {
            dismiss.run();
            openCollection("videos");
          },
          () -> {
            dismiss.run();
            openCollection("screenshots");
          },
          () -> {
            dismiss.run();
            openCollection("whatsapp");
          },
          () -> {
            dismiss.run();
            showMusicLibrary();
          },
          () -> {
            dismiss.run();
            openCollection("archive");
          },
          () -> {
            dismiss.run();
            trashScreen();
          },
          () -> {
            dismiss.run();
            startActivity(new Intent(this, VaultActivity.class));
          }
        });

    addToolCategory(
        container,
        "מערכת ו־AI",
        new String[][] {
          {"clean", "ניקוי אוטומטי"},
          {"clean", "מודלים וכלי AI"},
          {"settings", "התאמת התצוגה"}
        },
        new Runnable[] {
          () -> {
            dismiss.run();
            tab = "rules";
            render();
          },
          () -> {
            dismiss.run();
            if (ai != null) ai.showManager();
          },
          () -> {
            dismiss.run();
            settingsQuery = "";
            tab = "settings";
            render();
          }
        });

    holder[0] =
        new PrivacyDialogBuilder(this)
            .setTitle("כל כלי הגלריה")
            .setView(scroll)
            .setNegativeButton("סגירה", null)
            .create();
    holder[0].show();
  }

  private void addToolCategory(
      LinearLayout parent, String titleText, String[][] items, Runnable[] actions) {
    TextView heading = label(titleText, 13, muted, true);
    heading.setPadding(dp(4), dp(10), dp(4), dp(6));
    parent.addView(heading);
    int cols = StudioUI.choiceColumns(this);
    LinearLayout row = null;
    for (int i = 0; i < items.length; i++) {
      if (i % cols == 0) {
        row = row();
        row.setGravity(Gravity.TOP);
        parent.addView(row);
      }
      LinearLayout tile = column();
      tile.setGravity(Gravity.CENTER);
      tile.setPadding(dp(8), dp(12), dp(8), dp(12));
      tile.setMinimumHeight(dp(76));
      tile.setBackground(GlassStyle.button(dp(18), (card & 0x00ffffff) | 0xf2000000, false));
      FrameLayout badge = new FrameLayout(this);
      badge.setBackground(rounded(prefs.getBoolean("light", true) ? 0xfff0ebfa : 0xff30283f, 14));
      badge.addView(
          icon(items[i][0], accent, 21),
          new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
      tile.addView(badge, new LinearLayout.LayoutParams(dp(38), dp(38)));
      TextView caption = label(items[i][1], 12, ink, true);
      caption.setGravity(Gravity.CENTER);
      caption.setMaxLines(2);
      caption.setEllipsize(TextUtils.TruncateAt.END);
      LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(-1, -2);
      capLp.topMargin = dp(8);
      tile.addView(caption, capLp);
      Runnable action = actions[i];
      tile.setContentDescription(items[i][1]);
      tile.setFocusable(true);
      tile.setOnClickListener(
          v -> {
            feedback(v);
            action.run();
          });
      pressAnimation(tile);
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
      lp.setMargins(dp(4), dp(4), dp(4), dp(4));
      row.addView(tile, lp);
    }
    int rem = items.length % cols;
    if (rem != 0 && row != null) {
      for (int i = rem; i < cols; i++) {
        LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(0, 1, 1);
        spacer.setMargins(dp(4), dp(4), dp(4), dp(4));
        row.addView(new View(this), spacer);
      }
    }
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    if (request == SemanticGallery.PICK_MODEL) {
      if (result == RESULT_OK && data != null && semanticGallery != null)
        semanticGallery.importModel(data.getData());
      return;
    }
    if (request == StickerStudio.PICK) {
      if (result == RESULT_OK && data != null && data.getData() != null && stickers != null)
        stickers.openPhoto(data.getData(), false);
      return;
    }
    if (request == StickerStudio.WA_IMPORT) {
      String problem = data == null ? null : data.getStringExtra("validation_error");
      if (result != RESULT_OK && problem != null && !problem.isBlank())
        message("ייבוא סטיקרים", problem);
      return;
    }
    if (request == MediaFileActions.PICK) {
      if (result == RESULT_OK && data != null) openMediaFile(data.getData(), data.getType());
      return;
    }
    if (request == MediaFileActions.WRITE) {
      Uri uri = pendingRenameUri;
      String name = pendingRenameName;
      pendingRenameUri = null;
      pendingRenameName = null;
      if (result == RESULT_OK && uri != null && name != null) renameUri(uri, name, false, null);
      return;
    }
    if (recycle != null && recycle.result(request, result)) return;
    if (request == 71) {
      java.util.function.Consumer<ArrayList<Uri>> callback = editorPicker;
      editorPicker = null;
      ArrayList<Uri> selected = new ArrayList<>();
      if (result == RESULT_OK && data != null) {
        if (data.getClipData() != null)
          for (int i = 0; i < data.getClipData().getItemCount(); i++)
            selected.add(data.getClipData().getItemAt(i).getUri());
        else if (data.getData() != null) selected.add(data.getData());
      }
      selected.removeIf(uri -> !"content".equals(uri.getScheme()));
      if (callback != null && !selected.isEmpty()) callback.accept(selected);
      return;
    }
    if (request == 32 && result == RESULT_OK) {
      selected.clear();
      selecting = false;
    }
    super.onActivityResult(request, result, data);
  }

  @Override
  public void onBackPressed() {
    if (selecting) {
      selected.clear();
      selecting = false;
      render();
    } else if (!album.isEmpty() || !customAlbum.isEmpty() || !collection.isEmpty()) {
      album = "";
      collection = "";
      customAlbum = "";
      tab = "albums";
      render();
    } else if (!tab.equals("media")) {
      tab = "media";
      render();
    } else super.onBackPressed();
  }

  @Override
  protected void onStart() {
    super.onStart();
    if (privacy != null) privacy.resume();
    if (automaticPeople != null) automaticPeople.resume();
    if (mapSheet != null && mapSheet.isShowing()) mapSheet.map.onResume();
    AutoOrganizeJob.schedule(this);
    galleryActive = true;
    if (MediaAccess.canRead(this)) {
      try {
        getContentResolver()
            .registerContentObserver(Uri.parse("content://media"), true, mediaObserver);
        mediaObserverRegistered = true;
      } catch (Exception ignored) {
      }
      if (hasStarted && (recycle == null || !recycle.busy)) refreshFromMedia.run();
    }
    hasStarted = true;
    maybeRequestMediaLocation();
  }

  @Override
  protected void onStop() {
    if (semanticGallery != null) semanticGallery.pause();
    if (audioStudio != null) audioStudio.pause();
    if (recycle != null && recycle.bin != null) recycle.bin.pause();
    galleryActive = false;
    ui.removeCallbacks(refreshFromMedia);
    if (mediaObserverRegistered) {
      getContentResolver().unregisterContentObserver(mediaObserver);
      mediaObserverRegistered = false;
    }
    if (videoStudio != null && videoStudio.isShowing() && videoStudio.preview != null)
      videoStudio.preview.pause();
    if (automaticPeople != null) automaticPeople.pause();
    if (mapSheet != null && mapSheet.isShowing()) mapSheet.map.onPause();
    if (privacy != null) privacy.background();
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    if (semanticGallery != null) semanticGallery.pause();
    if (audioPlayer != null) audioPlayer.dismiss();
    if (audioStudio != null) audioStudio.dismiss();
    editorPicker = null;
    if (recycle != null) recycle.close();
    if (photoStudio != null) photoStudio.dismiss();
    if (videoStudio != null) videoStudio.dismiss();
    if (root != null) cancelThumbnails(root);
    if (automaticPeople != null) automaticPeople.close();
    if (mapSheet != null) mapSheet.dismiss();
    if (subjectStudio != null) subjectStudio.dismiss();
    if (infoSheet != null) infoSheet.dismiss();
    if (collageStudio != null) collageStudio.dismiss();
    if (privacy != null) privacy.close();
    ui.removeCallbacksAndMessages(null);
    if (ai != null) ai.close();
    super.onDestroy();
  }
}
