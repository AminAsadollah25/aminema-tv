# Aminema 0.34.0 — New episodes row, Continue Watching for FarsiLand

- 299 unit tests, 0 failures; lint 0 errors; `git diff --check` clean. Signed `com.amin.tvos.debug` APK (code 89) installed in place on the Android TV emulator; launch without crash. SHA-256: `496598b680a33bcb0d85f5b71d05f267b364b5a18c22617aed544bf4e2f3d4a8`.
- The checks below used QA builds of this code, on the emulator, with the remote (DPAD).
- The row showed 16 series with Persian names, pictures and days; «تاکسی» 12 carried «قسمت آخر».
- «زرافه» 2 played from its card, was left at about 10:06 and continued there from the card, and at about 10:07 from Continue Watching → title page → «ادامهٔ قسمت ۲». One card remained for the series that is also on ParsiFlix.
- A held OK (900 ms) opened the series page; a short press played the episode.
- The test entry was removed from the history afterwards; the other entries were unchanged.
- One start from FarsiLand took about 26 seconds.
- Not tested: a physical TV box; the saved position of a FarsiLand movie (only an episode was played); moving to another episode inside the site's own page.
- Known limits: the series page may show an English title where the catalogue has no Persian one (seen with "Dore Amir"). Holding OK with the remote still acts as a normal click on the other cards.
