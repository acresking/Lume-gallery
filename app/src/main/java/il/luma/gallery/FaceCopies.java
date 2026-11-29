package il.luma.gallery;

import android.graphics.Bitmap;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import org.json.*;

/** Reuses assignments only when the decoded scan image is identical pixel for pixel. */
final class FaceCopies {
  private static final int LIMIT = 20000;
  private final LinkedHashMap<String, List<String>> assignments = new LinkedHashMap<>();

  FaceCopies(JSONObject saved) {
    for (Iterator<String> keys = saved.keys(); keys.hasNext() && assignments.size() < LIMIT; ) {
      String key = keys.next();
      JSONArray values = saved.optJSONArray(key);
      if (values == null || !key.matches("[0-9a-f]{64}")) continue;
      Set<String> ids = new LinkedHashSet<>();
      for (int i = 0; i < values.length(); i++) {
        String id = values.optString(i);
        if (!id.isBlank()) ids.add(id);
      }
      if (!ids.isEmpty()) assignments.put(key, new ArrayList<>(ids));
    }
  }

  static String hash(Bitmap bitmap) throws Exception {
    MessageDigest digest = MessageDigest.getInstance("SHA-256");
    int width = bitmap.getWidth();
    ByteBuffer bytes = ByteBuffer.allocate(Math.max(8, width * 4));
    bytes.putInt(width).putInt(bitmap.getHeight());
    digest.update(bytes.array(), 0, 8);
    int[] row = new int[width];
    for (int y = 0; y < bitmap.getHeight(); y++) {
      bitmap.getPixels(row, 0, width, 0, y, width, 1);
      bytes.clear();
      bytes.asIntBuffer().put(row);
      digest.update(bytes.array(), 0, width * 4);
    }
    StringBuilder key = new StringBuilder(64);
    for (byte value : digest.digest()) {
      key.append(Character.forDigit((value >> 4) & 15, 16));
      key.append(Character.forDigit(value & 15, 16));
    }
    return key.toString();
  }

  List<String> get(String hash, Set<String> existing) {
    List<String> stored = assignments.get(hash);
    return stored != null && existing.containsAll(stored) ? stored : Collections.emptyList();
  }

  void put(String hash, Set<String> ids) {
    if (ids.isEmpty()) return;
    assignments.put(hash, new ArrayList<>(ids));
    if (assignments.size() > LIMIT) assignments.remove(assignments.keySet().iterator().next());
  }

  void remap(String source, String destination) {
    assignments.replaceAll(
        (key, entry) -> {
          if (!entry.contains(source)) return entry;
          LinkedHashSet<String> next = new LinkedHashSet<>();
          for (String id : entry) next.add(id.equals(source) ? destination : id);
          return new ArrayList<>(next);
        });
  }

  JSONObject json(Set<String> existing) throws JSONException {
    JSONObject out = new JSONObject();
    for (var row : assignments.entrySet())
      if (existing.containsAll(row.getValue()))
        out.put(row.getKey(), new JSONArray(row.getValue()));
    return out;
  }
}
