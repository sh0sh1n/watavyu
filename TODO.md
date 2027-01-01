# TODO

Known bugs and planned work, in place of GitHub issues. Finished items are deleted, not ticked. How to keep this file: [AGENTS.md](AGENTS.md#keeping-todomd-and-agentsmd).

Each item says what blocks it and how it is known:

- **ready**: can be done now. **needs the owner**: waits on a product decision. **future**: kept for later consideration, not planned.
- *verified*: reproduced or measured. *from reading*: seen in the code, not exercised in the running app.

Items are in priority order within each section.

## Measures

Updated 2026-11-08. Re-measure with the commands in [BUILDING.md › Analysis Reports](BUILDING.md#analysis-reports).

| Measure | Before cleanup (2026-10-14) | Now |
|---|---|---|
| Java source (main) | 242 files, 42.5k lines | 141 files, 24.6k lines |
| Tests / line coverage | 113 / 9.9% | 764 / 73.5%; views 62%, undo edits 94% |
| Runtime dependencies / with known vulnerabilities | 28 / 8 | 13 / 0 |
| Error Prone + javac lint warnings | 1,227 | 0: every compile fails on one, with `serial` off (about 130) |
| PMD / SpotBugs findings; PMD god classes | 626 / 113; 16 | 100 / 0 (PMD only in size and complexity and three deliberate catch-alls; the rest gated); 14 |
| Never-invoked methods (`dead-code.py`) | 109+ | 28: test-only accessors, unused settings setters, and Swing overrides the script cannot see |
| Static global access (`grep -rohP 'Watavyu\.(get\|set)\w*\(' src/main/java \| wc -l`) | about 330 call sites | 0: each tab's `ProjectController` is passed to what it owns |

## Bugs

**B24. A playback integration test fails now and then.** ready, *verified* five times. On 2026-11-04 twice, on 2026-11-07 once, on 2026-11-08 once and on 2026-11-11 once (each time the first run after a full build, and each followed by passing reruns), `PlaybackIntegrationTest.playsForwardFromAnOnset` failed "the paused position follows playback": after a second of play, pausing reported a frame (`currentFrame`) more than 2 frames behind the last one the probe saw shown. It ran straight after a full build, so load may be the trigger; whether the pause lands behind the picture or the test's bound is too tight is not known.

**B25. A clip put back in play can start up to 1.5 s off the clock.** ready, *from reading*. A clip out of play (its column hidden, or covered by a later overlapping clip) is paused, and each tick moves it to the clock's time only once it has drifted by `ClockTimer.SYNC_THRESHOLD` (1.5 s). Put back in play while the clock runs, it starts from where it last was (`StreamViewerDialog.startIfRunningThrough`) and plays at the clock's rate, so the drift never reaches the threshold and the picture stays behind the annotations. Seeking to the clock's time before starting would fix it; measure what the seek adds to the start (`PlaybackIntegrationTest.playbackWithAudioStartsPromptly`) first.

**B26. Playing from past the end of the media jumps back to it.** ready (owner: decide), *from reading*. With stop at end of media on (`stopAtEndOfMedia`), pressing play with the needle past the end of the last clip, as after jumping to an annotation there, pauses at the next tick and moves the needle back to the end of the media (`ClockTimer.pauseAtEnd`), so nothing between the end of the media and the end of the timeline can be played. The edge of the timeline lets playback that starts there and heads away carry on (B7); whether playback past the end of the media should do the same, playing on to the timeline's end, is the owner's call.

**B27. The first playback test can start before the picture shows.** ready, *verified* once. On 2027-01-01, in the first run after a full build, `PlaybackIntegrationTest.open` failed "The first frame shows after opening" and skipped the class's other tests; the 8 full runs after it passed, 4 of them straight after a full build. `FrameProbe.settledFrame(200)` takes a picture still white after 200 ms as settled, so a slow first frame fails the test; waiting for a first frame before timing would fix that.

## Features

**F18. Media formats left to check by hand.** ready, high priority (owner). Watavyu converts what its player cannot play (BUILDING.md › Conversion), tested on small made files. Try real recordings: a phone's, for HDR colour and which way up it is; an interlaced camcorder's; DivX or Xvid, whose frames come one late if it has B-frames; and sound in each, as tests check only its codec.

**F19. Sound tracks marked as off, in files played as they are.** needs the owner, *verified*. An MP4 or QuickTime file marks each sound track as on or off, and AVFoundation mixes those that are on and leaves the others silent, with no notice; ffmpeg, for one, turns on only the first when it writes an MP4. Converted copies have every track on (`Recipe`). To match, the media library's patch could switch every track on when it opens a file, at the cost of playing alternatives, such as a second language, at once.

**F12. Edit history in the controls drawer.** ready, medium priority (owner). Below the controls, a list of the edits that can be undone and redone, newest first, from the spreadsheet's undo history (`SpreadsheetUndoManager`; each edit has a presentation name, and `SpreadSheetEdit.toString` already formats one with its time). Hiding the drawer hides both, so the space can be reclaimed with one toggle. Datavyu's separate Undo History window was removed in the cleanup; this replaces it.

**F10. Offsets below onsets, and point cells without offsets.** ready, medium to low priority (owner). A cell shows its onset and offset side by side, which sets a column's minimum width. Put the offset at the bottom of the cell, so columns can shrink thinner, and add a setting to leave the offset out entirely for point cells (offset = onset), which new cells are by default (`SpreadsheetCell`, `TimeStampDataValueEditor`, the column width limits in `SpreadsheetColumn`).

**F11. Shorter cell times.** ready, low priority (owner). Where a cell's onset and offset both start with zero fields, leave those fields out of both: `00:00:04:028` and `00:08:04:028` show as `00:04:028` and `08:04:028`. The playhead keeps every field. Editing a shortened time needs a rule for what is typed.

**F2. Dragging clips in the spreadsheet, with snapping.** future (owner: low priority; may be dropped). Clips move only by typing their onset. Dragging a clip cell would move it, snapping for easy alignment as Datavyu's track dragging did: `TracksEditorController.snapOffset` on `main` before the cleanup snapped a track's start, end and bookmarks to time zero, the needle, the region of interest and the other tracks' starts, ends and bookmarks, within 5 seconds. A locked column's clips stay put.

**F13. Light or dark while running: the Mac's, or the user's choice.** ready, low priority, *from reading*. The palette is chosen once at startup (`SpreadsheetTheme.PALETTE`, from `Appearance`, which the `watavyu.appearance` property can force), so a change of macOS appearance shows only after a restart, and there is no choice in the app. Wanted (owner): follow the Mac by default, and let the user switch between light and dark at any time while running. Scope, a day or two, mostly mechanical:
- Setting and menu: `appearance` in `Settings` (`system`, `light` or `dark`, default `system`) and a three-way choice in a menu; which menu is the owner's. This revises the 2026-10-14 decision that colours follow the Mac rather than a setting.
- A palette that can change: `PALETTE` is a `static final` read at 60 places in 17 files. It becomes an accessor, and the four constants built from it when their classes load (`SpreadsheetEmptyCell.NORMAL_BORDER`, `SpreadsheetView.PLAYHEAD_LINE`, `VocabElementV.FOCUSED` and `WARNING_MARK`) are made when used.
- Repainting: a switch gives FlatLaf the new palette's defaults, installs `FlatMacLightLaf` or `FlatMacDarkLaf` and calls `FlatLaf.updateUI()`, which walks every window. Components that take palette colours once in their constructors (cells, headers, the drawer, the playhead, the code editor) re-read them in `updateUI`. Missed spots keep the old colours until a restart; they are found by switching back and forth in the running app.
- Title bars already follow the Mac (`apple.awt.application.appearance=system`). A choice that differs from the Mac needs each window's `apple.awt.windowAppearance` client property (`NSAppearanceNameAqua` or `NSAppearanceNameDarkAqua`), to be confirmed on this JDK.
- Noticing the Mac change: Java has no event for it. The cheapest way is to re-read `AppleInterfaceStyle` (`Appearance`, which runs `defaults`, off the EDT) whenever Watavyu becomes the active app, since the change is made in System Settings. A timer or a native notification listener are the alternatives.
- Tests: how a setting and the Mac's appearance resolve to a palette, and that a switch re-colours a sample component tree (headless). The rest is checked in the running app.

**F14. A clearer selected column header in Paper.** ready, low priority, *verified* (contrast measured). A selected column's header has a bar in the selection colour along its bottom (`SpreadsheetColumn.headerBorder`), at 2.7:1 against Paper's chrome, under the 3:1 the other marks keep (`PaletteTest`). Use the accent, a thicker bar, or a selection colour tuned for chrome.

**F17. Opening projects from Finder.** ready, *from reading*. The app answers macOS's request to open a file (`MacOS.loadCompileHandler`), but its bundle declares no document type, so double-clicking a `.watavyu.json` does not offer Watavyu, and claiming `json` would claim every JSON file. Declare an exported type (`com.sh0sh1n.watavyu.project`, conforming to `public.json`) for the compound extension `watavyu.json` through jpackage's file associations or the Info.plist, and check in Finder that it takes only project files.

## Research

**U2. Project structure.** needs the owner. Spreadsheets are usually instances of a project template, and coding passes (columns and their codes) are reused across experiments. Datavyu handled this with Ruby scripts that created a spreadsheet, or migrated one when the template changed; that worked imperfectly and is not to be recreated. Explore how projects, templates, spreadsheets and portable coding passes relate, likely as a folder hierarchy, and where large videos live (often copied locally from a network share for speed). The project file holds everything until this is settled.

**U4. Media identity and cached details.** Whether a clip's media is the file it was coded against, and what to trust when opening it goes wrong. Today a clip's cached details (length, size, frame rate) are replaced by whatever its file reports when it opens (`MediaPlayers.open`), so a file that opens but reports wrongly, or a different file at the same path, overwrites details that were right. Revisit with fingerprinting the media (owner: later), so a clip knows its file. A future idea (owner): filler cells with no media, as placeholders in a media column.

**U6. How people hear of new releases.** needs the owner, deferred (2026-12-18). Betas are published as GitHub pre-releases (BUILDING.md › Distribution), and testers watch the repository's releases for now. The app makes no network connections, so it cannot check for updates itself; how users learn of new versions is to be settled before the first full release.

## Dependencies

**D3. SpotBugs Gradle plugin 6.5.15.** ready from 2026-12-10, *verified*. 6.5.13 (`gradle/libs.versions.toml`) calls `Configuration.setVisible`, which Gradle 9 deprecates and Gradle 11 removes, so every build warns of deprecated features. 6.5.15, released 2026-11-26, stops calling it (spotbugs-gradle-plugin #1848). It waits until it has been out two weeks.

## Refactors

Tech debt is paid down in the Java app rather than left for the C++ rewrite (AGENTS.md › North Star, 2026-11-03). The items run in this order, each behaviour-preserving unless it says otherwise, and each pins the behaviour it touches with tests, since most views and undo have none.

**R12. The last warnings and findings.** ready, alongside the others. Every compile, SpotBugs and all but ten PMD rules fail the build on a finding (BUILDING.md › Lint). Left: PMD's size and complexity rules (97 findings: 14 god classes, 27 classes with too many methods, 41 complex methods, and coupling, length, imports and fields), which structural refactors shrink better than a pass of their own; javac's `serial` lint, off with about 130 warnings from Swing views that are never serialized (clearing it means `serialVersionUID`s and `transient` fields throughout); and PMD's two catch-all rules, held above zero by three deliberate catches (`ClockTimer.guarded`, `JavaFxVideoPlugin.readFrames`, `VideoController.openStream`), so a new catch-all does not fail the build until those are restructured.

**R15. One class for each data-model type.** ready, low priority (owner), *from reading*. `DataStore`, `Column` and `Cell` (`models`) are interfaces with one implementation each, `DefaultDataStore`, `DefaultColumn` and `DefaultCell`, left from Datavyu's pluggable database. Merging each pair into one class would retire the `Default*` names and the duplicated declarations.
