# Aminema 0.33.0 — Iranian trailers, trailer quality, slideshow picture

- 275 unit tests, 0 failures; lint 0 errors; `git diff --check` clean. Signed `com.amin.tvos.debug` APK (code 87) installed in place over 86 on the Android TV emulator; launch without crash. SHA-256: `973e60b01eb607029886118e3ded743d5f992345e80c827e657948863fec08ea`.
- Release APK, emulator 1080p: the Iranian slide «من میترسم» plays its Aparat teaser in the Home slideshow and the banner picture is gone while it plays.
- QA build: FilmRooz trailer plays 1920×1080 in the slideshow (was 1280×720). «من میترسم» plays 1920×1080 (was 426×266). Before the quality change, the row card and title page were checked with Aparat, and the title page with YouTube (Dore Amir).
- Search over Home from an empty index: 91 titles checked, 39 found: Aparat 30 (15 at 1080p, 10 at 720p, 1 at 480p, 4 poor), YouTube 8, Namava 1. All matched video titles were read by eye; «قدیس» ("قدیس 1359") is not certain.
- Namava playback was checked with the app's start script in desktop Chromium only, not inside the app.
- Not tested: a physical TV box, including whether 1080p trailers run smoothly there. The emulator took up to about 40 seconds to start a trailer after a cold launch under load.
