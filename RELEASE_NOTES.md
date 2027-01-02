LyricCut 2.0: new layout and easy sharing
Updated video layout, smarter lyric editing, saved word corrections, and the new Your post screen.

- Updated the shared 1080×1920 video layout (used identically for preview and export): title and artist stay at the top left from y=240, lyrics sit from y=390 to y=1520 with 90px–890px horizontal safe margins, current line at 76px white around y=720, up to 2 past lines (30%, 18%) and up to 5 coming lines (55%, 47%, 39%, 32%, 26%) at 54px, whole-line fitting so lines are never cut in half, and soft edge fades.
- Made the Trim screen more compact with a 48dp waveform trim bar, thinner yellow handles (keeping 48dp touch areas), single-row Start/Length/End readouts, and two 56dp round Play/Pause and Download icon buttons.
- Tightened the Fix lyrics screen so more lines fit on screen while keeping 48dp touch targets.
- Improved AI line grouping with a second Gemini Flash pass that groups heard words by meaning, rhyme, breaths, and pauses, with order/coverage checks, retry, pause fallback, and a new Regroup lines button with Undo.
- Added Paste correct lyrics to keep your exact lines and spelling while matching timing to saved heard words on the phone without re-uploading, flagging unmatched lines as Please check.
- Kept each song's original lines and original heard words separately from edits, preserved across app database updates.
- Added on-device Similar lines review after editing words, splits, joins, or timing nudges (exact matches ticked, close matches unticked, no copied timestamps, one Undo for the group), plus multi-line Join lines and Use this wording.
- Added My words in Settings with a one-time "Remember this correction?" prompt to suggest saved corrections via the review list and pass preferred spellings to Gemini line grouping.
- Added the Your post screen after export and from finished videos in My videos, with saved Caption (suggested from artist and song title) and optional Description, Send to Metricool direct MP4 share with clipboard copy and share-sheet fallback, Share to another app, and Done.
- Removed the earlier reminders and YouTube scheduling features, their Settings options, extra permissions, and the SHA-1 build workflow step.
