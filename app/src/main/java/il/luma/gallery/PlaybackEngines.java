package il.luma.gallery;

import android.content.Context;
import androidx.media3.common.AudioAttributes;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;

@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlaybackEngines {
  static ExoPlayer local(Context context) {
    var extractors = new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true);
    var load = new DefaultLoadControl.Builder().setTargetBufferBytes(48 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false).build();
    var player = new ExoPlayer.Builder(context)
        .setMediaSourceFactory(new DefaultMediaSourceFactory(context, extractors))
        .setLoadControl(load).build();
    player.setAudioAttributes(AudioAttributes.DEFAULT, true);
    player.setHandleAudioBecomingNoisy(true);
    return player;
  }
}
