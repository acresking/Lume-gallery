package il.luma.gallery;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.widget.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.function.BiConsumer;

final class MediaFileActions {
  static final int PICK = 75, WRITE = 76;
  static final String[] PHOTO_FORMATS = {"JPEG · .jpg", "PNG · .png", "WebP · .webp"};
  static final String[] VIDEO_FORMATS = {"וידאו MP4 · .mp4", "שמע M4A · .m4a"};

  static String extension(String name) {
    int dot = name.lastIndexOf('.');
    return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : "";
  }

  static String base(String name) {
    String ext = extension(name);
    return ext.isEmpty() ? name : name.substring(0, name.length() - ext.length() - 1);
  }

  static String fileName(String input, String extension) {
    String name = input.trim();
    if (!extension.isEmpty()
        && name.toLowerCase(Locale.ROOT).endsWith("." + extension.toLowerCase(Locale.ROOT)))
      name = name.substring(0, name.length() - extension.length() - 1).trim();
    if (name.isEmpty()
        || name.startsWith(".")
        || name.endsWith(".")
        || name.indexOf('/') >= 0
        || name.indexOf('\\') >= 0
        || name.codePoints()
            .anyMatch(
                cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT))
      throw new IllegalArgumentException("הזן שם קובץ תקין, בלי נתיב");
    String result = extension.isEmpty() ? name : name + "." + extension;
    if (result.getBytes(StandardCharsets.UTF_8).length > 220)
      throw new IllegalArgumentException("שם הקובץ ארוך מדי");
    return result;
  }

  static void export(
      ModernActivity host,
      MainActivity.Media media,
      String[] formats,
      String[] extensions,
      int initial,
      BiConsumer<String, Integer> save) {
    var form = host.column();
    form.setPadding(host.dp(20), host.dp(8), host.dp(20), 0);
    EditText name = host.field(form, "שם העותק", base(media.name) + " – ערוך", false);
    name.setSingleLine(true);
    name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
    Spinner format = new Spinner(host);
    format.setContentDescription("פורמט וסיומת הפלט");
    ArrayAdapter<String> choices =
        new ArrayAdapter<>(host, android.R.layout.simple_spinner_dropdown_item, formats);
    format.setAdapter(choices);
    format.setSelection(initial);
    form.addView(format, new LinearLayout.LayoutParams(-1, host.dp(52)));
    if (media.mime.equals("image/gif")
        || media.mime.equals("image/webp")
        || media.mime.equals("image/apng"))
      form.addView(host.text("בייצוא מהעורך נשמר פריים כתמונה סטטית.", 13));
    AlertDialog dialog =
        new PrivacyDialogBuilder(host)
            .setTitle("שם ופורמט ליצוא")
            .setView(form)
            .setPositiveButton("יצוא", null)
            .setNegativeButton("ביטול", null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              try {
                int selected = format.getSelectedItemPosition();
                String file = fileName(name.getText().toString(), extensions[selected]);
                dialog.dismiss();
                save.accept(file, selected);
              } catch (IllegalArgumentException e) {
                name.setError(e.getMessage());
              }
            });
  }

  static void edit(ModernActivity host, MainActivity.Media media) {
    new PrivacyDialogBuilder(host)
        .setTitle("עריכת קובץ")
        .setItems(
            new String[] {"שינוי שם הקובץ", "המרה ויצוא לפורמט אחר"},
            (dialog, option) -> {
              if (option == 0) renamePrompt(host, media);
              else if (media.video()) host.openVideoWork(media, "export");
              else host.openPhotoWork(media, "export");
            })
        .setNegativeButton("סגירה", null)
        .show();
  }

  private static void renamePrompt(ModernActivity host, MainActivity.Media item) {
    var form = host.column();
    form.setPadding(host.dp(20), host.dp(8), host.dp(20), 0);
    EditText name = host.field(form, "שם הקובץ", base(item.name), false);
    name.setSingleLine(true);
    String extension = extension(item.name);
    form.addView(
        host.text(
            extension.isEmpty()
                ? "להוספת סיומת לפי פורמט, השתמש בהמרה."
                : "סיומת נוכחית: ." + extension + " · לשינוי פורמט השתמש בהמרה.",
            13));
    AlertDialog dialog =
        new PrivacyDialogBuilder(host)
            .setTitle("שינוי שם הקובץ")
            .setView(form)
            .setPositiveButton("שמירה", null)
            .setNegativeButton("ביטול", null)
            .show();
    dialog
        .getButton(AlertDialog.BUTTON_POSITIVE)
        .setOnClickListener(
            v -> {
              try {
                String next = fileName(name.getText().toString(), extension);
                dialog.dismiss();
                if (!next.equals(item.name)) host.renameMedia(item, next, true);
              } catch (IllegalArgumentException e) {
                name.setError(e.getMessage());
              }
            });
  }

  static void rename(Context context, Uri uri, String next) throws IOException {
    if (DocumentsContract.isDocumentUri(context, uri)) {
      if (DocumentsContract.renameDocument(context.getContentResolver(), uri, next) == null)
        throw new IOException("ספק הקבצים לא אפשר שינוי שם");
      return;
    }
    if (!"media".equals(uri.getAuthority()) || uri.getPathSegments().size() != 4)
      throw new IOException("מקור הקובץ אינו מאפשר שינוי שם. אפשר לייצא עותק עם שם חדש.");
    ContentValues values = new ContentValues();
    values.put(MediaStore.MediaColumns.DISPLAY_NAME, next);
    if (context.getContentResolver().update(uri, values, null, null) != 1)
      throw new IOException("שם הקובץ לא עודכן");
  }

  static MainActivity.Media read(Context context, Uri uri, String suppliedMime) throws IOException {
    if (uri == null || !"content".equals(uri.getScheme()))
      throw new IOException("בחר קובץ דרך דפדפן הקבצים של Android");
    var media = new MainActivity.Media();
    media.uri = uri;
    media.name = "מדיה";
    media.path = "";
    try (Cursor cursor =
        context
            .getContentResolver()
            .query(
                uri,
                new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE},
                null,
                null,
                null)) {
      if (cursor != null && cursor.moveToFirst()) {
        int name = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        int size = cursor.getColumnIndex(OpenableColumns.SIZE);
        if (name >= 0 && !cursor.isNull(name)) media.name = cursor.getString(name);
        if (size >= 0 && !cursor.isNull(size)) media.size = cursor.getLong(size);
      }
    } catch (IllegalArgumentException ignored) {
      // Some content providers offer an input stream but no metadata projection.
    }
    media.mime = mime(media.name, context.getContentResolver().getType(uri), suppliedMime);
    if (media.mime == null) throw new IOException("סוג הקובץ לא זוהה כתמונה, סרטון או קובץ שמע");
    return media;
  }

  static String mime(String name, String provider, String intent) {
    String ext = extension(name).toLowerCase(Locale.ROOT);
    String known =
        switch (ext) {
          case "flac" -> "audio/flac";
          case "opus" -> "audio/opus";
          case "m4a", "m4b" -> "audio/mp4";
          case "wav" -> "audio/wav";
          case "ogg", "oga" -> "audio/ogg";
          case "aiff", "aif" -> "audio/aiff";
          case "gif" -> "image/gif";
          case "apng" -> "image/apng";
          case "mkv" -> "video/x-matroska";
          case "avi" -> "video/x-msvideo";
          case "mov" -> "video/quicktime";
          case "m4v" -> "video/mp4";
          case "m2ts", "mts", "ts" -> "video/mp2t";
          case "wmv", "asf" -> "video/x-ms-wmv";
          case "flv" -> "video/x-flv";
          case "heic", "heif", "avif", "webp" -> "image/" + ext;
          default -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        };
    // Providers sometimes label animated formats as generic or static image MIME types.
    if (ext.equals("gif") || ext.equals("apng") || ext.equals("webp")) return known;
    if (concreteMedia(provider)) return provider;
    if (concreteMedia(known)) return known;
    return concreteMedia(intent) ? intent : null;
  }

  private static boolean concreteMedia(String type) {
    return type != null
        && !type.endsWith("/*")
        && (type.startsWith("image/") || type.startsWith("video/") || type.startsWith("audio/"));
  }
}
