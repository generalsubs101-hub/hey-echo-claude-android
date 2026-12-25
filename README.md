# Hey Echo for Android

Say **"Hey Echo"** and a voice call with Claude starts, hands-free. Claude's own app does the talking. This app adds the wake
phrase, two eyes beside your front camera, and hands: during the call Claude can use your phone for you.

It is a personal project, not made or supported by Anthropic.

## What it does

| Say or do | What happens |
| --- | --- |
| "Hey Echo" | A new Claude call opens and Claude greets you. Its window stays hidden. |
| "Mute yourself" / "Unmute" | Switches the microphone. A double tap on the camera does the same. |
| "Eyes up" (during a call) | Claude asks "Photo or video?", then looks through the back camera. |
| "Open Spotify", "Turn on location" | Claude opens apps, taps, scrolls, types and changes settings. |
| "Start a Code session" | Sends a task to Claude Code on your computer when the call ends. |
| "Thank you, goodbye" | The call ends and the eyes wink. |
| Tap **Talk** or **End** on the widget | Starts or ends a call without the phrase. The widget also shows if Hey Echo is listening. |
| Open **Mascot on the full screen** in the app | A pixel mascot fills the screen: asleep while it waits, awake during a call, grey when off. |
| Come home (optional) | A phone that stays at home sees your other phone return, waits for movement, and Claude gives you a short brief. |

The mascot page is for a phone on a stand or charger. The mascot lives there in a small 3D room and is busy with itself: it wanders, gets
bored, paints the wall, and has another surprise every day. While Claude works in a call, it works too. The room follows the time: daylight,
lamplight in the evening, asleep from 11 at night to 7. Tap it and it reacts. The only keys are End and Mute during a call. The page keeps the
screen on, dimmed while nobody calls, and turns with the phone. The
camera eyes stay away while it shows. A hidden button lies over the front camera: tap it to leave, and the eyes are back.

**Welcome home** is for the same kind of phone. Give it your other phone's address on your Wi-Fi. When that phone was away for 15 minutes or
more and is back, the front camera turns on until something moves, at most 30 minutes, and then a call opens with your brief. Pictures are
never kept or sent. Whoever walks by first hears the brief. A home with two Wi-Fi names needs that phone's address on each, with a space
between. A second switch greets you after a quiet hour as well: the camera then looks for a few seconds every 3 minutes, and stays on once
nobody was there for an hour (not from 11 at night to 7 in the morning).

You can choose your own wake phrase. It is heard on the phone itself, without internet. It must be said alone, with a short pause
after it, so talk in a meeting does not start a call.

The **On / off** button at the top of the app stops everything: the listening, a running call and phone control. It stays off until you
turn it on again.

## What you need

- An Android phone with **Android 12 or newer** and a **64-bit ARM** processor (nearly all phones since 2018).
- The phone and the Claude app set to **English**. The app looks for buttons by their English names.
- The [Claude app](https://play.google.com/store/apps/details?id=com.anthropic.claude), signed in, with voice.
- [Shizuku](https://shizuku.rikka.app/), a free app that lets Hey Echo press the assistant key. No root needed.
- For phone control only: a free [ngrok](https://ngrok.com/) account, and a Claude plan that allows custom connectors.

**Tested on two phones:** a Samsung S24+ with Android 17 (everything) and an Honor X9 with Android 13 (calls, greeting, hidden window and
the eyes; not phone control or automatic unlock). Other phones should work, but automatic unlock and hiding Claude's window are the parts
most likely to behave differently.

## Install

1. On the phone, download the `.apk` file from [Releases](../../releases/latest) and open it. Allow your browser to install apps if Android asks.
2. Install **Shizuku** and start it. On its main page choose **Start via Wireless debugging** and follow its steps
   (you turn on Developer options and pair once).
3. Open **Claude** and make one voice call, so it can ask for the microphone.
4. Open **Hey Echo**. While something is missing, **Setup** stands near the top. Open it and go through the list until all have a tick:
   - Microphone and camera
   - Shizuku running, and Shizuku allowed
   - Notification access
   - Accessibility
   - Claude as the default assistant
5. Say **"Hey Echo"**.
6. Optional: tap **Home screen widget** in Hey Echo to put the widget on your home screen.

**If Android says "Restricted setting"** when you turn on Accessibility or Notification access: open the phone's Settings, Apps,
Hey Echo, tap the three dots at the top, choose **Allow restricted settings**, and try again. Android does this for every app that
does not come from its store.

## Let Claude use your phone (optional)

Claude reaches your phone through your own private internet address.

**New to this? Follow the [step-by-step guide with pictures](docs/phone-control.md).** The short version:

1. In Hey Echo, open **Phone control**. **Get address** and **Get token** open the right pages of ngrok. Make a free account there and copy
   your free address (like `name.ngrok-free.dev`) and your **authtoken**. Each phone needs its own address.
2. On the same page turn on **Let Claude use my phone**, then add the address and the token under **Connection to Claude**.
3. On [claude.ai](https://claude.ai/customize/connectors), add a **custom connector**. Paste **Copy link** as its server URL, name it "My phone",
   choose **API key** as the sign-in method, paste **Copy key**, and send it as **Authorization: Bearer**.
4. Choose there which tools may run without asking you each time ("Always allow"). That removes Claude's own question in chats. In voice calls Claude may
   still ask once for each tool; that is a [known Claude issue](https://github.com/anthropics/claude-ai-mcp/issues/1245), not a Hey Echo setting.
5. After an update of this app, refresh the connector so that Claude sees new tools.

Never share the token or the key. Whoever has the key can use your phone during a call.

## Good to know

- **Safety.** Claude can act only during a Hey Echo call. Banking, payment and password apps, password fields and security settings are
  blocked. **Hey Echo does what you ask at once,
  without a second question**, including sending, calling, deleting, app permissions and installs, so a misheard request is done too. To be asked
  first, turn on **Ask me again before sending or deleting**. That rule depends on Claude following it.
- **Automatic unlock** is off by default. With it on, anyone who says your phrase near your phone can open it. The PIN is encrypted
  and stays on the phone. One wrong PIN switches it off.
- **After a restart** unlock the phone once by hand. Hey Echo then starts Shizuku again by itself, if Wi-Fi is on.
- **"Ongoing call" pop-up:** to hide it, open Settings, Notifications, Claude, **Voice mode**, and turn off **Show as pop-up**
  (on Honor: untick **Banners**). It can cover a widget at the top of the screen.
  Leave the notification itself on, because muting uses it.
- **A Claude app update can break things**, because this app works with Claude's own windows and notifications.

## If something doesn't work

| Problem | Try |
| --- | --- |
| Nothing happens on the phrase | Check that Hey Echo is on, and that all Setup lines have a tick. Say the phrase alone and pause. |
| It hears the phrase only sometimes | Open **Wake phrase**, tap the microphone and say the phrase. The app learns how you say it. |
| It stops answering after a while | Some phones close apps to save battery. Let Hey Echo and Shizuku run in the background in the phone's battery settings. |
| "Shizuku is off" | Turn on Wi-Fi, open Shizuku and press Start. |
| The assistant opens without a voice call | Open Claude's settings and check what its assistant starts with. |
| Calls don't start while the phone is locked | Turn on "Allow while this phone is locked" in Claude's settings. |
| Claude says it can't reach the phone | Open **Phone control** in Hey Echo. The line under **Connection to Claude** says what is wrong. |

## Build it yourself

You need JDK 17, the Android SDK (platform 34) and Python 3.

```
python get_model.py
./gradlew assembleRelease
```

The app is then in `app/build/outputs/apk/release/`. It is signed with your own computer's key, so remove a downloaded copy first.

How it works inside: [docs/design.md](docs/design.md).

## Made with

[Vosk](https://alphacephei.com/vosk/) (offline speech, Apache 2.0), [Shizuku API](https://github.com/RikkaApps/Shizuku-API) (MIT) and
[ngrok-java](https://github.com/ngrok/ngrok-java) (MIT or Apache 2.0; one constant changed by `fix_ngrok.py` so that Android loads it).
