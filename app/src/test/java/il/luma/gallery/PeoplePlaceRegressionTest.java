package il.luma.gallery;

import static org.junit.Assert.*;

import android.graphics.*;
import android.net.Uri;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, qualifiers = "w320dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PeoplePlaceRegressionTest {
  @Test
  public void multipleExamplesMatchAnAngleThatTheFirstExampleMisses() throws Exception {
    Map<String, float[]> legacy = new LinkedHashMap<>();
    legacy.put("person", new float[] {1, 0, 0});
    FaceSamples bank = new FaceSamples(new JSONObject(), legacy);
    bank.add("person", new float[] {.8f, .6f, 0});
    float[] angle = FaceSamples.normalize(new float[] {.4f, .9165f, 0});
    assertTrue(AiIndex.cosine(angle, legacy.get("person")) < .55);
    assertEquals("person", bank.match(angle, .55, Collections.emptySet()));
    assertNull(bank.match(angle, .55, Collections.singleton("person")));
  }

  @Test
  public void ambiguousDifferentPeopleAreNotForcedTogether() throws Exception {
    Map<String, float[]> legacy = new LinkedHashMap<>();
    legacy.put("a", new float[] {1, 0});
    legacy.put("b", new float[] {.999f, .001f});
    FaceSamples bank = new FaceSamples(new JSONObject(), legacy);
    assertNull(bank.match(new float[] {1, 0}, .55, Collections.emptySet()));
  }

  @Test
  public void examplesAreBoundedPersistedAndPruned() throws Exception {
    Map<String, float[]> legacy = new LinkedHashMap<>();
    legacy.put("a", new float[] {1, 0, 0});
    legacy.put("deleted", new float[] {0, 1, 0});
    FaceSamples bank = new FaceSamples(new JSONObject(), legacy);
    for (int i = 0; i < 40; i++) bank.add("a", new float[] {1, (float) Math.sin(i), i * .02f});
    assertTrue(bank.samples.get("a").size() <= FaceSamples.LIMIT);
    JSONObject saved = bank.json(Collections.singleton("a"));
    assertFalse(saved.has("deleted"));
    FaceSamples restored =
        new FaceSamples(saved, Collections.singletonMap("a", new float[] {1, 0, 0}));
    assertEquals(bank.samples.get("a").size(), restored.samples.get("a").size());
    assertNull(FaceSamples.normalize(new float[] {Float.NaN, 1}));
  }

  @Test
  public void reconcilesExistingLookalikeFoldersAndKeepsTheNamedFolder() {
    Map<String, float[]> legacy = new LinkedHashMap<>();
    legacy.put("a", new float[] {1, 0});
    legacy.put("b", new float[] {.99f, .1f});
    legacy.put("c", new float[] {.98f, .2f});
    FaceSamples bank = new FaceSamples(new JSONObject(), legacy);
    Map<String, LinkedHashSet<String>> members = new LinkedHashMap<>();
    members.put("a", new LinkedHashSet<>(List.of("photo1")));
    members.put("b", new LinkedHashSet<>(List.of("photo2")));
    members.put("c", new LinkedHashSet<>(List.of("photo3")));
    var cancel = new java.util.concurrent.atomic.AtomicBoolean();
    assertEquals(
        1,
        FaceReconciliation.find(
                bank, members, Map.of("a", "אדם 1", "b", "אדם 2", "c", "אדם 3"), cancel)
            .size());
    members.remove("c");
    assertEquals(
        List.of(new FaceReconciliation.Pair("b", "a")),
        FaceReconciliation.find(bank, members, Map.of("a", "יוסף", "b", "אדם 2"), cancel));
    assertTrue(
        FaceReconciliation.find(bank, members, Map.of("a", "יוסף", "b", "דני"), cancel).isEmpty());
    members.get("b").add("photo1");
    assertTrue(
        FaceReconciliation.find(bank, members, Map.of("a", "יוסף", "b", "אדם 2"), cancel)
            .isEmpty());
  }

  MainActivity.Media media(int id) {
    MainActivity.Media m = new MainActivity.Media();
    m.uri = Uri.parse("content://media/external/images/media/" + id);
    m.name = "fixture-" + id + ".jpg";
    m.mime = "image/jpeg";
    m.path = "Camera";
    return m;
  }

  @Test
  public void placeUsesActualGpsDeduplicatesPhotosAndRespectsVisibleScope() {
    PlaceCluster group = new PlaceCluster(32.08123, 34.78123);
    MainActivity.Media a = media(1), b = media(2);
    group.add(a);
    group.add(a);
    group.add(b);
    assertEquals(2, group.members.size());
    assertEquals(32.08123, group.latitude, 0);
    assertEquals(PlaceCluster.key(32.081, 34.781), PlaceCluster.key(32.082, 34.782));
    assertEquals(Collections.singletonList(b), group.visible(Collections.singletonList(b)));
  }

  @Test
  public void mapGroupsNearbyPhotosAndScopedViewerContainsOnlyThatPlace() throws Exception {
    try (var controller = Robolectric.buildActivity(ModernActivity.class).setup()) {
      ModernActivity a = controller.get();
      a.prefs.edit().putBoolean("mapNetwork", false).commit();
      PlacesMap map = new PlacesMap(a, 32.081, 34.781);
      map.show();
      MainActivity.Media first = media(1), second = media(2);
      map.add(32.081, 34.781, "", first);
      map.add(32.082, 34.782, "", second);
      assertEquals(1, map.clusters.size());
      PlaceCluster group = map.clusters.values().iterator().next();
      assertEquals(2, group.members.size());
      assertNotNull(group.marker.getIcon());
      ModernActivity.Viewer viewer = a.new Viewer(first, Arrays.asList(first, second));
      assertEquals(2, viewer.pages.size());
      assertFalse(viewer.pages.contains(media(3)));
      map.dismiss();
    }
  }

  @Test
  public void successfulPlaceNameSurvivesRestartAndPrivacyOffStillWins() throws Exception {
    var context = RuntimeEnvironment.getApplication();
    String locale = context.getResources().getConfiguration().getLocales().get(0).toLanguageTag();
    String key = String.format(Locale.ROOT, "%s:%.3f:%.3f", locale, 12.345, 45.678);
    JSONObject cached =
        new JSONObject()
            .put(
                key,
                new JSONObject()
                    .put("name", "Fixture City, Fixture Country")
                    .put("time", System.currentTimeMillis()));
    context
        .getSharedPreferences("luma", 0)
        .edit()
        .putBoolean("placeNames", true)
        .putString("placeNameCache", cached.toString())
        .commit();
    assertEquals("Fixture City, Fixture Country", LocationNames.resolve(context, 12.345, 45.678));
    context.getSharedPreferences("luma", 0).edit().putBoolean("placeNames", false).commit();
    assertEquals("", LocationNames.resolve(context, 12.345, 45.678));
  }

  @Test
  public void resettingPlacesClearsPersistentAndMemoryNames() throws Exception {
    var context = RuntimeEnvironment.getApplication();
    String locale = context.getResources().getConfiguration().getLocales().get(0).toLanguageTag();
    String key = String.format(Locale.ROOT, "%s:%.3f:%.3f", locale, 21.234, 67.890);
    JSONObject data =
        new JSONObject()
            .put(
                key,
                new JSONObject()
                    .put("name", "Another Fixture City")
                    .put("time", System.currentTimeMillis()));
    var prefs = context.getSharedPreferences("luma", 0);
    prefs
        .edit()
        .putBoolean("placeNames", true)
        .putString("placeNameCache", data.toString())
        .commit();
    assertEquals("Another Fixture City", LocationNames.resolve(context, 21.234, 67.890));
    LocationNames.clear(context);
    assertFalse(prefs.contains("placeNameCache"));
    assertNotEquals("Another Fixture City", LocationNames.resolve(context, 21.234, 67.890));
    prefs.edit().putBoolean("placeNames", false).commit();
    assertEquals("", LocationNames.resolve(context, 21.234, 67.890));
  }

  @Test
  public void twoViewsCanResolveACloseSingleExample() {
    Map<String, float[]> legacy = new LinkedHashMap<>();
    legacy.put("single", new float[] {.95f, .31225f, 0});
    legacy.put("consistent", new float[] {.94f, .34117f, 0});
    FaceSamples samples = new FaceSamples(new JSONObject(), legacy);
    assertNull(samples.match(new float[] {1, 0, 0}, .55, Collections.emptySet()));
    samples.add("consistent", new float[] {.82f, 0, .57236f});
    assertEquals("consistent", samples.match(new float[] {1, 0, 0}, .55, Collections.emptySet()));
  }

  @Test
  public void exactPixelCopiesRetainEveryPersonAcrossBatchesAndMerges() throws Exception {
    Bitmap first = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888);
    first.eraseColor(Color.BLUE);
    Bitmap copy = first.copy(Bitmap.Config.ARGB_8888, true);
    String key = FaceCopies.hash(first);
    assertEquals(key, FaceCopies.hash(copy));
    copy.setPixel(3, 2, Color.RED);
    assertNotEquals(key, FaceCopies.hash(copy));
    FaceCopies assignments = new FaceCopies(new JSONObject());
    assignments.put(key, new LinkedHashSet<>(List.of("a", "b")));
    Set<String> profiles = new HashSet<>(List.of("a", "b"));
    FaceCopies loaded = new FaceCopies(assignments.json(profiles));
    assertEquals(List.of("a", "b"), loaded.get(key, profiles));
    assertTrue(loaded.get(key, Set.of("a")).isEmpty());
    loaded.remap("b", "known");
    assertEquals(List.of("a", "known"), loaded.get(key, Set.of("a", "known")));
  }

  @Test
  public void nearbyCoordinatesOnDifferentCellSidesUseSamePlace() {
    double lat = 32.08499, next = 32.08501, lon = 34.78;
    String key = PlaceCluster.key(lat, lon);
    assertNotEquals(key, PlaceCluster.key(next, lon));
    assertEquals(key, PlaceCluster.closestKey(next, lon, Map.of(key, new double[] {lat, lon})));
    assertNotEquals(key, PlaceCluster.closestKey(32.2, lon, Map.of(key, new double[] {lat, lon})));
  }
}
