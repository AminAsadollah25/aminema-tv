# Aminema 0.33.1 — FilmRooz search and refresh, newer episodes from FarsiLand

- 286 unit tests, 0 failures; lint 0 errors; `git diff --check` clean. Signed `com.amin.tvos.debug` APK (code 88) installed in place on the Android TV emulator; launch without crash. SHA-256: `6885912dfcf530f76c6f6ad803d4ad16cda2d9efdfa9ad0e5bcafed80731cd4c`.
- The checks below used the QA build of the same code, on the emulator.
- «امیلی در پاریس»: "Emily in Paris" is the first result with two sources (FilmRooz and MyMoviz).
- FilmRooz refreshed itself about 10 seconds after Home opened; its list was a week old before.
- «تاکسی»: ParsiFlix has 11 episodes, FarsiLand 12. Episode 12 is added about 0.6 s after the main list, is labelled FarsiLand, and plays at 1080p. The advertisement at its start is part of the video.
- A FilmRooz trailer plays at 1920×1080.
- Not seen on screen: the line that names a site that did not answer or is signed out (unit-tested only), and the automatic check on the Accounts page.
- Not tested: a physical TV box; playing a MyMoviz title; a series where FarsiLand has a whole newer season (unit-tested only).
- Known limits: FarsiLand playback does not save the position, so these episodes do not appear in Continue Watching. Series without a year on ParsiFlix may not be matched with FarsiLand.
