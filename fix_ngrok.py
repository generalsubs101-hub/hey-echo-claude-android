"""ngrok-java-native 1.1.1 (MIT/Apache-2.0) answers JNI_OnLoad with version 1.8, which Android refuses (it accepts up to 1.6).
Changes that one constant from 0x10008 to 0x10006 in our bundled copy. Does nothing if already changed."""
import struct
P = "app/src/main/jniLibs/arm64-v8a/libngrok_java.so"
b = bytearray(open(P, "rb").read())
shoff, = struct.unpack_from("<Q", b, 0x28); shn, = struct.unpack_from("<H", b, 0x3C)
sec = [struct.unpack_from("<IIQQQQIIQQ", b, shoff + 64 * i) for i in range(shn)]
dyn = next(s for s in sec if s[1] == 11); st = sec[dyn[6]][4]
for o in range(dyn[4], dyn[4] + dyn[5], 24):
    name, _, _, _, val, size = struct.unpack_from("<IBBHQQ", b, o)
    if b[st + name:st + name + 11] == b"JNI_OnLoad\0": break
else: raise SystemExit("no JNI_OnLoad")
text = next(s for s in sec if s[3] <= val < s[3] + s[5]); at = val - text[3] + text[4]
words = [struct.unpack_from("<I", b, at + i)[0] for i in range(0, size, 4)]
print("JNI_OnLoad", size, "bytes", [hex(w) for w in words][:40])
MOV8, MOV6 = 0x52800100, 0x528000C0   # mov w0, #8 / #6, before movk w0, #1, lsl #16
hits = [i for i, w in enumerate(words) if w & ~0x1F == MOV8 and any(x == 0x72A00020 | (w & 0x1F) for x in words[i:i + 4])]
if not hits and any(w & ~0x1F == MOV6 for w in words): raise SystemExit("already changed")
if len(hits) != 1: raise SystemExit(f"unexpected code, nothing changed: {hits}")
struct.pack_into("<I", b, at + 4 * hits[0], MOV6 | (words[hits[0]] & 0x1F))
open(P, "wb").write(b); print("changed")
