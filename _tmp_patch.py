from pathlib import Path
p=Path('app/src/main/java/com/blissless/tensei/ui/screens/player/PlayerScreen.kt')
t=p.read_text(encoding='utf-8')
old='''    LaunchedEffect(s.showControls, s.hasError, s.showSkipIndicator, isInPiPMode) {
        if (isInPiPMode) {
            delay(300.milliseconds)
            s.controlsVisible = false
        } else {
            s.controlsVisible = s.showControls || s.hasError || s.showSkipIndicator
        }
    }'''
new='''    LaunchedEffect(s.showControls, s.hasError, s.showSkipIndicator, isInPiPMode) {
        if (isInPiPMode) {
            delay(300.milliseconds)
            s.controlsVisible = false
        } else {
            s.controlsVisible = s.showControls || s.hasError || s.showSkipIndicator
        }
    }

    // Brief YouTube-style playback notice when the episode/source changes.
    LaunchedEffect(videoUrl, currentEpisode) {
        s.playbackNotice = context.getString(R.string.player_now_playing_episode, currentEpisode)
        s.playbackNoticeTick++
        val tick = s.playbackNoticeTick
        delay(2600.milliseconds)
        if (s.playbackNoticeTick == tick) s.playbackNotice = null
    }'''
if old not in t:
    print('NOT FOUND'); raise SystemExit(1)
p.write_text(t.replace(old,new,1),encoding='utf-8')
print('ok')
