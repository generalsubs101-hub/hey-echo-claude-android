# Hey Echo for the Claude app on Android (S24+)

Approved 2026-12-23. Not standalone: Claude's own voice call does the talking.

**Why:** the same hands-free "Hey Echo" as the laptop, on the phone.

**Behaviour** (as of 2026-12-23)
- Wake phrase (default "hey echo", editable) heard offline. Always a new voice session.
- The camera eyes appear as soon as the phrase is heard. They glow when a voice is heard and go grey when Claude is muted. Double tap on the camera mutes.
- Claude's window is hidden once the call runs: its pop-up ends the call when closed, so it is expanded to full screen first, then sent to the background, back to the app that was open.
- Claude greets first, live: a spoken request (`assets/cue.pcm`, made by `make_cue.py`) is fed silently into the microphone stream Claude hears (`Inject.java`, a shell process using an Android audio policy). Claude hears the user again as soon as the greeting is over.
- "Thank you, goodbye": Claude hangs up by itself.
- Mute with the window hidden uses Claude's call notification (needs notification access); without it, Claude's window flashes up.
- Locked phone: a running call carries on. Starting one needs Claude's own "Allow while this phone is locked" setting (untested).
- "Eyes up": see its section below.
- Tasker keeps Shizuku running (not built yet).

**Phone control** (2026-12-23, user asked for full control "like a human holding my phone")
- Claude reaches the phone as a custom connector: Claude's cloud -> the user's own ngrok address (`Internet.java`) -> `PhoneLink.java` (small MCP server on 127.0.0.1:8765, secret key on every request) -> `Hands.java` (the tools and every rule).
- Tools: look_at_screen, tap, type_text, scroll, press_key, open_app, open_link, change_setting. Each action returns the new screen.
- Rules: only while a Hey Echo call runs and the phone is unlocked (by hand or by "Automatic unlock"); banking, payment, password and ID apps are off limits, as are Claude's own app (it must not approve its own requests), Shizuku, permission and install screens, and protective settings; password, code and card fields are never read or filled; sending, buying, calling or deleting needs `user_said_yes`. That flag is Claude's word, so it is a guard against slips, not a hard lock.
- ngrok's Android library needs `fix_ngrok.py` (its JNI version is refused by Android) and our own loader in `com/ngrok/Runtime.java`.
- Fallback if the user dislikes the internet link: Tailscale. The laptop comes after the phone.

**Approaches:** Tasker only (removed earlier); standalone app (ruled out by user); extend the Oppo app (**picked**, wake word and voice opening already proven).

**Ask the user first:** restarting the phone; leaving an adb port open; turning on Accessibility.

## Mute during a call

- When another app plays sound, Claude pauses the call ("Paused while another app is using audio. Tap to resume.").
  Its notification then shows Unmute, but pressing it, or sending "play" to its media session, does nothing.
  Only the microphone button in Claude's window lifts the pause, so `ClaudeUi.setInWindow` opens it briefly and goes back.
- The wake phrase during a call unmutes. The wake phrase followed by "mute" mutes.
  While muted, any wake phrase unmutes, because the offline model does not know the word "unmute".
- If the app restarts during a call, the wake phrase joins that call instead of opening a new one.

## Keeping Shizuku running

- `Keeper` looks when Shizuku dies, after an unlock, when Wi-Fi connects and every 5 minutes. If it is off, `ClaudeUi.startShizuku`
  opens Shizuku, presses Start on the wireless debugging card and goes back to the open app (about 5 s). Tasker is not used:
  it cannot press the button itself, and Hey Echo already runs all the time.
- It needs Wi-Fi and an unlocked, lit screen; otherwise it waits. After two failures it rests 30 minutes, with one notification.
- Shizuku hands its connection only to apps that come to the front after it started, so Hey Echo shows itself for an instant.
- No debugging port is opened. Shizuku holds WRITE_SECURE_SETTINGS and turns wireless debugging on by itself.

## Claude's window is never seen

- Before opening Claude, `ClaudeUi` takes a picture of the screen and lays it over everything (`coverOn`), then removes it once
  Claude is away again. The picture stays in memory only. It is removed after 9 s at the latest.
- The cover must stay not touchable: Android hides windows from an accessibility service when something touchable covers them.
- Shizuku's restart is not covered: it can take several seconds, and taps would land on a hidden window.

## Goodbye

- When a call ends the eyes light up, the right one winks, and they slip into the camera (1 s, `FaceView.drawGoodbye`).
  The user turned down waving hands and the Claude mascot (`docs/goodbye/`).
- The end is noticed 0.2 s after Claude's call notification goes away and nothing records; without that notification, after 3 s.
- Look at it without a call: `am broadcast -n com.momen.heyecho/.ControlReceiver -a BYE`.

## Mascot on the full screen

- The user's choice (2026-12-25), after a home screen widget was turned down: the orange pixel mascot fills the screen of a phone that stays at home.
  Asleep while waiting, awake during a call, grey when off. Pictures: `docs/mascot/make.py`.
- `MascotActivity` has its own task, so returning to it never passes the settings page. `MascotActivity.last` tells which of the two was in front.
- While Claude's window opens, `ClaudeUi` covers it with a live `MascotScreen` instead of a still picture, locked to the current rotation.
- Eyes or mascot, never both (`eyesOrMascot`). If Claude opens another app during the call, the eyes come, and the mascot returns after the call.
- Then alive, in a 3D room (user's choice, 2026-12-25): no keys, idle when idle with a surprise each day, working while Claude works, the room as bright as
  the real time. `docs/mascot/room/room.js` (three.js) is built with `npm install && npm run build` into `assets/room/room.js`, shown in a `WebView`
  that can load nothing else. `MascotScreen.tell()` passes on the state. The flat drawing stays as the fallback, and returns if the page's process dies.
- What it knows of Claude's work: tools used on this phone (`Hands.doing`). Everything else gives no signal, so it also starts working when a call is
  silent for 7 s. A Code session started in the call: 10 more minutes of work afterwards.
- While Claude's window opens the page is stopped, so `ClaudeUi` covers it with a screenshot and nothing jumps.
- The hidden button over the camera hole leaves the mascot. The flat picture wanders a few pixels over the minutes against burn-in.

## Welcome home

- The user's choice (2026-12-25): the phone that stays at home notices their other phone back on the Wi-Fi, then waits for movement, then gives a brief.
- `HomeWatch`: ping every 20 s, plus Android's neighbour list through Shizuku (apps may not read it), because a sleeping phone may ignore pings.
  The hardware address is learned the first time, so a new address from the router is found again. Gone = 15 minutes without a sign.
  Android shows each Wi-Fi name another hardware address, so there can be several addresses, each with its own.
- After a quiet hour (user's choice, 2026-12-25, own switch): a 12 s look every 3 minutes, any movement restarts the hour, then the camera
  stays on until somebody comes. Off 23:00 to 7:00, in calls and while the other phone is away. A look without pictures (another app has
  the camera) counts as somebody. Its recording is `back.pcm`.
- `Movement`: front camera, smallest picture, a 32 x 24 grid of brightness compared every 0.4 s. On only while waiting. Nothing is kept.
- Android lets a service use the camera only if it was started with the app visible, so after a restart open the app once or show the mascot.
- The brief is the recording `home.pcm` (`make_cue.py home`). It asks Claude only to look, not to send or change anything.
- Try it: `ControlReceiver -a MOVE` (camera only, no call), `-a HOME` (as if the other phone just came back; movement opens a call).

## Automatic unlock

- User's choice (2026-12-23), after hearing the risk: the wake phrase alone opens a locked phone. No secret word, and no re-locking
  after the call; the phone's own screen timeout locks it.
- The user types the PIN into the settings screen. `Unlocker` keeps it encrypted with a keystore key; it is never logged, shown or sent.
- `wm dismiss-keyguard` brings up the number pad, then `input keyevent` types the PIN through a shell's standard input.
- One wrong PIN switches it off, with a notification. If no number pad is found nothing is typed.
- It also opens the phone when Claude is asked to do something and the phone locked itself during a call.
- After a restart the first unlock is always by hand. Shizuku must run.
- Test without a PIN: `am broadcast -n com.momen.heyecho/.ControlReceiver -a PAD` logs "number pad found".

## Code sessions on the laptop

- Tool `start_code_session(task, user_said_yes)`. Claude's app has one window: opening its Code page during a call ends the call (seen 0.6 s
  after), and Android refuses other apps a second window (its main screen is not exported). So the task is only noted during the call.
- First call: reports the computer and folder last seen (prefs "code"/"where"). Second call, after a spoken yes: queued in memory.
- When the call is over and the eyes have left, `Hands.startWaiting` opens `https://claude.ai/code/new?q=<task>` behind the still picture,
  checks that the computer and folder are the ones agreed to, presses Send, and goes back to the app that was open (about 4 s).
- If anything does not match, it is not sent: a notification "Code session not started" opens it filled in.
- The queue is lost if Hey Echo is restarted during the call.
- This is the only exception to "Claude's own app is off limits". The laptop must be on and reachable by Remote Control.
- The result does not come back into the call.
- Test: `am broadcast -n com.momen.heyecho/.ControlReceiver -a CODE --es task "'...'" [--ez yes true]`. With yes it really starts a session.

## Mute and unmute by voice

- During a call "mute yourself" / "mute the mic" switches Claude's microphone off, "unmute" (alone, or with "yourself" / "the mic") switches it
  on. No wake phrase needed. With the phrase in front, "mute" alone is enough, and the phrase alone unmutes.
- The model has no "unmute": it is heard as "un mute" or "on mute". Without the phrase it must be the whole utterance, so ordinary talk
  ("the meeting was on mute") cannot open the microphone.
- Known: already muted + "Hey Echo, mute yourself" can unmute, because the phrase alone unmutes at once.
- Test: put 16 kHz mono wavs in the app's external files folder, then `-a HEAR`; the log shows what each does with the mic on and off.

## "Eyes up" (replaces "Hey Echo, look")

- Inside a call only (user's choice, 2026-12-24): Claude hears "eyes up" and asks "Photo or video?". Said alone outside a call it does nothing.
- "Hey Maya, eyes up" in one breath starts a call that opens with the question (`eyes.pcm` fed silently instead of the greeting).
- Then Claude calls `use_camera(kind)`: `EyesActivity` shows the back camera for 1.8 s, takes one 1080x1440 photo or 6 pictures at 1 per
  second (600x800, no sound), and returns them into the same call. Claude's window is not opened, so the call goes on.
- The camera opens only through that tool, during a call, never from the words alone. Leaving the screen stops it.
- `make_cue.py eyes` records the request. Old LookActivity/LookProvider were removed.
- Test: `-a LOOK` starts the call with the question.
- "Ongoing call" banner: switched off by the phone's own setting (Claude app, notification category "Voice mode", "Show as pop-up").
  Not in the app: after a reinstall of Claude it has to be switched off again. The notification itself must stay on (mute, hang up, end of call).
- `open_link` refuses claude.ai links: they open in Claude's window and end the call.

## Greeting speed (2026-12-24)

- `Inject` is started before Claude opens, so it is ready when the call is.
- Claude hears nothing until its microphone is linked, 0.5 to 2 s after the call opens and different each time. A fixed pause failed
  (2 of 6 calls greeted). Claude's app logs the moment (`voiceclient`: "switch to connection N: made"), and the shell may read the log.
- Also read from that log: "reply announced" (otherwise asked once more after 3 s) and "event taken kind=4" (reply over, real microphone back).
- If a Claude update changes these lines, the request goes out 3 s after the call opens, and is repeated once.
- Measured from call open to greeting: about 3.4 s, of which about 1.3 s is Claude answering. Shorter requests ("Greet me by name.") save
  0.3 s more but change the wording to "What's up?".

## Start-up animation

- "Wake up" (user's choice of three): the ring draws itself, the eyes slide out of the camera and blink, 0.8 s, then 0.3 s to the normal colours
  (`FaceView.drawHello`).
