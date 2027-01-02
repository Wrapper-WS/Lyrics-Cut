LyricCut 2.0: new layout and scheduling
Updated video layout, smarter lyric editing, saved word corrections, posting reminders, and direct YouTube scheduling.

- Updated the shared 1080×1920 video layout (used identically for preview and export): title and artist stay at the top left from y=240, lyrics sit from y=390 to y=1520 with 90px–890px horizontal safe margins, current line at 76px white around y=720, up to 2 past lines and up to 5 coming lines at 54px, whole-line fitting so lines are never cut in half, and soft edge fades.
- Made the Trim screen more compact with a 48dp waveform trim bar, thinner yellow handles (keeping 48dp touch areas), single-row Start/Length/End readouts, and two 56dp round Play/Pause and Download icon buttons.
- Tightened the Fix lyrics screen so more lines fit on screen while keeping 48dp touch targets.
- Improved AI line grouping with a second Gemini Flash pass that groups heard words by meaning, rhyme, breaths, and pauses, with order/coverage checks, retry, pause fallback, and a new Regroup lines button with Undo.
- Added Paste correct lyrics to keep your exact lines and spelling while matching timing to saved heard words on the phone without re-uploading, flagging unmatched lines as Please check.
- Kept each song's original lines and original heard words separately from edits, preserved across app database updates.
- Added on-device Similar lines review after editing words, splits, joins, or timing nudges (exact matches ticked, close matches unticked, no copied timestamps, one Undo for the group), plus multi-line Join lines and Use this wording.
- Added My words in Settings with a one-time "Remember this correction?" prompt to suggest saved corrections via the review list and pass preferred spellings to Gemini line grouping.
- Added Share now (MP4 via FileProvider with saved caption copied) and Remind me to post (date/time picker, plain-word notification and alarm prompts, boot-safe reminders, Post to TikTok action, change or cancel) after export and in My videos.
- Added Schedule on YouTube directly from the phone using Google Identity Services (youtube.upload scope only, no client secret): title, description, required Made for kids choice, future schedule or Post now (public), background resumable upload with progress and retry, duplicate-upload protection, truthful status display (Scheduled, Posted, Private, or Failed), and Connect/Disconnect in Settings.
- Added a build workflow step that prints the committed debug.keystore SHA-1 in the build log.
