package il.luma.gallery;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.AtomicFile;
import android.util.Base64;
import android.widget.*;
import com.google.ai.edge.litertlm.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Opt-in on-device content search. The model download never includes media or queries. */
final class SemanticGallery {
  static final int PICK_MODEL = 79;
  static final long MODEL_BYTES = 387710976;
  private static final int DIMENSIONS = 256, BATCH = 80, RESULT_LIMIT = 60;
  private static final String MODEL_SHA =
      "92dcbea108899e5d6e30d919b0744f90d9967e80c67a4ab5503ac16d54f62eb0";
  private static final String MODEL_URL =
      "https://huggingface.co/litert-community/embeddinggemma-2-text-vision-440m-litert-lm/resolve/"
          + "effcd73adbfc2c8c3bcb7f971447df35d297fefa/embeddinggemma-2-text-vision-440m.litertlm";
  private final ModernActivity host;
  private final File directory, model, vectors;
  private final AtomicBoolean canceled = new AtomicBoolean();
  private boolean busy;
  private long lastSampleMs;
  private AlertDialog dialog;
  private TextView status;
  private EditText query;
  private Button install, importFile, scan, find, stop, remove;
  private static final String QUERY_PREFIX = "task: search query | text: ";

  SemanticGallery(ModernActivity host) {
    this.host = host;
    directory = new File(host.getFilesDir(), "semantic-gemma-v2");
    model = new File(directory, "text-vision.litertlm");
    vectors = new File(directory, "index-256");
  }

  void show() {
    if (dialog != null && dialog.isShowing()) return;
    LinearLayout page = host.column();
    page.setPadding(host.dp(12), 0, host.dp(12), 0);
    ScrollView scroll = new ScrollView(host);
    scroll.addView(page);
    status = host.text("חיפוש מקומי לפי מה שרואים בתמונות ובפריימים מסרטונים.", 14);
    page.addView(status);
    query = host.field(page, "תיאור לחיפוש", "", false);
    query.setSingleLine(true);
    query.setHint("למשל שקיעה מהחלון");
    query.setFilters(
        new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(200)});
    install = host.button("הורד מודל מקומי · 388 MB", () -> perform(this::download));
    importFile =
        host.button(
            "בחר קובץ מודל שהורדת",
            () ->
                host.startActivityForResult(
                    new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
                        .setType("*/*")
                        .addCategory(android.content.Intent.CATEGORY_OPENABLE)
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    PICK_MODEL));
    scan =
        host.button(
            "סרוק עד 80 פריטים נוספים",
            () -> {
              List<MainActivity.Media> snapshot = host.semanticCandidates();
              perform(() -> index(snapshot));
            });
    find =
        host.button(
            "חפש בפריטים שנסרקו",
            () -> {
              String text = query.getText().toString().trim();
              if (text.isEmpty()) {
                query.setError("כתוב תיאור קצר");
                return;
              }
              List<MainActivity.Media> snapshot = host.semanticCandidates();
              perform(() -> search(text, snapshot));
            });
    stop = host.button("עצור פעולה", this::pause);
    remove =
        host.button(
            "הסר מודל ומחק אינדקס",
            () ->
                new PrivacyDialogBuilder(host)
                    .setTitle("הסרת חיפוש חכם")
                    .setMessage("המודל והאינדקס המקומי יימחקו. התמונות והסרטונים נשארים במכשיר.")
                    .setPositiveButton("הסר", (d, n) -> perform(this::clear))
                    .setNegativeButton("ביטול", null)
                    .show());
    page.addView(install);
    page.addView(importFile);
    page.addView(scan);
    page.addView(find);
    page.addView(stop);
    page.addView(remove);
    dialog =
        new PrivacyDialogBuilder(host)
            .setTitle("חיפוש חכם · EmbeddingGemma 2")
            .setView(scroll)
            .setNegativeButton("סגירה", null)
            .show();
    dialog.setOnDismissListener(d -> pause());
    buttons();
  }

  private void buttons() {
    boolean supported =
        Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a")
            || Arrays.asList(Build.SUPPORTED_ABIS).contains("x86_64");
    boolean installed = model.length() == MODEL_BYTES;
    install.setEnabled(!busy && !installed && supported);
    importFile.setEnabled(!busy && !installed && supported);
    scan.setEnabled(!busy && installed && supported);
    find.setEnabled(!busy && installed && supported);
    stop.setEnabled(busy);
    remove.setEnabled(!busy && installed);
    if (!supported) status.setText("המנוע המקומי דורש מכשיר Android עם מעבד 64 ביט נתמך.");
  }

  interface Job {
    String run() throws Exception;
  }

  private void perform(Job job) {
    if (busy) return;
    busy = true;
    canceled.set(false);
    buttons();
    status.setText("מכין את המנוע המקומי…");
    host.io.execute(
        () -> {
          String message;
          try {
            message = job.run();
          } catch (Exception | LinkageError | OutOfMemoryError e) {
            message =
                canceled.get()
                    ? "הפעולה הופסקה"
                    : "הפעולה לא הושלמה. בדוק מקום פנוי ותאימות המכשיר.";
            if (e instanceof IOException && e.getMessage() != null && !canceled.get())
              message = e.getMessage();
          }
          String result = message;
          host.runOnUiThread(
              () -> {
                busy = false;
                if (host.destroyed) return;
                if (status != null) status.setText(result);
                if (install != null) buttons();
              });
        });
  }

  void pause() {
    canceled.set(true);
  }

  private void progress(String message) {
    host.runOnUiThread(
        () -> {
          if (!host.destroyed && dialog != null && dialog.isShowing()) status.setText(message);
        });
  }

  void importModel(android.net.Uri uri) {
    if (uri == null || !"content".equals(uri.getScheme()) || dialog == null) return;
    perform(
        () -> {
          try (InputStream in = host.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("לא ניתן לפתוח את קובץ המודל.");
            return installFrom(in);
          }
        });
  }

  private String download() throws Exception {
    HttpURLConnection request = (HttpURLConnection) new URL(MODEL_URL).openConnection();
    request.setConnectTimeout(20000);
    request.setReadTimeout(20000);
    try {
      if (request.getResponseCode() != 200)
        throw new IOException("הורדת המודל לא זמינה כרגע. אפשר לבחור קובץ מודל שהורדת.");
      try (InputStream in = request.getInputStream()) {
        return installFrom(in);
      }
    } finally {
      request.disconnect();
    }
  }

  private String installFrom(InputStream in) throws Exception {
    if (!directory.isDirectory() && !directory.mkdirs())
      throw new IOException("לא ניתן להכין תיקייה");
    if (directory.getUsableSpace() < MODEL_BYTES + 32_000_000)
      throw new IOException("אין מספיק מקום פנוי למודל.");
    File partial = new File(directory, "model.part");
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    try {
      long count = 0, reported = 0;
      try (OutputStream out = new FileOutputStream(partial)) {
        byte[] buffer = new byte[65536];
        for (int n; !canceled.get() && (n = in.read(buffer)) != -1; ) {
          count += n;
          if (count > MODEL_BYTES) throw new IOException("גודל המודל שהתקבל אינו תקין.");
          digest.update(buffer, 0, n);
          out.write(buffer, 0, n);
          if (count - reported >= 4_000_000) {
            progress("מתקין מודל · " + (count * 100 / MODEL_BYTES) + "%");
            reported = count;
          }
        }
      }
      if (canceled.get()) return "ההורדה נעצרה";
      if (count != MODEL_BYTES || !hex(digest.digest()).equals(MODEL_SHA))
        throw new IOException("אימות קובץ המודל נכשל.");
      if (!partial.renameTo(model)) throw new IOException("שמירת המודל נכשלה.");
      return "המודל הותקן. אפשר להתחיל לסרוק.";
    } finally {
      partial.delete();
    }
  }

  private EmbeddingEngine engine() {
    Backend.CPU cpu = new Backend.CPU(3, null);
    return new EmbeddingEngine(
        new EmbeddingEngineConfig(
            model.getAbsolutePath(),
            cpu,
            cpu,
            null,
            host.getCacheDir().getAbsolutePath(),
            null,
            null,
            null,
            null));
  }

  private float[] embed(EmbeddingEngine engine, InputData input) throws IOException {
    float[] vector =
        engine
            .computeEmbedding(List.of(input), new EmbeddingOptions(true, null, DIMENSIONS, null))
            .getEmbedding();
    if (vector.length != DIMENSIONS) throw new IOException("המנוע החזיר וקטור במידות לא צפויות.");
    for (float v : vector)
      if (!Float.isFinite(v)) throw new IOException("המנוע החזיר וקטור לא תקין.");
    return vector;
  }

  private String index(List<MainActivity.Media> snapshot) throws Exception {
    if (snapshot.isEmpty()) throw new IOException("אין תמונות או סרטונים זמינים לסריקה.");
    if (!vectors.isDirectory() && !vectors.mkdirs()) throw new IOException("לא ניתן להכין אינדקס.");
    int saved = 0, skipped = 0, attempted = 0;
    try (EmbeddingEngine engine = engine()) {
      engine.initialize();
      for (MainActivity.Media item : snapshot) {
        if (canceled.get() || attempted >= BATCH) break;
        File key = vectorFile(item);
        if (key.isFile()) continue;
        attempted++;
        long start = android.os.SystemClock.elapsedRealtime();
        byte[] picture;
        try {
          picture = preview(item);
        } catch (Exception e) {
          skipped++;
          continue;
        }
        float[] embedding = embed(engine, new InputData.Image(picture));
        lastSampleMs = android.os.SystemClock.elapsedRealtime() - start;
        if (canceled.get()) break;
        save(key, embedding);
        progress("נסרקו " + (++saved) + " פריטים · פריט אחרון " + lastSampleMs + " מ״ש");
      }
    }
    return (canceled.get() ? "הסריקה נעצרה. " : "")
        + saved
        + " פריטים חדשים · "
        + skipped
        + " לא נקראו"
        + (lastSampleMs > 0 ? " · זמן לפריט האחרון " + lastSampleMs + " מ״ש" : "");
  }

  private byte[] preview(MainActivity.Media media) throws Exception {
    Bitmap bitmap;
    if (media.video()) {
      try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
        retriever.setDataSource(host, media.uri);
        bitmap =
            retriever.getScaledFrameAtTime(
                media.duration > 0 ? media.duration * 500 : -1,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                448,
                448);
      }
    } else bitmap = MediaAccess.decode(host, media.uri, 448);
    if (bitmap == null) throw new IOException("אין תצוגה זמינה לקובץ");
    try {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 86, out))
        throw new IOException("קידוד תמונה נכשל");
      return out.toByteArray();
    } finally {
      bitmap.recycle();
    }
  }

  private String search(String text, List<MainActivity.Media> snapshot) throws Exception {
    if (!vectors.isDirectory()) return "סרוק פריטים לפני החיפוש.";
    float[] queryVector;
    try (EmbeddingEngine engine = engine()) {
      engine.initialize();
      queryVector = embed(engine, new InputData.Text(QUERY_PREFIX + text));
    }
    Map<String, Double> hits = new HashMap<>();
    for (MainActivity.Media item : snapshot) {
      if (canceled.get()) return "החיפוש נעצר.";
      float[] row = read(vectorFile(item));
      if (row != null) hits.put(item.uri.toString(), AiIndex.cosine(queryVector, row));
    }
    Map<String, Double> ranked = new LinkedHashMap<>();
    hits.entrySet().stream()
        .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
        .limit(RESULT_LIMIT)
        .forEach(row -> ranked.put(row.getKey(), row.getValue()));
    if (ranked.isEmpty()) return "אין פריטים מאונדקסים בתחום הגישה הנוכחי.";
    host.runOnUiThread(
        () -> {
          if (!host.destroyed && !canceled.get() && dialog != null && dialog.isShowing()) {
            dialog.dismiss();
            host.showSemanticResults(ranked);
          }
        });
    return ranked.size() + " תוצאות לפי דמיון";
  }

  private File vectorFile(MainActivity.Media media) throws Exception {
    byte[] key =
        MessageDigest.getInstance("SHA-256")
            .digest(OrganizeEngine.fingerprint(media).getBytes(StandardCharsets.UTF_8));
    return new File(vectors, hex(key));
  }

  private static void save(File key, float[] data) throws Exception {
    ByteBuffer bytes = ByteBuffer.allocate(DIMENSIONS * 4);
    for (float value : data) bytes.putFloat(value);
    String encrypted = PrivateData.encrypt(Base64.encodeToString(bytes.array(), Base64.NO_WRAP));
    AtomicFile target = new AtomicFile(key);
    FileOutputStream out = target.startWrite();
    try {
      out.write(encrypted.getBytes(StandardCharsets.UTF_8));
      target.finishWrite(out);
    } catch (IOException error) {
      target.failWrite(out);
      throw error;
    }
  }

  private static float[] read(File key) {
    if (!key.isFile() || key.length() > 4096) return null;
    try {
      String encrypted = new String(Files.readAllBytes(key.toPath()), StandardCharsets.UTF_8);
      ByteBuffer bytes =
          ByteBuffer.wrap(Base64.decode(PrivateData.decrypt(encrypted), Base64.NO_WRAP));
      if (bytes.remaining() != DIMENSIONS * 4) return null;
      float[] result = new float[DIMENSIONS];
      for (int i = 0; i < result.length; i++) result[i] = bytes.getFloat();
      return result;
    } catch (Exception error) {
      return null;
    }
  }

  private String clear() throws IOException {
    File[] files = vectors.listFiles();
    if (files != null)
      for (File file : files) if (!file.delete()) throw new IOException("חלק מהאינדקס לא נמחק.");
    Files.deleteIfExists(model.toPath());
    lastSampleMs = 0;
    return "המודל והאינדקס הוסרו.";
  }

  private static String hex(byte[] digest) {
    StringBuilder out = new StringBuilder(digest.length * 2);
    for (byte b : digest)
      out.append(Character.forDigit((b >> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
    return out.toString();
  }
}
