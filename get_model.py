"""Downloads the offline speech model (Vosk small English, about 40 MB, Apache 2.0) into the app. Needed once, before the first build."""
import io
import pathlib
import urllib.request
import zipfile

URL = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
OUT = pathlib.Path(__file__).parent / "app/src/main/assets/model"

if (OUT / "am/final.mdl").exists():
    raise SystemExit("The model is already there.")
print("Downloading...")
with zipfile.ZipFile(io.BytesIO(urllib.request.urlopen(URL).read())) as z:
    for name in z.namelist():
        inside = name.split("/", 1)[1]   # without the top folder
        if inside and not name.endswith("/"):
            to = OUT / inside
            to.parent.mkdir(parents=True, exist_ok=True)
            to.write_bytes(z.read(name))
print("Done:", OUT)
