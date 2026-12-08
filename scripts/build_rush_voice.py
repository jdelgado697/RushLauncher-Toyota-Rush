#!/usr/bin/env python3
"""Generate offline navigation clips with Piper neural TTS at build time only."""
from pathlib import Path
import wave
import tempfile
import urllib.request
from piper import PiperVoice, SynthesisConfig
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
timings = {"soon":"Dentro de poco", "d100":"A unos cien metros",
           "d200":"A unos doscientos metros",
           "d300":"A unos trescientos metros",
           "d400":"A unos cuatrocientos metros",
           "d500":"A unos quinientos metros"}
phrases = {"test":"Prueba de voz de Rush Launcher. En doscientos metros, gira a la derecha.",
           "start":"Todo listo. Sigue la ruta.",
           "arrived":"Llegaste a tu destino."}
for timing, prefix in timings.items():
    for action, words in actions.items():
        phrases[timing+"_"+action] = prefix+", "+words+"."
# Voice model: es_MX-claude-high; repository MIT, dataset Apache-2.0.
# Only synthesized WAV files ship in APK, not Piper or the ONNX model.
with tempfile.TemporaryDirectory() as tmp:
    folder=Path(tmp)
    url="https://huggingface.co/rhasspy/piper-voices/resolve/bae641dcb5a608cff81ccaf7ff018baaca1a33e1/es/es_MX/claude/high/"
    name="es_MX-claude-high.onnx"
    for file in (name,name+".json","MODEL_CARD"):
        urllib.request.urlretrieve(url+file,folder/file)
    card=(folder/"MODEL_CARD").read_text(encoding="utf-8")
    assert "apache-2.0" in card.lower(), "Unexpected voice dataset license"
    (root/"VOICE_MODEL_CARD.txt").write_text(card,encoding="utf-8")
    model=PiperVoice.load(str(folder/name))
    for key,text in phrases.items():
        target=root/("rushvoice_"+key+".wav")
        with wave.open(str(target),"wb") as wav:
            model.synthesize_wav(text,wav,syn_config=SynthesisConfig(length_scale=1.04,noise_scale=0.667,noise_w_scale=0.8))
        with wave.open(str(target)) as wav:
            assert wav.getnframes()>1000 and wav.getnchannels()==1

print("Generated",len(phrases),"Spanish voice prompts")
