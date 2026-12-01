package com.amin.tvos.browser

/** Observe video presentation, without changing audio, seeking or reading media addresses. */
internal object PlaybackFrameSignal {
    val script = """
        function aminemaFramePresented(video) {
          if (!video || video.paused || video.ended || video.seeking || video.readyState < 2) return false;
          if (typeof video.requestVideoFrameCallback === 'function') {
            if (!video.__aminPresentation) {
              var signal = video.__aminPresentation = {presented:false};
              video.addEventListener('emptied', function(){ delete video.__aminPresentation; }, {once:true});
              video.requestVideoFrameCallback(function(){ signal.presented = true; });
            }
            return video.__aminPresentation.presented;
          }
          var quality = video.getVideoPlaybackQuality && video.getVideoPlaybackQuality();
          return !!(quality && quality.totalVideoFrames > quality.droppedVideoFrames);
        }
    """.trimIndent()
}
