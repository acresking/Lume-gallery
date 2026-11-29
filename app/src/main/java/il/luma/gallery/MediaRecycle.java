package il.luma.gallery;

import android.app.PendingIntent;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

/**
 * Device MediaStore trash and separately labelled SAF cleanup backups. Never hides source files.
 */
final class MediaRecycle {
  enum Action {
    TRASH,
    RESTORE,
    DELETE
  }

  enum State {
    PRESENT,
    TRASHED,
    MISSING,
    UNKNOWN
  }

  static final int MAX_BATCH = 2000;

  static final class Entry {
    MainActivity.Media media;
    long expires;
    File metadata;
    boolean confirmedBackup;

    String key() {
      return metadata == null ? media.uri.toString() : "backup:" + metadata.getName();
    }
  }

  static ArrayList<Uri> validated(Collection<String> values) {
    LinkedHashSet<Uri> uris = new LinkedHashSet<>();
    for (String value : values) {
      Uri uri = Uri.parse(value);
      List<String> p = uri.getPathSegments();
      if (!"content".equals(uri.getScheme())
          || !"media".equals(uri.getAuthority())
          || p.size() != 4
          || !("images".equals(p.get(1)) || "video".equals(p.get(1)))
          || !"media".equals(p.get(2)))
        throw new IllegalArgumentException("הפריט אינו קובץ מדיה מקומי שניתן להעביר לסל המכשיר");
      try {
        if (Long.parseLong(p.get(3)) < 0) throw new NumberFormatException();
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("מזהה מדיה אינו תקין");
      }
      uris.add(uri);
    }
    if (uris.isEmpty() || uris.size() > MAX_BATCH)
      throw new IllegalArgumentException("בחר 1–2000 פריטים בכל פעולה");
    return new ArrayList<>(uris);
  }

  static Bundle queryArgs(int trashMode) {
    Bundle args = new Bundle();
    args.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, trashMode);
    return args;
  }

  static State state(ContentResolver resolver, Uri uri) {
    try (Cursor c =
        resolver.query(
            uri,
            new String[] {MediaStore.MediaColumns.IS_TRASHED},
            queryArgs(MediaStore.MATCH_INCLUDE),
            null)) {
      if (c == null) return State.UNKNOWN;
      if (!c.moveToFirst()) return State.MISSING;
      return c.getInt(0) == 1 ? State.TRASHED : State.PRESENT;
    } catch (Exception e) {
      return State.UNKNOWN;
    }
  }

  static boolean eligible(Action action, State state) {
    return action == Action.TRASH ? state == State.PRESENT : state == State.TRASHED;
  }

  static boolean completed(Action action, State state) {
    return action == Action.TRASH
        ? state == State.TRASHED
        : action == Action.RESTORE ? state == State.PRESENT : state == State.MISSING;
  }

  static PendingIntent request(ContentResolver resolver, Action action, List<Uri> uris) {
    if (action == Action.DELETE) return MediaStore.createDeleteRequest(resolver, uris);
    return MediaStore.createTrashRequest(resolver, uris, action == Action.TRASH);
  }

  static ArrayList<Entry> device(Context context) throws IOException {
    Bundle args = queryArgs(MediaStore.MATCH_ONLY);
    args.putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "media_type IN (1,3)");
    args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_expires DESC, _id DESC");
    String[] projection = {
      "_id",
      "_display_name",
      "mime_type",
      "_size",
      "date_added",
      "relative_path",
      "media_type",
      "is_trashed",
      "date_expires",
      "volume_name"
    };
    ArrayList<Entry> out = new ArrayList<>();
    try (Cursor c =
        context
            .getContentResolver()
            .query(
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL),
                projection,
                args,
                null)) {
      if (c == null) throw new IOException("Android לא החזיר מידע על סל המחזור");
      while (c.moveToNext()) {
        if (c.getInt(7) != 1 || (c.getInt(6) != 1 && c.getInt(6) != 3)) continue;
        String volume = c.getString(9);
        if (volume == null || volume.isBlank()) volume = MediaStore.VOLUME_EXTERNAL;
        Entry item = new Entry();
        MainActivity.Media m = new MainActivity.Media();
        m.uri =
            ContentUris.withAppendedId(
                c.getInt(6) == 3
                    ? MediaStore.Video.Media.getContentUri(volume)
                    : MediaStore.Images.Media.getContentUri(volume),
                c.getLong(0));
        m.name = c.getString(1);
        m.mime = c.getString(2);
        m.size = c.getLong(3);
        m.date = c.getLong(4) * 1000;
        m.path = c.getString(5);
        item.media = m;
        item.expires = c.isNull(8) ? 0 : c.getLong(8) * 1000;
        out.add(item);
      }
    } catch (SecurityException e) {
      throw new IOException(
          "אין הרשאה לקריאת הסל. אפשר לתת גישה לתמונות ולסרטונים בהגדרות הגלריה", e);
    }
    return out;
  }

  static ArrayList<Entry> backups(Context context) {
    ArrayList<Entry> out = new ArrayList<>();
    synchronized (Store.class) {
      File[] files = Store.trash(context).listFiles((d, n) -> n.endsWith(".json"));
      if (files != null)
        for (File meta : files)
          try {
            File data = Store.backupData(context, meta);
            if (!data.isFile()) continue;
            JSONObject j = Store.metadata(meta);
            String mime = j.optString("mime");
            if (!mime.startsWith("image/") && !mime.startsWith("video/")) continue;
            Entry item = new Entry();
            MainActivity.Media m = new MainActivity.Media();
            m.uri = Uri.fromFile(data);
            m.name = j.optString("name", "גיבוי ניקוי");
            m.mime = mime;
            m.size = data.length();
            m.date = j.optLong("time");
            m.path = "גיבויי הניקוי";
            item.media = m;
            item.metadata = meta;
            item.confirmedBackup = j.optBoolean("deleted", false);
            out.add(item);
          } catch (Exception ignored) {
          }
    }
    out.sort((a, b) -> Long.compare(b.media.date, a.media.date));
    return out;
  }
}
