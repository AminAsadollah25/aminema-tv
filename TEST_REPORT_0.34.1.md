# Aminema 0.34.1 — Series matching between ParsiFlix and FarsiLand

- 305 unit tests, 0 failures; lint 0 errors; `git diff --check` clean. Signed `com.amin.tvos.debug` APK (code 90) installed in place on the Android TV emulator; launch without crash. SHA-256: `8d22c08974637ce2a10ca34bb21343cb2714b414d1fbabfe842bb6fbb6ba0374`.
- The checks below used the QA build of the same code, on the emulator, with the remote.
- Cached catalogue: 86 of 97 ParsiFlix series are paired (19 before); 234 of 238 FarsiLand series have a Persian name (48 before).
- «زرافه» opened from its Home card: FarsiLand's episode 2 was added. «تاکسی» from Continue Watching: a newer episode was found.
- «مرد ۳هزارچهره», half watched on ParsiFlix, still offered to continue at 42:16. The history files were unchanged.
- «Dore Amir» is shown as «دور امیر».
- The 67 new pairs have the same Persian original title and were compared by poster. Left out as unsure: «شام ایرانی», «پسر دلفینی», «کیمدی شو», «ابوطالب شو».
- Not tested: a physical TV box; playing an added episode from Home in this build.
- Known limits: choosing another source in the middle of an episode starts it from the beginning. FarsiLand movies mostly keep their English names.
