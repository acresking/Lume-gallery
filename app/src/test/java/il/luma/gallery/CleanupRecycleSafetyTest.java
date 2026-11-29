package il.luma.gallery;

import static org.junit.Assert.*;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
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
@Config(sdk = 30, shadows = CleanupRecycleSafetyTest.Documents.class)
public class CleanupRecycleSafetyTest {
  static File source, restored, corrupt;
  static boolean deleteAllowed, corruptReads, interruptOnVerify;
  static int creates, deletes;
  static long modified;
  static final Uri TREE = Uri.parse("content://cleanup.fixture/tree/root");

  @Implements(DocumentsContract.class)
  public static class Documents {
    @Implementation
    protected static boolean deleteDocument(ContentResolver resolver, Uri uri) {
      deletes++;
      if (!deleteAllowed) return false;
      return (uri.getLastPathSegment().equals("source") ? source : restored).delete();
    }

    @Implementation
    protected static Uri createDocument(
        ContentResolver resolver, Uri parent, String mime, String name) {
      creates++;
      return Uri.parse("content://cleanup.fixture/tree/root/document/restored");
    }
  }

  static class Provider extends ContentProvider {
    public boolean onCreate() {
      return true;
    }

    public String getType(Uri uri) {
      return "image/jpeg";
    }

    public Uri insert(Uri uri, ContentValues values) {
      return null;
    }

    public int update(Uri uri, ContentValues values, String where, String[] args) {
      return 0;
    }

    public int delete(Uri uri, String where, String[] args) {
      return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
      File file = "source".equals(uri.getLastPathSegment()) ? source : restored;
      if (mode.startsWith("w"))
        return ParcelFileDescriptor.open(
            file,
            ParcelFileDescriptor.MODE_CREATE
                | ParcelFileDescriptor.MODE_TRUNCATE
                | ParcelFileDescriptor.MODE_READ_WRITE);
      if (file == restored && corruptReads) file = corrupt;
      return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    public Cursor query(Uri uri, String[] cols, String where, String[] args, String sort) {
      if (interruptOnVerify && "source".equals(uri.getLastPathSegment()))
        Thread.currentThread().interrupt();
      MatrixCursor cursor = new MatrixCursor(cols);
      if (!source.exists()) return cursor;
      Object[] row = new Object[cols.length];
      for (int i = 0; i < cols.length; i++)
        switch (cols[i]) {
          case "document_id":
            row[i] = "source";
            break;
          case "_display_name":
            row[i] = "photo.jpg";
            break;
          case "mime_type":
            row[i] = "image/jpeg";
            break;
          case "last_modified":
            row[i] = modified;
            break;
          case "_size":
            row[i] = source.length();
            break;
        }
      cursor.addRow(row);
      return cursor;
    }
  }

  @Before
  public void setup() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    source = new File(c.getCacheDir(), "fixture-source.jpg");
    restored = new File(c.getCacheDir(), "fixture-restored.jpg");
    corrupt = new File(c.getCacheDir(), "fixture-corrupt.jpg");
    Files.write(source.toPath(), new byte[] {5, 2, 8, 9});
    Files.write(corrupt.toPath(), new byte[] {0});
    deleteAllowed = true;
    interruptOnVerify = false;
    corruptReads = false;
    creates = deletes = 0;
    modified = System.currentTimeMillis() - 60L * 24 * 60 * 60 * 1000;
    Provider provider = new Provider();
    android.content.pm.ProviderInfo info = new android.content.pm.ProviderInfo();
    info.authority = "cleanup.fixture";
    provider.attachInfo(c, info);
    ShadowContentResolver.registerProviderInternal("cleanup.fixture", provider);
  }

  JSONObject rule() throws Exception {
    return new JSONObject()
        .put("tree", TREE.toString())
        .put("days", 7)
        .put("type", "all")
        .put("recursive", false);
  }

  File onlyMeta(Context c) {
    File[] files = Store.trash(c).listFiles((d, n) -> n.endsWith(".json"));
    assertEquals(1, files.length);
    return files[0];
  }

  @Test
  public void cleanupActuallyDeletesSourceOnlyAfterVerifiedBackup() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    assertEquals(1, Store.clean(c, rule()));
    assertFalse(source.exists());
    File meta = onlyMeta(c);
    assertTrue(Store.metadata(meta).getBoolean("deleted"));
    assertArrayEquals(
        new byte[] {5, 2, 8, 9}, Files.readAllBytes(Store.backupData(c, meta).toPath()));
  }

  @Test
  public void refusedProviderDeleteKeepsSourceAndRecoverableBackup() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    deleteAllowed = false;
    assertThrows(IOException.class, () -> Store.clean(c, rule()));
    assertTrue(source.exists());
    File meta = onlyMeta(c);
    assertFalse(Store.metadata(meta).getBoolean("deleted"));
    assertTrue(Store.backupData(c, meta).exists());
  }

  @Test
  public void restoreWritesVerifiedBytesAndRemovesOnlyBackupAfterSuccess() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    Store.clean(c, rule());
    File meta = onlyMeta(c);
    Store.restore(c, meta);
    assertArrayEquals(new byte[] {5, 2, 8, 9}, Files.readAllBytes(restored.toPath()));
    assertFalse(meta.exists());
    assertTrue(MediaRecycle.backups(c).isEmpty());
  }

  @Test
  public void failedRestoreKeepsTheOnlyGoodBackupAndRemovesBadDestination() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    Store.clean(c, rule());
    File meta = onlyMeta(c);
    corruptReads = true;
    assertThrows(IOException.class, () -> Store.restore(c, meta));
    assertTrue(meta.exists());
    assertArrayEquals(
        new byte[] {5, 2, 8, 9}, Files.readAllBytes(Store.backupData(c, meta).toPath()));
    assertFalse(restored.exists());
  }

  @Test
  public void restoreDoesNotDuplicateAnIdenticalOriginalAfterInterruptedCleanup() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    deleteAllowed = false;
    assertThrows(IOException.class, () -> Store.clean(c, rule()));
    File meta = onlyMeta(c);
    Store.restore(c, meta);
    assertTrue(source.exists());
    assertEquals(0, creates);
    assertFalse(meta.exists());
  }

  @Test
  public void deletingUncertainBackupDoesNotDeleteAnotherOriginal() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    deleteAllowed = false;
    assertThrows(IOException.class, () -> Store.clean(c, rule()));
    File meta = onlyMeta(c);
    int before = deletes;
    Store.removeBackup(c, meta);
    assertTrue(source.exists());
    assertEquals(before, deletes);
    assertFalse(meta.exists());
  }

  @Test
  public void atomicMetadataUpdatesKeepReadableRecords() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    File meta = new File(Store.trash(c), "atomic.json");
    Store.writeMetadata(meta, new JSONObject().put("deleted", false));
    Store.writeMetadata(meta, new JSONObject().put("deleted", true));
    assertTrue(Store.metadata(meta).getBoolean("deleted"));
  }

  @Test
  public void canceledCleanupDoesNotDeleteAnySource() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    Thread.currentThread().interrupt();
    try {
      assertEquals(0, Store.clean(c, rule()));
      assertTrue(source.exists());
      assertEquals(0, deletes);
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  public void interruptionDuringVerificationRetainsOriginalAndBackup() throws Exception {
    Context c = RuntimeEnvironment.getApplication();
    interruptOnVerify = true;
    try {
      assertThrows(InterruptedIOException.class, () -> Store.clean(c, rule()));
      assertTrue(source.exists());
      assertEquals(0, deletes);
      File meta = onlyMeta(c);
      assertTrue(Store.backupData(c, meta).isFile());
    } finally {
      Thread.interrupted();
    }
  }

  @Test
  public void interruptedCopyStopsBeforeWritingOutput() throws Exception {
    ByteArrayOutputStream output = new ByteArrayOutputStream();
    Thread.currentThread().interrupt();
    try {
      assertThrows(
          InterruptedIOException.class,
          () -> Store.copy(new ByteArrayInputStream(new byte[] {1, 2, 3}), output));
      assertEquals(0, output.size());
    } finally {
      Thread.interrupted();
    }
  }
}
