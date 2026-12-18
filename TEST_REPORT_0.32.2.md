# Aminema 0.32.2 — PlayerAssist

- Lint and assembleDebug passed. Signed com.amin.tvos.debug APK installed in place from 85 to 86 on emulator-5554; cold launch OK. SHA-256: e2331698b74e795e0b781d4de2016058ab086873d628fda7b2fa16b6bb964af1.

- 254 unit tests, 0 failures, 0 errors. MyMoviz tests cover the active control requirement, time window and initial countdown.
- Android TV emulator, QA build before version bump, KiDnap GAME (MyMoviz) with seeks near the end: mouse 1→2, DPAD_CENTER 2→3, auto 3→4 and 4→5. Verified the next label, changed duration and advancing playback. Pause at 14 s remaining prevented advance; seeking back to 90 s removed the chip.
- MyMoviz may briefly show its quality dialog or buffer. No physical TV-box test. No guarantee that every title has an active next button.
- FarsiLand: regression tests cover HTTPS host and nonempty query for /episode/. Invalid TLS still cancels; only main-page failure should close the player.
