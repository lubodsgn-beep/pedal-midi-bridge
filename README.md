# pedal-midi-bridge

Android app that reads pedal pulses from microphone input and sends MIDI CC64.

Current filter: RMS trigger > 22 for 2 consecutive 16 ms frames; re-arm at RMS <= 16 for 3 consecutive frames; 500 ms debounce to reject vibration and repeated noise pulses.
