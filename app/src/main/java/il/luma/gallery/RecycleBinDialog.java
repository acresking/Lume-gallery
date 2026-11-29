package il.luma.gallery;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.recyclerview.widget.*;
import java.util.*;

/** Real device trash by default; old SAF backups stay available in an explicitly separate tab. */
final class RecycleBinDialog extends Dialog {
  final ModernActivity host;
  final RecycleController controller;
  final ArrayList<MediaRecycle.Entry> items = new ArrayList<>();
  final LinkedHashSet<String> selected = new LinkedHashSet<>();
  boolean backups, loading, closed;
  int generation;
  LinearLayout tabs;
  TextView status;
  Button selectAll, restore, remove;
  RecyclerView grid;
  Adapter adapter;
  Dialog preview;
  VideoView previewVideo;

  RecycleBinDialog(ModernActivity a, RecycleController controller) {
    super(a, android.R.style.Theme_Material_NoActionBar);
    host = a;
    this.controller = controller;
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    LinearLayout root = host.column();
    root.setBackgroundColor(host.bg);
    root.setOnApplyWindowInsetsListener(
        (view, insets) -> {
          var bars = insets.getInsets(WindowInsets.Type.systemBars());
          view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
          return insets;
        });
    LinearLayout top = host.row();
    top.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(8));
    top.addView(host.iconButton("close", "סגירת סל המחזור", this::dismiss));
    top.addView(
        host.label("סל המחזור", 22, host.ink, true), new LinearLayout.LayoutParams(0, -2, 1));
    top.addView(
        host.iconButton(
            "info",
            "על סל המחזור",
            () ->
                host.message(
                    "סל המחזור במכשיר",
                    "סל המכשיר נקרא ישירות מ־Android. העברה לסל מסירה את הפריט מהספרייה הרגילה"
                        + " במכשיר; רק מחיקה לצמיתות מפנה אותו ללא אפשרות שחזור דרך הסל. Android"
                        + " עשוי למחוק פריטים אוטומטית בתאריך שמוצג.\n\n"
                        + "יוצגו הפריטים שהמערכת מאפשרת לאפליקציה לקרוא; הרשאת תמונות חלקית עשויה"
                        + " להגביל את הרשימה והתצוגה המקדימה.\n\n"
                        + "גיבויי הניקוי הם עותקים פרטיים שנוצרו בניקוי תיקיות מורשות. הם אינם סל"
                        + " Android, ונמחקים בהסרת האפליקציה. מחיקת עותק גיבוי אינה מוחקת מקור נוסף"
                        + " שעשוי עדיין להתקיים. אפשר לבחור עד 2000 פריטים בכל פעולה.")));
    root.addView(top);
    tabs = host.row();
    tabs.setPadding(host.dp(12), 0, host.dp(12), host.dp(8));
    root.addView(tabs);
    drawTabs();
    status = host.label("טוען את הסל מהמכשיר…", 13, host.muted, false);
    status.setPadding(host.dp(18), host.dp(6), host.dp(18), host.dp(6));
    root.addView(status);
    LinearLayout controls = host.row();
    controls.setPadding(host.dp(12), 0, host.dp(12), host.dp(6));
    selectAll =
        host.button(
            "בחר הכול",
            () -> {
              if (selected.isEmpty()) {
                for (MediaRecycle.Entry e : items) {
                  if (selected.size() >= MediaRecycle.MAX_BATCH) break;
                  selected.add(e.key());
                }
              } else selected.clear();
              adapter.notifyDataSetChanged();
              update();
            });
    controls.addView(selectAll, new LinearLayout.LayoutParams(0, -2, 1));
    controls.addView(host.iconButton("clock", "רענון סל המחזור", this::reload));
    root.addView(controls);
    grid = new RecyclerView(host);
    grid.setLayoutManager(new GridLayoutManager(host, 2));
    adapter = new Adapter();
    grid.setAdapter(adapter);
    root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout actions = host.row();
    actions.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(12));
    restore = host.button("שחזור", () -> act(MediaRecycle.Action.RESTORE));
    remove = host.button("מחיקה לצמיתות", () -> act(MediaRecycle.Action.DELETE));
    LinearLayout.LayoutParams button = new LinearLayout.LayoutParams(0, -2, 1);
    button.setMargins(host.dp(3), 0, host.dp(3), 0);
    actions.addView(restore, button);
    actions.addView(remove, new LinearLayout.LayoutParams(button));
    root.addView(actions);
    setContentView(root);
    reload();
  }

  void drawTabs() {
    tabs.removeAllViews();
    for (boolean b : new boolean[] {false, true}) {
      TextView chip = host.galleryChip(b ? "גיבויי הניקוי" : "סל המכשיר", backups == b);
      chip.setOnClickListener(
          v -> {
            if (backups == b || controller.busy) return;
            backups = b;
            selected.clear();
            drawTabs();
            reload();
          });
      tabs.addView(chip, new LinearLayout.LayoutParams(0, -2, 1));
    }
  }

  void reload() {
    if (closed || status == null) return;
    if (preview != null) {
      preview.dismiss();
      preview = null;
    }
    final int ticket = ++generation;
    final boolean privateTab = backups;
    loading = true;
    update();
    host.io.execute(
        () -> {
          ArrayList<MediaRecycle.Entry> result = new ArrayList<>();
          String error = "";
          try {
            result = privateTab ? MediaRecycle.backups(host) : MediaRecycle.device(host);
          } catch (Exception e) {
            error = e.getMessage();
          }
          final ArrayList<MediaRecycle.Entry> loaded = result;
          final String failure = error;
          host.runOnUiThread(
              () -> {
                if (closed || host.destroyed || ticket != generation) return;
                items.clear();
                items.addAll(loaded);
                Set<String> valid = new HashSet<>();
                for (MediaRecycle.Entry e : items) valid.add(e.key());
                selected.retainAll(valid);
                loading = false;
                adapter.notifyDataSetChanged();
                update();
                if (!failure.isBlank()) status.setText(failure);
              });
        });
  }

  void update() {
    if (status == null) return;
    status.setText(
        loading
            ? "קורא את הסל…"
            : items.isEmpty()
                ? "אין פריטים נגישים בסל הזה"
                : selected.size() > 0
                    ? selected.size() + " נבחרו מתוך " + items.size()
                    : items.size() + " פריטים · הקש לצפייה, לחץ לחיצה ארוכה לבחירה");
    boolean ready = !loading && !controller.busy;
    selectAll.setEnabled(ready && !items.isEmpty());
    selectAll.setText(
        selected.isEmpty()
            ? (items.size() > MediaRecycle.MAX_BATCH ? "בחירת 2000 פריטים" : "בחר הכול")
            : "בטל בחירה");
    restore.setEnabled(ready && !selected.isEmpty());
    remove.setEnabled(ready && !selected.isEmpty());
    remove.setText(backups ? "מחיקת גיבויים" : "מחיקה לצמיתות");
  }

  void toggle(MediaRecycle.Entry item) {
    if (loading || controller.busy) return;
    if (!selected.remove(item.key())) {
      if (selected.size() >= MediaRecycle.MAX_BATCH) {
        host.message("בחירה גדולה", "אפשר לבחור עד 2000 פריטים בכל פעולה");
        return;
      }
      selected.add(item.key());
    }
    adapter.notifyDataSetChanged();
    update();
  }

  void act(MediaRecycle.Action action) {
    ArrayList<MediaRecycle.Entry> chosen = new ArrayList<>();
    for (MediaRecycle.Entry e : items) if (selected.contains(e.key())) chosen.add(e);
    if (chosen.isEmpty() || controller.busy) return;
    if (action == MediaRecycle.Action.DELETE) {
      new PrivacyDialogBuilder(host)
          .setTitle(backups ? "מחיקת עותקי גיבוי" : "מחיקה לצמיתות מהמכשיר")
          .setMessage(
              backups
                  ? "למחוק את "
                      + chosen.size()
                      + " עותקי הגיבוי הפרטיים? לא ניתן לשחזר אותם לאחר מכן. מקור נוסף, אם קיים, לא"
                      + " יימחק."
                  : "למחוק לצמיתות "
                      + chosen.size()
                      + " תמונות וסרטונים מהמכשיר? לא ניתן לשחזר אותם דרך סל המחזור. Android יבקש"
                      + " גם את אישורך.")
          .setPositiveButton("מחק לצמיתות", (d, n) -> perform(action, chosen))
          .setNegativeButton("ביטול", null)
          .show();
    } else perform(action, chosen);
  }

  void perform(MediaRecycle.Action action, ArrayList<MediaRecycle.Entry> chosen) {
    if (!backups) {
      ArrayList<String> uris = new ArrayList<>();
      for (MediaRecycle.Entry e : chosen) uris.add(e.media.uri.toString());
      controller.request(action, uris);
      return;
    }
    controller.busy = true;
    update();
    host.io.execute(
        () -> {
          int done = 0, failed = 0;
          for (MediaRecycle.Entry e : chosen)
            try {
              if (action == MediaRecycle.Action.RESTORE) Store.restore(host, e.metadata);
              else Store.removeBackup(host, e.metadata);
              done++;
            } catch (Exception error) {
              failed++;
            }
          final int ok = done, errors = failed;
          host.runOnUiThread(
              () -> {
                if (host.destroyed) return;
                controller.busy = false;
                host.load();
                reload();
                host.message(
                    "גיבויי הניקוי",
                    ok
                        + " עותקים "
                        + (action == MediaRecycle.Action.RESTORE
                            ? "שוחזרו או שהמקור הזהה כבר נמצא במכשיר"
                            : "נמחקו מהסל הפרטי")
                        + (errors > 0
                            ? " · " + errors + " פעולות לא הושלמו; רענן ובדוק את הפריטים שנותרו"
                            : ""));
              });
        });
  }

  void open(MediaRecycle.Entry item) {
    if (controller.busy) return;
    if (preview != null) preview.dismiss();
    Dialog d = new Dialog(host, android.R.style.Theme_Material_NoActionBar);
    preview = d;
    LinearLayout root = host.column();
    root.setBackgroundColor(StudioUI.BACKGROUND);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          var b = i.getInsets(WindowInsets.Type.systemBars());
          v.setPadding(b.left, b.top, b.right, b.bottom);
          return i;
        });
    LinearLayout top = host.row();
    top.addView(StudioUI.close(host, d::dismiss));
    TextView name = host.label(item.media.name, 16, android.graphics.Color.WHITE, true);
    name.setMaxLines(2);
    top.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(top);
    FrameLayout frame = new FrameLayout(host);
    root.addView(frame, new LinearLayout.LayoutParams(-1, 0, 1));
    TextView unavailable =
        host.label(
            "אם התצוגה אינה זמינה, אפשר עדיין לנסות לשחזר דרך Android", 13, 0xffccc5d8, false);
    unavailable.setGravity(Gravity.CENTER);
    frame.addView(unavailable, new FrameLayout.LayoutParams(-1, -1));
    final VideoView video = item.media.video() ? new VideoView(host) : null;
    if (video != null) {
      previewVideo = video;
      frame.addView(video, new FrameLayout.LayoutParams(-1, -1));
      MediaController controls = new MediaController(host);
      controls.setAnchorView(video);
      video.setMediaController(controls);
      video.setOnPreparedListener(
          player -> {
            unavailable.setVisibility(View.GONE);
            video.start();
          });
      video.setOnErrorListener(
          (player, what, extra) -> {
            video.setVisibility(View.GONE);
            return true;
          });
      video.setVideoURI(item.media.uri);
    } else {
      ImageView image = new ImageView(host);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
      host.thumbs.execute(
          () -> {
            try {
              Bitmap bitmap = host.decode(item.media.uri, 1600);
              host.runOnUiThread(
                  () -> {
                    if (d.isShowing() && !host.destroyed) {
                      image.setImageBitmap(bitmap);
                      unavailable.setVisibility(View.GONE);
                    }
                  });
            } catch (Exception ignored) {
            }
          });
    }
    LinearLayout actions = host.row();
    actions.setPadding(host.dp(12), host.dp(8), host.dp(12), host.dp(12));
    actions.addView(
        StudioUI.control(
            host,
            "שחזר",
            () -> {
              selected.clear();
              selected.add(item.key());
              d.dismiss();
              act(MediaRecycle.Action.RESTORE);
            },
            true),
        new LinearLayout.LayoutParams(0, -2, 1));
    actions.addView(
        StudioUI.control(
            host,
            "מחק לצמיתות",
            () -> {
              selected.clear();
              selected.add(item.key());
              d.dismiss();
              act(MediaRecycle.Action.DELETE);
            },
            false),
        new LinearLayout.LayoutParams(0, -2, 1));
    root.addView(actions);
    d.setContentView(root);
    AppPrivacy.apply(d.getWindow(), host);
    d.setOnDismissListener(
        dialog -> {
          if (video != null) video.stopPlayback();
          if (previewVideo == video) previewVideo = null;
        });
    d.show();
    d.getWindow().setLayout(-1, -1);
  }

  final class Holder extends RecyclerView.ViewHolder {
    final ImageView image;
    final TextView name, expiry;
    final CheckBox check;

    Holder(LinearLayout card, ImageView i, TextView n, TextView e, CheckBox c) {
      super(card);
      image = i;
      name = n;
      expiry = e;
      check = c;
    }
  }

  final class Adapter extends RecyclerView.Adapter<Holder> {
    @Override
    public Holder onCreateViewHolder(ViewGroup parent, int type) {
      LinearLayout card = host.column();
      card.setPadding(host.dp(4), host.dp(4), host.dp(4), host.dp(8));
      FrameLayout frame = new FrameLayout(host);
      ImageView image = new ImageView(host);
      image.setScaleType(ImageView.ScaleType.CENTER_CROP);
      frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
      CheckBox check = new CheckBox(host);
      check.setButtonTintList(android.content.res.ColorStateList.valueOf(host.accent));
      check.setBackground(host.rounded(host.card, 24));
      FrameLayout.LayoutParams clp =
          new FrameLayout.LayoutParams(host.dp(48), host.dp(48), Gravity.TOP | Gravity.END);
      frame.addView(check, clp);
      card.addView(frame, new LinearLayout.LayoutParams(-1, host.dp(132)));
      TextView name = host.label("", 13, host.ink, true);
      name.setMaxLines(2);
      card.addView(name);
      TextView expiry = host.label("", 11, host.muted, false);
      expiry.setMaxLines(3);
      card.addView(expiry);
      return new Holder(card, image, name, expiry, check);
    }

    @Override
    public void onBindViewHolder(Holder holder, int position) {
      MediaRecycle.Entry item = items.get(position);
      holder.name.setText(item.media.name);
      holder.expiry.setText(
          backups
              ? (item.confirmedBackup
                  ? "גיבוי ניקוי פרטי"
                  : "גיבוי ניקוי · ייתכן שהמקור עדיין קיים")
              : item.expires > 0
                  ? "מחיקה אוטומטית: "
                      + new java.text.SimpleDateFormat("d/M/yyyy", new Locale("he"))
                          .format(new Date(item.expires))
                  : "המועד נקבע על ידי Android");
      holder.check.setOnCheckedChangeListener(null);
      holder.check.setChecked(selected.contains(item.key()));
      holder.check.setContentDescription("בחירת " + item.media.name);
      holder.check.setEnabled(!controller.busy);
      holder.check.setOnClickListener(v -> toggle(item));
      holder.itemView.setOnClickListener(
          v -> {
            if (selected.isEmpty()) open(item);
            else toggle(item);
          });
      holder.itemView.setOnLongClickListener(
          v -> {
            toggle(item);
            return true;
          });
      if (item.metadata == null) {
        host.thumbnail(holder.image, item.media, 200);
        if (!(holder.image.getDrawable() instanceof BitmapDrawable))
          holder.image.setImageDrawable(
              new GalleryIcons(item.media.video() ? "play" : "photos", host.accent));
      } else {
        String key = item.key();
        holder.image.setTag(key);
        holder.image.setImageDrawable(
            new GalleryIcons(item.media.video() ? "play" : "photos", host.accent));
        host.thumbs.execute(
            () -> {
              try {
                Bitmap image;
                if (item.media.video()) {
                  try (android.media.MediaMetadataRetriever r =
                      new android.media.MediaMetadataRetriever()) {
                    r.setDataSource(item.media.uri.getPath());
                    image =
                        r.getScaledFrameAtTime(
                            0, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 200, 200);
                  }
                } else image = host.decode(item.media.uri, 200);
                final Bitmap result = image;
                host.runOnUiThread(
                    () -> {
                      if (!closed
                          && !host.destroyed
                          && key.equals(holder.image.getTag())
                          && result != null) holder.image.setImageBitmap(result);
                    });
              } catch (Exception ignored) {
              }
            });
      }
    }

    @Override
    public int getItemCount() {
      return items.size();
    }
  }

  void pause() {
    if (previewVideo != null) previewVideo.pause();
  }

  @Override
  public void show() {
    AppPrivacy.apply(getWindow(), host);
    super.show();
    getWindow().setLayout(-1, -1);
    getWindow().setStatusBarColor(host.bg);
    getWindow().setNavigationBarColor(host.bg);
  }

  @Override
  public void dismiss() {
    closed = true;
    generation++;
    if (preview != null) preview.dismiss();
    super.dismiss();
  }
}
