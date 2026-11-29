package il.luma.gallery;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.text.InputFilter;
import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import org.json.*;

final class StickerStudio {
  static final int PICK = 77, WA_IMPORT = 78, MAX = 30;
  static final String WHATSAPP = "com.whatsapp.intent.action.ENABLE_STICKER_PACK";
  private static final String TELEGRAM = "org.telegram.messenger.CREATE_STICKER_PACK";
  final ModernActivity host;
  boolean busy;

  StickerStudio(ModernActivity host) {
    this.host = host;
  }

  File drafts() {
    return new File(host.getFilesDir(), "lume-sticker-drafts");
  }

  static File published(Context c) {
    return new File(c.getFilesDir(), "lume-sticker-packs");
  }

  static String authority(Context c) {
    return c.getPackageName() + ".stickerpacks";
  }

  JSONArray items() {
    try {
      return new JSONArray(host.prefs.getString("stickerDrafts", "[]"));
    } catch (JSONException e) {
      return new JSONArray();
    }
  }

  void showPack() {
    JSONArray items = items();
    var page = host.column();
    page.setPadding(host.dp(16), 0, host.dp(16), 0);
    ScrollView scroll = new ScrollView(host);
    scroll.addView(page);
    android.app.AlertDialog[] dialog = new android.app.AlertDialog[1];
    page.addView(host.text(items.length() + " סטיקרים בטיוטה", 14));
    for (int i = 0; i < items.length(); i++) {
      JSONObject item = items.optJSONObject(i);
      if (item == null) continue;
      int index = i;
      String label = item.optString("emoji", "😀") + "  " + item.optString("caption");
      LinearLayout row = host.row();
      row.addView(
          host.button(
              label,
              () -> {
                dialog[0].dismiss();
                loadDraft(item);
              }),
          new LinearLayout.LayoutParams(0, -2, 1));
      row.addView(
          host.iconButton(
              "trash",
              "הסר מהטיוטה",
              () -> {
                JSONArray next = items();
                JSONObject removed = next.optJSONObject(index);
                if (removed == null || !removed.optString("id").equals(item.optString("id")))
                  return;
                next.remove(index);
                if (host.prefs.edit().putString("stickerDrafts", next.toString()).commit())
                  source(item).delete();
                dialog[0].dismiss();
                showPack();
              }));
      page.addView(row);
    }
    page.addView(
        host.button(
            "הוסף תמונה מהמכשיר",
            () -> {
              dialog[0].dismiss();
              host.startActivityForResult(
                  new Intent(Intent.ACTION_OPEN_DOCUMENT)
                      .setType("image/*")
                      .addCategory(Intent.CATEGORY_OPENABLE)
                      .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                  PICK);
            }));
    Button wa =
        host.button(
            "הוסף חבילה ל־WhatsApp",
            () -> {
              dialog[0].dismiss();
              namePack();
            });
    wa.setEnabled(items.length() >= 3);
    page.addView(wa);
    if (items.length() < 3) page.addView(host.text("לחבילת WhatsApp דרושים לפחות 3 סטיקרים.", 12));
    Button tg =
        host.button(
            "צור חבילה ב־Telegram",
            () -> {
              dialog[0].dismiss();
              export(false, "Lume");
            });
    tg.setEnabled(items.length() > 0);
    page.addView(tg);
    dialog[0] =
        new PrivacyDialogBuilder(host)
            .setTitle("סטודיו סטיקרים")
            .setView(scroll)
            .setNegativeButton("סגירה", null)
            .show();
  }

  private File source(JSONObject item) {
    return new File(drafts(), item.optString("id") + ".png");
  }

  void openPhoto(Uri uri, boolean cutout) {
    host.io.execute(
        () -> {
          try {
            Bitmap bitmap = host.decode(uri, 1024);
            host.runOnUiThread(
                () -> {
                  if (!host.destroyed) edit(bitmap, null, cutout);
                });
          } catch (Exception e) {
            host.runOnUiThread(() -> host.message("סטיקר", "לא ניתן לקרוא את התמונה."));
          }
        });
  }

  private void loadDraft(JSONObject item) {
    host.io.execute(
        () -> {
          Bitmap bitmap = BitmapFactory.decodeFile(source(item).getAbsolutePath());
          host.runOnUiThread(
              () -> {
                if (host.destroyed) return;
                if (bitmap == null) host.message("סטיקר", "תמונת הטיוטה אינה זמינה.");
                else edit(bitmap, item, false);
              });
        });
  }

  void edit(Bitmap source, JSONObject existing, boolean cutout) {
    if (existing == null && items().length() >= MAX) {
      host.message("סטיקר", "אפשר להוסיף עד 30 סטיקרים לחבילה.");
      return;
    }
    Bitmap material = source;
    if (cutout) {
      try {
        material = SubjectCutout.tight(source);
      } catch (IOException e) {
        host.message("סטיקר", e.getMessage());
        return;
      }
    }
    final Bitmap image = material;
    LinearLayout form = host.column();
    form.setPadding(host.dp(16), 0, host.dp(16), 0);
    ScrollView scroll = new ScrollView(host);
    scroll.addView(form);
    ImageView preview = new ImageView(host);
    preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
    preview.setBackground(host.rounded(host.card, 18));
    form.addView(preview, new LinearLayout.LayoutParams(-1, host.dp(180)));
    EditText caption =
        host.field(
            form, "טקסט על הסטיקר", existing == null ? "" : existing.optString("caption"), false);
    caption.setSingleLine(true);
    caption.setFilters(new InputFilter[] {new InputFilter.LengthFilter(28)});
    EditText emoji =
        host.field(
            form,
            "אימוג׳י לשיוך",
            existing == null ? "😀" : existing.optString("emoji", "😀"),
            false);
    emoji.setSingleLine(true);
    emoji.setFilters(new InputFilter[] {new InputFilter.LengthFilter(16)});
    CheckBox outline = new CheckBox(host);
    outline.setText("מסגרת לבנה");
    outline.setChecked(existing == null || existing.optBoolean("outline", true));
    form.addView(outline);
    form.addView(host.text("גודל בתוך הסטיקר", 12));
    SeekBar scale = new SeekBar(host);
    scale.setMax(40);
    scale.setProgress(existing == null ? 40 : existing.optInt("scale", 40));
    form.addView(scale, new LinearLayout.LayoutParams(-1, host.dp(48)));
    Runnable refresh =
        () ->
            preview.setImageBitmap(
                render(
                    image, caption.getText().toString(), outline.isChecked(), scale.getProgress()));
    outline.setOnCheckedChangeListener((button, checked) -> refresh.run());
    scale.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int value, boolean user) {
            if (user) refresh.run();
          }

          public void onStartTrackingTouch(SeekBar bar) {}

          public void onStopTrackingTouch(SeekBar bar) {}
        });
    caption.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            refresh.run();
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    refresh.run();
    new PrivacyDialogBuilder(host)
        .setTitle("עריכת סטיקר")
        .setView(scroll)
        .setPositiveButton(
            "שמור לחבילה",
            (dialog, button) ->
                saveDraft(
                    image,
                    existing,
                    caption.getText().toString(),
                    emoji.getText().toString(),
                    outline.isChecked(),
                    scale.getProgress()))
        .setNegativeButton("ביטול", null)
        .show();
  }

  static Bitmap render(Bitmap source, String caption, boolean outline, int size) {
    Bitmap result = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
    Canvas canvas = new Canvas(result);
    float box = caption.isBlank() ? 472 : 400;
    float unit = box * (.6f + size / 100f) / Math.max(source.getWidth(), source.getHeight());
    float w = source.getWidth() * unit, h = source.getHeight() * unit;
    float center = caption.isBlank() ? 256 : 218;
    RectF target = new RectF(256 - w / 2, center - h / 2, 256 + w / 2, center + h / 2);
    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    if (outline) {
      paint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
      for (int i = 0; i < 8; i++) {
        canvas.save();
        double angle = Math.PI * i / 4;
        canvas.translate((float) Math.cos(angle) * 5, (float) Math.sin(angle) * 5);
        canvas.drawBitmap(source, null, target, paint);
        canvas.restore();
      }
      paint.setColorFilter(null);
    }
    canvas.drawBitmap(source, null, target, paint);
    if (!caption.isBlank()) {
      android.text.TextPaint text = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
      text.setTypeface(Typeface.DEFAULT_BOLD);
      text.setTextSize(42);
      if (text.measureText(caption) > 458) text.setTextSize(42 * 458 / text.measureText(caption));
      text.setColor(Color.WHITE);
      text.setShadowLayer(5, 0, 2, Color.BLACK);
      var layout =
          android.text.StaticLayout.Builder.obtain(caption, 0, caption.length(), text, 472)
              .setAlignment(android.text.Layout.Alignment.ALIGN_CENTER)
              .setMaxLines(1)
              .build();
      canvas.translate(20, 430);
      layout.draw(canvas);
    }
    return result;
  }

  private void saveDraft(
      Bitmap bitmap, JSONObject existing, String caption, String emoji, boolean outline, int size) {
    host.work(
        () -> {
          JSONArray next = items();
          int index = next.length();
          String id = existing == null ? UUID.randomUUID().toString() : existing.getString("id");
          if (existing == null) {
            if (next.length() >= MAX) throw new IOException("החבילה מלאה.");
            File dir = drafts();
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("אין אחסון לטיוטה.");
            try (OutputStream out = new FileOutputStream(new File(dir, id + ".png"))) {
              if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                throw new IOException("הטיוטה לא נשמרה.");
            }
          } else {
            for (int i = 0; i < next.length(); i++)
              if (id.equals(next.getJSONObject(i).optString("id"))) {
                index = i;
                break;
              }
            if (index == next.length()) throw new IOException("הטיוטה הוסרה.");
          }
          next.put(
              index,
              new JSONObject()
                  .put("id", id)
                  .put("caption", caption)
                  .put("emoji", emoji.isBlank() ? "😀" : emoji.trim().replace(",", ""))
                  .put("outline", outline)
                  .put("scale", size));
          if (!host.prefs.edit().putString("stickerDrafts", next.toString()).commit())
            throw new IOException("הטיוטה לא נשמרה.");
          host.runOnUiThread(
              () -> {
                if (!host.destroyed) showPack();
              });
        });
  }

  private void namePack() {
    LinearLayout form = host.column();
    EditText title = host.field(form, "שם החבילה", "Lume", false);
    title.setSingleLine(true);
    title.setFilters(new InputFilter[] {new InputFilter.LengthFilter(48)});
    new PrivacyDialogBuilder(host)
        .setTitle("חבילה ל־WhatsApp")
        .setView(form)
        .setPositiveButton(
            "המשך",
            (dialog, option) ->
                export(
                    true,
                    title.getText().toString().isBlank()
                        ? "Lume"
                        : title.getText().toString().trim()))
        .setNegativeButton("ביטול", null)
        .show();
  }

  static byte[] webp(Bitmap sticker) throws IOException {
    for (int quality = 92; quality >= 12; quality -= 10) {
      ByteArrayOutputStream data = new ByteArrayOutputStream();
      if (!sticker.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, data)) break;
      if (data.size() <= 100 * 1024) return data.toByteArray();
    }
    throw new IOException("סטיקר גדול מדי. הקטן את התמונה או הסר פרטים.");
  }

  private void export(boolean wa, String title) {
    if (busy) return;
    JSONArray items = items();
    if (items.length() < (wa ? 3 : 1)) return;
    busy = true;
    host.work(
        () -> {
          String id = UUID.randomUUID().toString();
          File root = wa ? published(host) : new File(host.getCacheDir(), "lume-telegram-stickers");
          File folder = new File(root, id);
          if (!folder.mkdirs()) {
            host.runOnUiThread(() -> busy = false);
            throw new IOException("אין אחסון לקובצי הסטיקרים.");
          }
          JSONArray manifest = new JSONArray();
          ArrayList<Uri> files = new ArrayList<>();
          ArrayList<String> emojis = new ArrayList<>();
          try {
            for (int i = 0; i < items.length(); i++) {
              JSONObject item = items.getJSONObject(i);
              Bitmap input = BitmapFactory.decodeFile(source(item).getAbsolutePath());
              if (input == null) throw new IOException("אחת מתמונות הטיוטה חסרה.");
              Bitmap sticker =
                  render(
                      input,
                      item.optString("caption"),
                      item.optBoolean("outline"),
                      item.optInt("scale", 40));
              input.recycle();
              File asset = new File(folder, "sticker-" + i + ".webp");
              try {
                Files.write(asset.toPath(), webp(sticker));
                if (wa && i == 0) {
                  Bitmap tray = Bitmap.createScaledBitmap(sticker, 96, 96, true);
                  try (OutputStream out = new FileOutputStream(new File(folder, "tray.png"))) {
                    if (!tray.compress(Bitmap.CompressFormat.PNG, 100, out))
                      throw new IOException("שמירת סמל החבילה נכשלה.");
                  } finally {
                    tray.recycle();
                  }
                }
              } finally {
                sticker.recycle();
              }
              String emoji = item.optString("emoji", "😀");
              manifest.put(
                  new JSONObject()
                      .put("file", asset.getName())
                      .put("emoji", emoji)
                      .put("text", item.optString("caption")));
              if (!wa)
                files.add(
                    FileProvider.getUriForFile(
                        host, host.getPackageName() + ".sticker-share", asset));
              emojis.add(emoji);
            }
            if (wa)
              Files.write(
                  new File(folder, "pack.json").toPath(),
                  new JSONObject()
                      .put("name", title)
                      .put("items", manifest)
                      .toString()
                      .getBytes(java.nio.charset.StandardCharsets.UTF_8));
          } catch (Exception error) {
            File[] remnants = folder.listFiles();
            if (remnants != null) for (File file : remnants) file.delete();
            folder.delete();
            throw error;
          } finally {
            host.runOnUiThread(() -> busy = false);
          }
          host.runOnUiThread(
              () -> {
                if (host.destroyed) return;
                try {
                  if (wa) {
                    Intent request =
                        new Intent(WHATSAPP)
                            .putExtra("sticker_pack_id", id)
                            .putExtra("sticker_pack_authority", authority(host))
                            .putExtra("sticker_pack_name", title);
                    try {
                      host.startActivityForResult(request.setPackage("com.whatsapp"), WA_IMPORT);
                    } catch (ActivityNotFoundException unavailable) {
                      host.startActivityForResult(
                          request.setPackage("com.whatsapp.w4b"), WA_IMPORT);
                    }
                  } else {
                    Intent intent =
                        new Intent(TELEGRAM)
                            .setType("image/webp")
                            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, files)
                            .putStringArrayListExtra("STICKER_EMOJIS", emojis)
                            .putExtra("IMPORTER", host.getPackageName())
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    ClipData clip = ClipData.newRawUri("Lume stickers", files.get(0));
                    for (int i = 1; i < files.size(); i++)
                      clip.addItem(new ClipData.Item(files.get(i)));
                    intent.setClipData(clip);
                    try {
                      host.startActivity(intent.setPackage("org.telegram.messenger"));
                    } catch (ActivityNotFoundException unavailable) {
                      host.startActivity(intent.setPackage("org.telegram.messenger.web"));
                    }
                  }
                } catch (ActivityNotFoundException error) {
                  host.message(
                      "ייבוא סטיקרים",
                      wa
                          ? "לא נמצא WhatsApp שתומך בייבוא חבילות."
                          : "לא נמצא Telegram שתומך בייבוא חבילות.");
                }
              });
        });
  }
}
