#!/usr/bin/env python3
"""Generate offline navigation clips with Piper neural TTS at build time only."""
from pathlib import Path
import wave
import tempfile
import urllib.request
from piper import PiperVoice
root = Path("app/src/main/assets/rush_voice")
root.mkdir(parents=True, exist_ok=True)
actions = {
    "left": "gira a la izquierda",
    "right": "gira a la derecha",
    "keep_left": "mantente a la izquierda",
    "keep_right": "mantente a la derecha",
    "straight": "continúa recto",
    "roundabout": "entra en la rotonda",
    "uturn": "realiza un cambio de sentido donde esté permitido",
    "approach": "llegarás a tu destino",
    "follow": "sigue la ruta indicada en el mapa",
}
timings = {"soon":"Pronto", "d100":"En aproximadamente cien metros",
           "d200":"En aproximadamente doscientos metros",
           "d300":"En aproximadamente trescientos metros",
           "d400":"En aproximadamente cuatrocientos metros",
           "d500":"En aproximadamente quinientos metros"}
phrases = {"test":"Prueba de voz de Rush Launcher. En doscientos metros, gira a la derecha.",
           "start":"Ruta calculada. Comienza la navegación.",
           "arrived":"Llegaste a tu destino."}
for timing, prefix in timings.items():
    for action, words in actions.items():
        phrases[timing+"_"+action] = prefix+", "+words+"."
# Voice model: es_MX-ald-medium; repository MIT, dataset Unlicense.
# Only synthesized WAV files ship in APK, not Piper or the ONNX model.
with tempfile.TemporaryDirectory() as tmp:
    folder=Path(tmp)
    url="https://huggingface.co/rhasspy/piper-voices/resolve/4a409e3cbfd0a189930b38f127a38e107677e8ac/es/es_MX/ald/medium/"
    name="es_MX-ald-medium.onnx"
    for file in (name,name+".json","MODEL_CARD"):
        urllib.request.urlretrieve(url+file,folder/file)
    card=(folder/"MODEL_CARD").read_text(encoding="utf-8")
    assert "unlicense.org" in card.lower(), "Unexpected voice dataset license"
    (root/"VOICE_MODEL_CARD.txt").write_text(card,encoding="utf-8")
    model=PiperVoice.load(str(folder/name))
    for key,text in phrases.items():
        target=root/("rushvoice_"+key+".wav")
        with wave.open(str(target),"wb") as wav:
            model.synthesize_wav(text,wav)
        with wave.open(str(target)) as wav:
            assert wav.getnframes()>1000 and wav.getnchannels()==1

print("Generated",len(phrases),"Spanish voice prompts")
