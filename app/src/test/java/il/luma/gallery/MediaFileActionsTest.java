package il.luma.gallery;

import static org.junit.Assert.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class MediaFileActionsTest {
  @Test
  public void exportNamesKeepTheRealSelectedExtensionAndRejectPaths() {
    assertEquals("הטיול.png", MediaFileActions.fileName("  הטיול.PNG ", "png"));
    assertEquals("holiday.2026.webp", MediaFileActions.fileName("holiday.2026", "webp"));
    assertEquals("holiday.2026", MediaFileActions.base("holiday.2026.jpg"));
    assertThrows(IllegalArgumentException.class, () -> MediaFileActions.fileName("../file", "jpg"));
    assertThrows(
        IllegalArgumentException.class, () -> MediaFileActions.fileName("folder\\file", "jpg"));
    assertThrows(
        IllegalArgumentException.class, () -> MediaFileActions.fileName("a\u202Ejpg", "png"));
  }

  @Test
  public void genericProviderMimeRecognizesVideoAndAnimatedImageExtensions() {
    assertEquals(
        "video/x-matroska", MediaFileActions.mime("clip.MKV", "application/octet-stream", null));
    assertEquals("image/gif", MediaFileActions.mime("loop.GIF", "image/jpeg", null));
    assertEquals(
        "image/avif", MediaFileActions.mime("still.AVIF", "application/octet-stream", null));
    assertNull(MediaFileActions.mime("notes.pdf", "application/pdf", null));
  }

  @Test
  public void externalAudioTypesResolveWithoutGalleryScan() {
    assertEquals(
        "audio/flac", MediaFileActions.mime("song.FLAC", "application/octet-stream", null));
    assertEquals(
        "audio/opus", MediaFileActions.mime("voice.OPUS", "application/octet-stream", null));
    assertEquals("audio/mpeg", MediaFileActions.mime("song", null, "audio/mpeg"));
  }
}
