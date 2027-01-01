LyricCut 1.0: video export

- Created one shared 1080×1920 pure-black video renderer using Inter for both the live preview and the exported video, with a 72px bold current line gliding upward over 350ms, faded surrounding 48px lines, 80px side margins clear of the bottom 20%, three soft dots during gaps over 4 seconds, and small title and artist text for the first 3 seconds of the clip.
- Updated the trim screen with a full-song waveform below the 9:16 preview and above the buttons, two yellow handles to resize the selection, dragging the middle to move the whole clip (5 to 59 seconds, defaulting to the first 59 seconds), Start, Length, and End time readouts, and selection-only Preview playback.
- Added real MP4 export using Jetpack Media3 Transformer (1080×1920, 30fps, H.264 video and AAC audio) with trimmed audio kept in step with the lyrics and saved to Movies/LyricCut.
- Export now runs in the background with a foreground service, live progress, and a Cancel button so it keeps working if the screen turns off.
- Share video shares the finished MP4 file, and Done keeps the project in My videos when Keep my history is on or removes the project and copied audio when it is off.
