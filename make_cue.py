"""Records the requests the phone feeds silently to Claude when a call opens, so Claude speaks first in its own voice.
Usage: make_cue.py [cue|eyes ...]   (all when none is named)"""
import pathlib
import subprocess
import sys
import edge_tts

OUT = pathlib.Path(__file__).parent / "app/src/main/assets"
SAY = {   # text, speed. Shorter is faster, but must still give the user's wording ("Hey <name>, how can I help you?")
    "cue": ("Greet me by name, and ask: how can I help you?", "+60%"),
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
