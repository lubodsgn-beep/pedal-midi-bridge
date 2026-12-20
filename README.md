# pedal-midi-bridge

Build workflow configured with GitHub Actions.


Diagnostic version: microphone input level monitor for checking the analog pedal connection.

Build trigger for input monitor.

Automatic pedal pulse detection: RMS trigger above 12, re-arm at 11 or below, 180 ms debounce; each pulse toggles CC64.

Calibration update: trigger RMS > 22, re-arm RMS <= 16, debounce 300 ms.
