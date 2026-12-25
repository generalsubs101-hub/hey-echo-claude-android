"""Records the requests the phone feeds silently to Claude when a call opens, so Claude speaks first in its own voice.
Usage: make_cue.py [cue|home|back|eyes ...]   (all when none is named)"""
import pathlib
import subprocess
import sys
import edge_tts

OUT = pathlib.Path(__file__).parent / "app/src/main/assets"
SAY = {   # text, speed. Shorter is faster, but must still give the user's wording ("Hey <name>, how can I help you?")
    # The first sentence stops Claude from asking "phone or laptop?": it must know before the first request, and the tools' own texts come too late.
    "cue": ("Do everything on my phone. Greet me by name, and ask: how can I help you?", "+65%"),
    "home": ("Do everything on my phone. I just came home. Welcome me by name. Then brief me in a few short sentences: what is still on my calendar today, "
             "new important emails, and reminders. Only look, do not send or change anything.", "+50%"),   # welcome home
    "back": ("Do everything on my phone. I am back at my desk. Say hi to me by name, short and warm. Then tell me in one or two short sentences only what is new: "
             "the next thing on my calendar today and new important emails. Only look, do not send or change anything.", "+50%"),   # after a quiet hour
    "eyes": ("Eyes up! Say only: Photo, or video?", "+50%"),   # the wake phrase was followed by "eyes up"
}
for name in sys.argv[1:] or SAY:
    for attempt in range(4):   # the service sometimes returns no audio
        try:
            edge_tts.Communicate(SAY[name][0], "en-US-BrianNeural", rate=SAY[name][1]).save_sync("cue_tmp.mp3")
            break
        except edge_tts.exceptions.NoAudioReceived:
            if attempt == 3:
                raise
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", "cue_tmp.mp3", "-af",
                    "silenceremove=start_periods=1:start_threshold=-45dB,areverse,silenceremove=start_periods=1:start_threshold=-45dB,areverse,acompressor=threshold=-24dB:ratio=6:makeup=8,loudnorm=I=-14:TP=-1,adelay=60",
                    "-f", "s16le", "-ac", "1", "-ar", "48000", str(OUT / f"{name}.pcm")], check=True)
    pathlib.Path("cue_tmp.mp3").unlink()
