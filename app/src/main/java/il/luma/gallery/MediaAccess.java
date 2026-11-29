package il.luma.gallery;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import java.util.*;

final class MediaAccess {
  static boolean canRead(Context c) {
    return Build.VERSION.SDK_INT >= 33
        ? (c.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES)
                == PackageManager.PERMISSION_GRANTED
            || (Build.VERSION.SDK_INT >= 34
                && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                    == PackageManager.PERMISSION_GRANTED))
        : c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
            == PackageManager.PERMISSION_GRANTED;
  }

  static ArrayList<MainActivity.Media> images(Context c) {
    if (!canRead(c)) return new ArrayList<>();
    return query(c, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
  }

  static ArrayList<MainActivity.Media> videos(Context c) {
    boolean allowed =
        Build.VERSION.SDK_INT >= 33
            ? c.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO)
                    == PackageManager.PERMISSION_GRANTED
                || (Build.VERSION.SDK_INT >= 34
                    && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                        == PackageManager.PERMISSION_GRANTED)
            : c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    if (!allowed) return new ArrayList<>();
    return query(c, MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
  }

  private static ArrayList<MainActivity.Media> query(Context c, Uri collection) {
    ArrayList<MainActivity.Media> list = new ArrayList<>();
    String[] fields = {
      "_id",
      "_display_name",
      "relative_path",
      "mime_type",
      "date_added",
      "_size",
      "datetaken",
      "width",
      "height",
      "date_modified"
    };
    try (Cursor cursor =
        c.getContentResolver().query(collection, fields, "is_trashed=0", null, "date_added DESC")) {
      if (cursor != null)
        while (cursor.moveToNext()) {
          MainActivity.Media m = new MainActivity.Media();
          m.uri = ContentUris.withAppendedId(collection, cursor.getLong(0));
          m.name = cursor.getString(1);
          m.path = cursor.getString(2);
          m.mime = cursor.getString(3);
          m.date = cursor.getLong(6) > 0 ? cursor.getLong(6) : cursor.getLong(4) * 1000L;
          m.size = cursor.getLong(5);
          m.width = cursor.getInt(7);
          m.height = cursor.getInt(8);
          m.modified = cursor.getLong(9);
          if (m.mime != null) list.add(m);
        }
    }
    return list;
  }

  static double[] location(Context c, MainActivity.Media media) throws Exception {
    Uri source = media.uri;
    if ("media".equals(source.getAuthority())
        && c.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)
            == PackageManager.PERMISSION_GRANTED) {
      try {
        double[] point = readLocation(c, MediaStore.setRequireOriginal(source), media.video());
        if (point != null) return point;
      } catch (IllegalArgumentException
          | UnsupportedOperationException
          | java.io.IOException rejected) {
        // Some OEM providers do not implement the original-media URI for every format.
        try {
          return readLocation(c, source, media.video());
        } catch (Exception fallback) {
          rejected.addSuppressed(fallback);
          throw rejected;
        }
      }
    }
    return readLocation(c, source, media.video());
  }

  private static double[] readLocation(Context c, Uri source, boolean video) throws Exception {
    double[] point;
    if (video) {
      try (android.media.MediaMetadataRetriever reader =
          new android.media.MediaMetadataRetriever()) {
        reader.setDataSource(c, source);
        point =
            LocationNames.parseIso6709(
                reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_LOCATION));
      }
    } else {
      try (java.io.InputStream stream = c.getContentResolver().openInputStream(source)) {
        if (stream == null) throw new java.io.IOException("קריאת המדיה נכשלה");
        point = new androidx.exifinterface.media.ExifInterface(stream).getLatLong();
      }
    }
    return point != null && LocationNames.valid(point[0], point[1]) ? point : null;
  }

  static Bitmap decode(Context c, Uri uri, int max) throws Exception {
    return ImageDecoder.decodeBitmap(
        ImageDecoder.createSource(c.getContentResolver(), uri),
        (decoder, info, source) -> {
          int w = info.getSize().getWidth(), h = info.getSize().getHeight();
          float factor = Math.min(1, max / (float) Math.max(w, h));
          decoder.setTargetSize(Math.max(1, (int) (w * factor)), Math.max(1, (int) (h * factor)));
          decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
          decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
        });
  }
}
