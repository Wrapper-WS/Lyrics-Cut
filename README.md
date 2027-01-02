# LyricCut

LyricCut turns a song into a short scrolling lyrics video. It finds or writes the lyrics, lets you correct the timing and words, trims to 59 seconds or less, and helps you post.

## Features

- **Add a song:** Pick an audio file from your phone. Song title and artist fill in automatically from the file tags when empty.
- **Find or transcribe lyrics:** Checks LRCLIB first for matching synced lyrics (within ±3 seconds of the song length). When synced lyrics aren't available, LyricCut can transcribe the song with Gemini word timestamps and group the heard words into lyric phrases using a second Gemini Flash request, or you can paste lyrics yourself.
- **Fix lyrics editor:**
  - Tap a line to jump the song there, tap words to edit, or tap a start/end time to nudge it sooner or later, match the current playback position, play just that line, or shift following lines together.
  - Press and hold for line options to add a line below, split a line, join with the next line, or delete it.
  - **Paste correct lyrics** keeps your exact lines and spelling while matching timing to the saved heard words locally without re-uploading the song; unmatched lines are flagged **Please check**.
  - **Regroup lines** regroups existing songs into phrase lines with full **Undo**.
  - **Select** multiple lines to join adjacent lines in one tap or apply **Use this wording** across selected lines while keeping each line's own timing.
  - **Original / English / Both** switch translates lyrics to English when a Google AI key is saved and re-translates edited lines.
  - **Similar lines** review bar matches changes against the song's originally heard words on-device (exact matches start ticked, close matches unticked) and applies only what you tick, with one **Undo** for the batch and no copied timestamps.
  - **Original preservation:** Each song keeps its original lines and original heard words separately from your edits.
- **My words (Settings):** When you fix a word or phrase, LyricCut asks once if you want to remember it. Saved entries can be viewed, edited, or deleted in Settings, are suggested via the review list on new songs without auto-applying, and help guide Gemini line grouping with preferred spellings.
- **Video layout & fonts:** Shared 1080×1920 pure-black renderer used identically for both live previews and MP4 export:
  - Song title (40px bold) and artist (32px at 60% white) stay at the top left starting at `y=240` for the whole video.
  - Lyrics sit between `y=390` and `y=1520` (left margin `90px`, right edge `890px`), leaving room clear of app buttons and captions.
  - Current line (76px white) starts around `y=720`, with up to 2 past lines above and up to 5 coming lines below (54px) that softly fade near the edges and never cut a line in half.
  - Choose between **Plus Jakarta Sans**, **Inter**, and **Bricolage Grotesque** in Settings.
- **Compact Trim & MP4 export:** 9:16 preview above a 48dp full-song waveform trim bar (5–59 seconds), Start / Length / End readouts, and round Play/Pause and Download buttons. Exports 1080×1920 H.264/AAC MP4 in the background to `Movies/LyricCut` with progress and Cancel.
- **Share & reminders:** Write a caption once per video. **Share now** opens the Android share sheet with the MP4 and copies the caption. **Remind me to post** schedules a notification (with plain-word notification and exact-alarm prompts, surviving phone restarts) whose **Post to TikTok** button copies the caption and opens TikTok (or the share sheet if TikTok isn't installed).
- **Schedule on YouTube:** Upload directly from the phone with Google Identity Services (`youtube.upload` scope only, no client secret stored in the app). Set title, description, required **Made for kids** choice (Yes or No), and either a future publish date/time (private + `publishAt`) or **Post now (public)**. Uploads run in the background with progress, retry, and duplicate-upload protection, and show YouTube's actual returned status (**Scheduled**, **Posted**, **Private**, or **Failed**). Connect or disconnect in **Settings**.
- **My videos & history:** Reopen, rename, delete, share, set reminders, or check YouTube status for saved videos. Toggle **Keep my history** in Settings.

## How to get a Gemini key

A Google AI (Gemini) key is only needed when LyricCut can't find matching synced lyrics online, when you use **Regroup lines**, or when you translate lyrics to English. Your key stays on your phone.

1. Open [Google AI Studio](https://aistudio.google.com/apikey) in your browser.
2. Sign in with your Google account.
3. Tap **Create key** and copy the key it gives you.
4. In LyricCut, open **Settings**, paste the key into the **Google AI key** box, and tap **Save key**.

## App details

- **App name:** LyricCut
- **Package name:** `com.aistudio.lyriccut.kvnrqx`
