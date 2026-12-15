#!/usr/bin/env python3
"""Erzeugt die Cookies-Sounds & Lobby-Musik per Code (numpy) → OGG (ffmpeg, libvorbis).
Aufruf über build_pack.py; Ergebnis: <ziel>/assets/cookies/sounds/*.ogg + sounds.json."""
import json, os, subprocess, tempfile, wave
import numpy as np

SR = 44100
RNG = np.random.default_rng(7)


def t(sec):
    return np.arange(int(SR * sec)) / SR


def env(n, a=0.005, d=None, curve=4.0):
    """Hüllkurve: kurzer Anstieg, exponentielles Abklingen."""
    e = np.ones(n)
    na = max(1, int(SR * a))
    e[:na] = np.linspace(0, 1, na)
    rest = n - na
    if rest > 0:
        e[na:] = np.exp(-curve * np.linspace(0, 1, rest)) if d is None else np.exp(-np.linspace(0, rest / SR, rest) / d)
    return e


def tone(freq, sec, kind="sine", vol=1.0, a=0.005, d=None, curve=4.0):
    x = t(sec)
    ph = 2 * np.pi * freq * x
    if kind == "sine":
        w = np.sin(ph)
    elif kind == "tri":
        w = 2 / np.pi * np.arcsin(np.sin(ph))
    elif kind == "square":
        w = np.sign(np.sin(ph)) * 0.6
    elif kind == "bell":
        w = np.sin(ph) + 0.5 * np.sin(2.76 * ph) * np.exp(-x * 6) + 0.25 * np.sin(5.4 * ph) * np.exp(-x * 10)
    else:
        w = np.sin(ph)
    return w * env(len(x), a, d, curve) * vol


def noise(sec, vol=1.0):
    return RNG.uniform(-1, 1, int(SR * sec)) * vol


def lowpass(x, alpha):
    y = np.zeros_like(x)
    acc = 0.0
    for i, v in enumerate(x):
        acc += alpha * (v - acc)
        y[i] = acc
    return y


def bandpass(x, lo_alpha, hi_alpha):
    return lowpass(x, hi_alpha) - lowpass(x, lo_alpha)


def mix(*parts, length=None):
    n = length or max(len(p) for p, _ in parts) + max(int(o * SR) for _, o in parts)
    out = np.zeros(n)
    for p, off in parts:
        o = int(off * SR)
        end = min(n, o + len(p))
        out[o:end] += p[:end - o]
    return out


def norm(x, peak=0.85):
    m = np.max(np.abs(x)) or 1
    return x / m * peak


# ── Effekte ──────────────────────────────────────────────────────────

def crunch(seed):
    """Keks-Knuspern: 3–4 kurze, gefilterte Rausch-Bursts + leiser Pop."""
    r = np.random.default_rng(seed)
    parts = []
    off = 0.0
    for i in range(r.integers(3, 5)):
        n = noise(0.035 + r.uniform(0, 0.02), 1.0)
        b = bandpass(n, 0.05, 0.55) * env(len(n), 0.001, curve=9)
        parts.append((b * r.uniform(0.6, 1.0), off))
        off += r.uniform(0.025, 0.05)
    parts.append((tone(r.uniform(900, 1200), 0.06, "sine", 0.25, curve=12), 0.0))
    return norm(mix(*parts), 0.8)


def deliver():
    """Glöckchen-Zweiklang (Bäcker)."""
    return norm(mix((tone(1318.5, 0.9, "bell", 0.8, d=0.25), 0.0), (tone(1975.5, 0.9, "bell", 0.6, d=0.25), 0.08)), 0.75)


def cube():
    """Weiches 'Plopp' beim Setzen eines Cube-Blocks."""
    x = t(0.14)
    f = 420 * np.exp(-x * 14) + 150
    ph = 2 * np.pi * np.cumsum(f) / SR
    body = np.sin(ph) * env(len(x), 0.002, curve=6)
    click = bandpass(noise(0.015), 0.1, 0.6) * env(int(SR * 0.015), 0.001, curve=10) * 0.4
    return norm(mix((body, 0), (click, 0)), 0.7)


def steal():
    """Alarm: vier kurze Wechseltöne."""
    parts = []
    for i in range(4):
        parts.append((tone(880 if i % 2 == 0 else 660, 0.12, "square", 0.5, a=0.003, curve=2.5), i * 0.14))
    return norm(lowpass(mix(*parts), 0.35), 0.6)


def win():
    """Fanfare: Arpeggio C–E–G–C + Akkord."""
    notes = [523.25, 659.25, 783.99, 1046.5]
    parts = [(tone(f, 0.25, "tri", 0.7, curve=3), i * 0.11) for i, f in enumerate(notes)]
    chord = sum(tone(f, 1.2, "tri", 0.35, a=0.01, curve=2.2) for f in [523.25, 659.25, 783.99, 1046.5])
    parts.append((chord, 0.46))
    parts.append((tone(2093, 1.0, "bell", 0.15, d=0.3), 0.46))
    return norm(mix(*parts), 0.8)


def lose():
    """Absteigend G–Es–C, etwas gedämpft."""
    notes = [392.0, 311.13, 261.63]
    parts = [(tone(f, 0.32 if i < 2 else 0.7, "tri", 0.7, curve=2.5), i * 0.22) for i, f in enumerate(notes)]
    return norm(lowpass(mix(*parts), 0.25), 0.7)


def tick():
    """Holzblock-Klick (Countdown)."""
    return norm(mix((tone(1250, 0.05, "sine", 1, a=0.001, curve=14), 0), (bandpass(noise(0.05), 0.2, 0.7) * env(int(SR * 0.05), 0.001, curve=16) * 0.3, 0)), 0.6)


def start():
    """Aufsteigender Sweep + Akkord."""
    x = t(0.45)
    f = 220 * (2 ** (x / 0.45 * 2))
    sweep = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.linspace(0.2, 0.8, len(x))
    chord = sum(tone(fr, 0.8, "tri", 0.3, a=0.01, curve=2.5) for fr in [523.25, 659.25, 783.99])
    return norm(mix((lowpass(sweep, 0.3), 0), (chord, 0.42)), 0.75)


def kill():
    """Heller Ding."""
    return norm(mix((tone(1480, 0.45, "bell", 0.9, d=0.12), 0), (tone(2960, 0.3, "sine", 0.2, d=0.06), 0)), 0.7)


def quest():
    """Kurzer Erfolgs-Jingle."""
    return norm(mix((tone(783.99, 0.18, "tri", 0.7, curve=3), 0), (tone(1046.5, 0.18, "tri", 0.7, curve=3), 0.09),
                    (tone(1318.5, 0.5, "bell", 0.6, d=0.18), 0.18)), 0.75)


# ── Lobby-Musik ──────────────────────────────────────────────────────

def music():
    """Gemütliche Chiptune-Schleife (C–Am–F–G), 112 BPM, 16 Takte ≈ 34 s."""
    bpm = 112
    beat = 60 / bpm
    bars = 16
    total = bars * 4 * beat
    out = np.zeros(int(SR * total) + SR)
    prog = [("C", [261.63, 329.63, 392.0]), ("Am", [220.0, 261.63, 329.63]), ("F", [174.61, 220.0, 261.63]), ("G", [196.0, 246.94, 293.66])]
    melody_bars = [
        [659.25, 0, 783.99, 659.25, 587.33, 523.25, 587.33, 0],
        [523.25, 0, 659.25, 523.25, 440.0, 0, 493.88, 523.25],
        [440.0, 523.25, 698.46, 0, 659.25, 587.33, 523.25, 0],
        [587.33, 0, 493.88, 587.33, 783.99, 0, 698.46, 587.33],
    ]

    def put(sig, at):
        o = int(at * SR)
        e = min(len(out), o + len(sig))
        out[o:e] += sig[:e - o]

    for bar in range(bars):
        name, chord = prog[bar % 4]
        t0 = bar * 4 * beat
        # Bass (Square, tief) auf jedem Schlag
        for b in range(4):
            f = chord[0] / 2 if b % 2 == 0 else chord[2] / 2
            put(lowpass(tone(f, beat * 0.9, "square", 0.28, a=0.004, curve=3), 0.2), t0 + b * beat)
        # Akkord-Arpeggio (Achtel, leise)
        for e8 in range(8):
            f = chord[e8 % 3] * 2
            put(tone(f, beat * 0.45, "tri", 0.10, a=0.003, curve=5), t0 + e8 * beat / 2)
        # Melodie (ab Takt 5, zweite Hälfte variiert eine Oktave höher)
        if bar >= 4:
            mel = melody_bars[bar % 4]
            octave = 2 if bar >= 12 else 1
            for e8, f in enumerate(mel):
                if f:
                    put(tone(f * octave / 1, beat * 0.48, "tri", 0.26, a=0.005, curve=3.5), t0 + e8 * beat / 2)
        # Hi-Hat (Rauschen) auf Offbeats, Kick auf 1 & 3
        for e8 in range(8):
            if e8 % 2 == 1:
                h = bandpass(noise(0.04), 0.35, 0.95) * env(int(SR * 0.04), 0.001, curve=12) * 0.06
                put(h, t0 + e8 * beat / 2)
        for b in (0, 2):
            x = t(0.18)
            kick = np.sin(2 * np.pi * np.cumsum(120 * np.exp(-x * 25) + 45) / SR) * env(len(x), 0.001, curve=6) * 0.35
            put(kick, t0 + b * beat)
    out = out[:int(SR * total)]
    # sanftes Ein-/Ausblenden für nahtlose Schleife
    fade = int(SR * 0.05)
    out[:fade] *= np.linspace(0, 1, fade)
    out[-fade:] *= np.linspace(1, 0, fade)
    return norm(out, 0.7), total


def write_ogg(sig, path, quality=4):
    pcm = (np.clip(sig, -1, 1) * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        wav = tmp.name
    with wave.open(wav, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())
    os.makedirs(os.path.dirname(path), exist_ok=True)
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", wav, "-c:a", "libvorbis", "-q:a", str(quality), path], check=True)
    os.remove(wav)


def build(assets_dir):
    """assets_dir = .../assets; schreibt cookies/sounds + cookies/sounds.json. Gibt die Musiklänge (s) zurück."""
    snd = os.path.join(assets_dir, "cookies", "sounds")
    effects = {
        "pickup1": crunch(1), "pickup2": crunch(2), "pickup3": crunch(3),
        "deliver": deliver(), "cube": cube(), "steal": steal(), "win": win(), "lose": lose(),
        "tick": tick(), "start": start(), "kill": kill(), "quest": quest(),
    }
    for name, sig in effects.items():
        write_ogg(sig, os.path.join(snd, name + ".ogg"))
    m, length = music()
    write_ogg(m, os.path.join(snd, "music_lobby.ogg"), quality=3)
    sounds = {
        "pickup": {"sounds": ["cookies:pickup1", "cookies:pickup2", "cookies:pickup3"], "subtitle": "Keks geknuspert"},
        "music.lobby": {"sounds": [{"name": "cookies:music_lobby", "stream": True}]},
    }
    for k in ["deliver", "cube", "steal", "win", "lose", "tick", "start", "kill", "quest"]:
        sounds[k] = {"sounds": ["cookies:" + k]}
    with open(os.path.join(assets_dir, "cookies", "sounds.json"), "w") as f:
        json.dump(sounds, f, indent=2)
    return length


if __name__ == "__main__":
    import sys
    print(build(sys.argv[1] if len(sys.argv) > 1 else "out/assets"))
