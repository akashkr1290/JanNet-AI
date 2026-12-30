import 'dart:async';

import 'package:web/web.dart' as web;

web.AudioContext? _audio;
Timer? _timer;

/// Two tones a second, made by the browser. It stays silent when the person
/// has not touched the page yet (a rule of browsers).
void webAlarmOn() {
  if (_timer != null) return;
  final audio = _audio = web.AudioContext();
  void beep() {
    try {
      final tone = audio.createOscillator();
      final volume = audio.createGain();
      volume.gain.value = 0.3;
      tone.frequency.value = 880;
      tone.connect(volume);
      volume.connect(audio.destination);
      tone.start();
      tone.stop(audio.currentTime + 0.25);
    } catch (_) {
      // No sound in this browser: the red page still shows.
    }
  }

  beep();
  _timer = Timer.periodic(const Duration(milliseconds: 500), (_) => beep());
}

void webAlarmOff() {
  _timer?.cancel();
  _timer = null;
  _audio?.close();
  _audio = null;
}
