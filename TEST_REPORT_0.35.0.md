# Aminema 0.35.0 — New Home, history, full filmographies

- 321 unit tests, 0 failures; lint 0 errors; `git diff --check` clean. Signed `com.amin.tvos.debug` APK (code 91) installed in place on the Android TV emulator; launch without crash. SHA-256: `5f82bcbb058d9377bedb87b00dfd05da7a3610f39e300e156bdaeb36be37cfb0`.
- The checks below used the QA build of the same code, on the emulator, with remote keys only.
- Slideshow left alone for about 90 seconds: the trailer ran full screen, the picture was gone, the synopsis left, and the next slide came by itself.
- «دم دستت»: focus dims the trailer; opening a title and coming back keeps the place; a title opened from Search appears as «از جستجو». Holding OK moves a title to the history and back, and the remote stays on the next card.
- Rows: one Down or Up per row, Left/Right from an opened card reaches the neighbouring card, and its buttons (OK) do not move the page.
- «بیشتر»: history, lists and doorways shown; Back returns to the «بیشتر» button.
- Actor page: Lily Collins 29 titles in one list (1999–2025). An Iranian actor without a FilmRooz page got a list from Wikidata (5 titles); a title missing from the lists opened Search with its name and results.
- Search start page: last opened titles shown. The row of last searches was covered by unit tests, not looked at on screen.
- No playback was started in these checks.
- Not tested: a physical TV box; favourites on the «بیشتر» page (the emulator has none).
- Known limits: Wikidata lists are short for some Iranian actors, and some Iranian titles have no cast at all.
