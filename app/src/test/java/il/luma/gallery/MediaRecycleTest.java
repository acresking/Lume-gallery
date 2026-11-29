package il.luma.gallery;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.database.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowContentResolver;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w320dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MediaRecycleTest {
  static Uri photo(long id) {
    return ContentUris.withAppendedId(
        MediaStore.Images.Media.getContentUri("external_primary"), id);
  }

  static class Provider extends ContentProvider {
    final LinkedHashMap<Long, Integer> states = new LinkedHashMap<>();
    final Map<Long, Integer> kinds = new HashMap<>();
    boolean denied, nullCursor;
    int deletes, updates;

    public boolean onCreate() {
      return true;
    }

    public String getType(Uri uri) {
      return "image/jpeg";
    }

    public Uri insert(Uri uri, ContentValues values) {
      return null;
    }

    public int delete(Uri uri, String where, String[] args) {
      deletes++;
      return 0;
    }

    public int update(Uri uri, ContentValues values, String where, String[] args) {
      updates++;
      return 0;
    }

    public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
      return rows(uri, projection, MediaStore.MATCH_EXCLUDE);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, Bundle args, CancellationSignal cancel) {
      return rows(
          uri,
          projection,
          args == null
              ? MediaStore.MATCH_EXCLUDE
              : args.getInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_EXCLUDE));
    }

    Cursor rows(Uri uri, String[] projection, int mode) {
      if (denied) throw new SecurityException("denied");
      if (nullCursor) return null;
      MatrixCursor cursor = new MatrixCursor(projection);
      Long only = null;
      try {
        only = Long.parseLong(uri.getLastPathSegment());
      } catch (Exception ignored) {
      }
      for (var row : states.entrySet()) {
        long id = row.getKey();
        int state = row.getValue();
        if (only != null && only != id) continue;
        if (mode == MediaStore.MATCH_ONLY && state != 1
            || mode == MediaStore.MATCH_EXCLUDE && state == 1) continue;
        Object[] values = new Object[projection.length];
        for (int i = 0; i < projection.length; i++)
          switch (projection[i]) {
            case "_id":
              values[i] = id;
              break;
            case "is_trashed":
              values[i] = state;
              break;
            case "media_type":
              values[i] = kinds.getOrDefault(id, 1);
              break;
            case "_display_name":
              values[i] = "fixture-" + id + (kinds.getOrDefault(id, 1) == 3 ? ".mp4" : ".jpg");
              break;
            case "mime_type":
              values[i] = kinds.getOrDefault(id, 1) == 3 ? "video/mp4" : "image/jpeg";
              break;
            case "relative_path":
              values[i] = "DCIM/Camera/";
              break;
            case "volume_name":
              values[i] = "external_primary";
              break;
            case "date_expires":
              values[i] = 1800000000L;
              break;
            case "date_added":
              values[i] = 1700000000L;
              break;
            default:
              values[i] = 100;
          }
        cursor.addRow(values);
      }
      return cursor;
    }
  }

  Provider provider;

  @Before
  public void setup() {
    provider = new Provider();
    android.content.pm.ProviderInfo info = new android.content.pm.ProviderInfo();
    info.authority = "media";
    provider.attachInfo(RuntimeEnvironment.getApplication(), info);
    ShadowContentResolver.registerProviderInternal("media", provider);
  }

  @Test
  public void systemQueryShowsOnlyTrashedMediaAndKeepsRealVolumeAndExpiry() throws Exception {
    provider.states.put(1L, 0);
    provider.states.put(2L, 1);
    provider.states.put(3L, 1);
    provider.kinds.put(3L, 3);
    provider.states.put(4L, 1);
    provider.kinds.put(4L, 2);
    var entries = MediaRecycle.device(RuntimeEnvironment.getApplication());
    assertEquals(2, entries.size());
    assertEquals(photo(2), entries.get(0).media.uri);
    assertEquals(1800000000000L, entries.get(0).expires);
    assertTrue(entries.get(1).media.video());
  }

  @Test
  public void missingUnreadableAndTrashedAreDifferentStates() {
    provider.states.put(1L, 0);
    provider.states.put(2L, 1);
    var resolver = RuntimeEnvironment.getApplication().getContentResolver();
    assertEquals(MediaRecycle.State.PRESENT, MediaRecycle.state(resolver, photo(1)));
    assertEquals(MediaRecycle.State.TRASHED, MediaRecycle.state(resolver, photo(2)));
    assertEquals(MediaRecycle.State.MISSING, MediaRecycle.state(resolver, photo(99)));
    provider.denied = true;
    assertEquals(MediaRecycle.State.UNKNOWN, MediaRecycle.state(resolver, photo(1)));
    provider.denied = false;
    provider.nullCursor = true;
    assertEquals(MediaRecycle.State.UNKNOWN, MediaRecycle.state(resolver, photo(1)));
  }

  @Test
  public void deletionIsNeverConfirmedForUnknownOrStillPresentRows() {
    assertFalse(MediaRecycle.completed(MediaRecycle.Action.DELETE, MediaRecycle.State.UNKNOWN));
    assertFalse(MediaRecycle.completed(MediaRecycle.Action.DELETE, MediaRecycle.State.PRESENT));
    assertTrue(MediaRecycle.completed(MediaRecycle.Action.DELETE, MediaRecycle.State.MISSING));
    assertFalse(MediaRecycle.eligible(MediaRecycle.Action.DELETE, MediaRecycle.State.PRESENT));
    assertFalse(MediaRecycle.eligible(MediaRecycle.Action.RESTORE, MediaRecycle.State.UNKNOWN));
    assertTrue(MediaRecycle.eligible(MediaRecycle.Action.TRASH, MediaRecycle.State.PRESENT));
  }

  @Test
  public void validatesOnlyItemMediaUrisAndDeduplicatesBeforeLimit() {
    assertEquals(
        1, MediaRecycle.validated(Arrays.asList(photo(1).toString(), photo(1).toString())).size());
    for (String value :
        Arrays.asList(
            "file:///sdcard/picture.jpg",
            "content://other/file/1",
            "content://media/external/images/media",
            "content://media/external/file/1",
            "content://media/external/images/media/-1"))
      assertThrows(
          IllegalArgumentException.class,
          () -> MediaRecycle.validated(Collections.singletonList(value)));
    ArrayList<String> large = new ArrayList<>();
    for (int i = 0; i < 2001; i++) large.add(photo(i).toString());
    assertThrows(IllegalArgumentException.class, () -> MediaRecycle.validated(large));
  }

  @Test
  public void cancelDoesNotChangeDeviceOrHideTheOriginal() throws Exception {
    provider.states.put(1L, 0);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleController controller = new RecycleController(a, null);
      controller.pending = MediaRecycle.Action.TRASH;
      controller.pendingUris.add(photo(1));
      controller.busy = true;
      assertTrue(controller.result(RecycleController.REQUEST, Activity.RESULT_CANCELED));
      drain(a);
      assertFalse(controller.busy);
      assertNull(controller.pending);
      assertEquals(
          MediaRecycle.State.PRESENT, MediaRecycle.state(a.getContentResolver(), photo(1)));
      assertEquals(1, a.media.size());
      assertEquals(0, provider.deletes);
      assertEquals(0, provider.updates);
    }
  }

  @Test
  public void approvedRequestWithoutProviderChangeIsNotPretendDeletion() throws Exception {
    provider.states.put(1L, 0);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleController controller = new RecycleController(a, null);
      controller.pending = MediaRecycle.Action.TRASH;
      controller.pendingUris.add(photo(1));
      controller.busy = true;
      controller.result(RecycleController.REQUEST, Activity.RESULT_OK);
      drain(a);
      assertEquals(1, a.media.size());
      assertEquals(0, MediaRecycle.device(a).size());
      assertFalse(controller.busy);
    }
  }

  @Test
  public void realProviderTransitionMovesToBinRestoresAndDeletes() throws Exception {
    provider.states.put(1L, 0);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleController controller = new RecycleController(a, null);
      provider.states.put(1L, 1);
      complete(controller, MediaRecycle.Action.TRASH, photo(1));
      drain(a);
      assertEquals(0, a.media.size());
      assertEquals(1, MediaRecycle.device(a).size());
      provider.states.put(1L, 0);
      complete(controller, MediaRecycle.Action.RESTORE, photo(1));
      drain(a);
      assertEquals(1, a.media.size());
      assertEquals(0, MediaRecycle.device(a).size());
      provider.states.remove(1L);
      complete(controller, MediaRecycle.Action.DELETE, photo(1));
      drain(a);
      assertEquals(0, a.media.size());
      assertEquals(
          MediaRecycle.State.MISSING, MediaRecycle.state(a.getContentResolver(), photo(1)));
      assertEquals(
          0,
          provider.deletes); // Mutations are Android consent operations, never local filtering or
      // direct resolver.delete.
    }
  }

  @Test
  public void partialSuccessLeavesUnchangedPhotoInLibrary() throws Exception {
    provider.states.put(1L, 1);
    provider.states.put(2L, 0);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleController controller = new RecycleController(a, null);
      controller.pending = MediaRecycle.Action.TRASH;
      controller.pendingUris.add(photo(1));
      controller.pendingUris.add(photo(2));
      controller.result(RecycleController.REQUEST, Activity.RESULT_OK);
      drain(a);
      assertEquals(1, a.media.size());
      assertEquals(1, MediaRecycle.device(a).size());
      assertEquals(
          MediaRecycle.State.PRESENT, MediaRecycle.state(a.getContentResolver(), photo(2)));
    }
  }

  @Test
  public void pendingConsentSurvivesSavedActivityState() throws Exception {
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleController original = new RecycleController(a, null);
      original.pending = MediaRecycle.Action.RESTORE;
      original.pendingUris.add(photo(8));
      Bundle state = new Bundle();
      original.save(state);
      RecycleController restored = new RecycleController(a, state);
      assertEquals(MediaRecycle.Action.RESTORE, restored.pending);
      assertEquals(Collections.singletonList(photo(8)), restored.pendingUris);
      assertTrue(restored.busy);
    }
  }

  void complete(RecycleController c, MediaRecycle.Action action, Uri uri) {
    c.pending = action;
    c.pendingUris.clear();
    c.pendingUris.add(uri);
    c.result(RecycleController.REQUEST, Activity.RESULT_OK);
  }

  void drain(ModernActivity a) throws Exception {
    a.ai.worker.submit(() -> {}).get();
    for (int i = 0; i < 3; i++) {
      a.io.submit(() -> {}).get();
      Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
  }

  @Test
  public void deviceChangesRefreshTheVisibleGalleryWithoutLocalTombstones() throws Exception {
    provider.states.put(1L, 0);
    Shadows.shadowOf(RuntimeEnvironment.getApplication())
        .grantPermissions(android.Manifest.permission.READ_EXTERNAL_STORAGE);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      assertEquals(1, a.media.size());
      provider.states.put(1L, 1);
      a.getContentResolver().notifyChange(photo(1), null);
      Shadows.shadowOf(Looper.getMainLooper())
          .idleFor(600, java.util.concurrent.TimeUnit.MILLISECONDS);
      drain(a);
      assertEquals(0, a.media.size());
      assertEquals(1, MediaRecycle.device(a).size());
    }
  }

  File backup(Context c, String id, boolean deleted) throws Exception {
    File meta = new File(Store.trash(c), id + ".json");
    Files.write(new File(Store.trash(c), id + ".bin").toPath(), new byte[] {4, 2, 9});
    Store.writeMetadata(
        meta,
        new JSONObject()
            .put("name", id + ".jpg")
            .put("mime", "image/jpeg")
            .put("source", "content://fixture/source")
            .put("tree", "content://fixture/tree/root")
            .put("time", 1)
            .put("deleted", deleted));
    return meta;
  }

  @Test
  public void privateBackupsAreSeparateAndDeletionOnlyRemovesTheAppCopy() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    File meta = backup(c, "one", true);
    backup(c, "two", false);
    Files.write(new File(Store.trash(c), "broken.json").toPath(), "{}".getBytes());
    var entries = MediaRecycle.backups(c);
    assertEquals(2, entries.size());
    assertTrue(entries.stream().anyMatch(e -> e.confirmedBackup));
    assertTrue(entries.stream().anyMatch(e -> !e.confirmedBackup));
    Store.removeBackup(c, meta);
    assertFalse(meta.exists());
    assertEquals(1, MediaRecycle.backups(c).size());
    assertEquals(0, provider.deletes);
  }

  @Test
  public void privateBackupDeletionRejectsPathsOutsideItsOwnBin() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    File outside = new File(c.getCacheDir(), "outside.json");
    Files.write(outside.toPath(), "keep".getBytes());
    assertThrows(IOException.class, () -> Store.removeBackup(c, outside));
    assertTrue(outside.exists());
  }

  @Test
  public void recycleBinKeepsActionsVisibleAndOffersRealDeviceAndBackupTabs() throws Exception {
    provider.states.put(1L, 1);
    try (var activity = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = activity.get();
      drain(a);
      RecycleBinDialog bin = new RecycleBinDialog(a, a.recycle);
      bin.show();
      drain(a);
      ViewGroup content = bin.getWindow().getDecorView().findViewById(android.R.id.content);
      View root = content.getChildAt(0);
      root.measure(
          View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
      root.layout(0, 0, 320, 640);
      assertFalse(bin.backups);
      assertEquals(1, bin.items.size());
      assertTrue(bin.remove.getBottom() > bin.remove.getTop());
      bin.toggle(bin.items.get(0));
      assertTrue(bin.restore.isEnabled());
      assertTrue(bin.remove.isEnabled());
      Bitmap image = Bitmap.createBitmap(320, 640, Bitmap.Config.ARGB_8888);
      root.draw(new Canvas(image));
      File dir = new File("build/previews");
      dir.mkdirs();
      try (var out = new FileOutputStream(new File(dir, "recycle-bin-v17.png"))) {
        image.compress(Bitmap.CompressFormat.PNG, 100, out);
      }
      bin.dismiss();
    }
  }
}
