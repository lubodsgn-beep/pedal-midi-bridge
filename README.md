# pedal-midi-bridge

Android app that reads pedal pulses from microphone input and sends MIDI CC64.

Current filter: RMS trigger > 22 for 2 consecutive 16 ms frames; re-arm at RMS <= 16 for 2 consecutive frames; 120 ms debounce to balance fast chord changes and vibration rejection.
