<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/logo-dark.png">
    <img src="docs/logo-light.png" alt="Mixcarver: A desktop app for cutting mixes and splitting stems" width="560">
  </picture>
</h1>

> [!WARNING]
> **This is the Mac version, and it is experimental.** So far it has only been tested automatically, on GitHub's virtual Macs, and not yet by a person on a real one. Expect rough edges, and keep your own copies of anything important. The finished version is the [Windows one](https://github.com/FossaBu/mixcarver/tree/main).
>
> **Needs an Apple chip (M1 or newer) and macOS 14 or newer.** Macs with an Intel processor won't work.
>
> [Install it](#install) · [Try the two stem engines](#two-stem-engines) · [Report what you find](#reporting-problems)

**A graphical front end for yt-dlp, FFmpeg and Demucs, with mix cutting, tagging and cover art built in.**

Mac app that saves playlists, albums and songs you have the right to keep, cuts long mixes into separate tagged tracks, and splits songs into stems (vocals, drums, bass and more). It works with links and with audio files you already have. It reads links from YouTube, YouTube Music and [several other music sites](#sites) through [yt-dlp](https://github.com/yt-dlp/yt-dlp), and makes stems with [Demucs](https://github.com/adefossez/demucs).

> **Unofficial.** Not made, approved or supported by YouTube, Google or any other site it can read. Only download music you have the right to keep. YouTube's terms, and those of many other sites, generally don't allow downloading, and how you use this app is your responsibility.

## Find music, archive it, carve it up into tracks, and split it any way you like

Mixcarver separates finished songs into their parts, known as stems: vocals and instrumental, or drums, bass and more.

- **Don't like the vocals?** Separate them off to make a custom instrumental album.
- **Want just the beat?** No problem. Separate into 4 stems and select only the drums.

<sub>The pictures on this page show the Windows version. The Mac version has the same layout, with slightly different buttons and lettering.</sub>

![The Mixcarver window: an album from a link, its songs, and the tracks and stems of the selected ones](docs/overview.png)

### Cut a long mix into tracks
It uses the timestamps that come with the mix, a `.cue` file, or a track list you paste in. If there is none, play the mix in the app and mark the cuts by ear.

![A long mix cut into six tagged tracks at their start times](docs/cut.png)

![Listen and cut: the waveform of a whole mix, a zoomed view around the play line, and the tracks with their fades](docs/listen.png)

If the page lists the songs without times, each cut you make takes the next name. Timed comments from the page show as dots on the waveform.

![Listen and cut with a tracklist next to the cuts, and timed comments on the waveform](docs/tracklist.png)

### Split songs into stems
Get vocals and instrumental, 4 stems (vocals, drums, bass and other), or 6 with guitar and piano. Keep only the parts you want, with separate settings for each song.

![The stem options, and the waveforms of the vocals, drums, bass and other parts of one song](docs/stems.png)

### Make loops and sample packs
Cut loops and one-shots from any song or stem. Snap cuts to the nearest hit, put the tempo in the file name, and collect everything in a pack that lists where each sound came from.

![Listen and cut with a drum stem cut into two-bar loops at 129 BPM](docs/samples.png)

### Give each track its own cover
Use your own picture, search Deezer, or keep the original.

![The cover window open over a cut mix, with the options to choose an image file, search Deezer or use the original](docs/covers.png)

### Queue it all up
Line up as many songs, mixes and stem splits as you want, each with its own settings, and let them run while you're away. The queue picks up where it left off if the app closes or the power goes.

![The queue window open over the app, with finished and waiting songs](docs/queue.png)

### Add radio stations
A plugin is a single file that adds one more site, such as a station with past shows. All your stations share one list, and their shows can be cut at the station's own setlist. No plugins come with the app, but [making one](PLUGINS.md) takes a little JavaScript.

![The Stations window with the shows of two made-up stations, and an episode cut at its setlist](docs/stations.png)

### Easy troubleshooting
If a link won't load, select it to see the reason and what to try next.

![A link that failed to load, with the reason and a suggested fix](docs/links.png)

<sub>Music and covers shown: songs from *Ashes* and *The Shade From Our Trees* by [Josh Woodward](https://www.joshwoodward.com/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). For these pictures, six of the songs were joined into one mix and "Let It In" and "Shade" were split into stems. The comments shown are made up. Josh Woodward isn't connected with this app.</sub>

## Requirements

> **A Mac with an Apple chip (M1 or newer) and macOS 14 or newer. Links need an internet connection.**
>
> **Stems are optional, and need more:**
> - **Extra download: about 300 MB, plus the models. The second engine is about 300 MB more**
> - **Free disk space: a few GB**
> - **Memory: 16 GB or more recommended.** 8 GB may be tight for long songs

There are no speed measurements from real Macs yet. Once stems are set up, the app measures your own Mac and shows a rough time next to the stem options.

Downloading takes roughly 4 to 8 seconds a song, depending on your connection. A 12-song album took about 45 seconds on both computers.

## Install
1. Open [Releases](https://github.com/FossaBu/mixcarver/releases) and find the one named **Mixcarver for Mac (experimental)**. It is marked *Pre-release*. The one marked *Latest* is for Windows.
2. Under **Assets**, download the file ending in `-mac.dmg`.
3. Open it and drag Mixcarver into Applications.
4. Open Mixcarver. macOS blocks it, because the app isn't signed with a paid Apple developer account. Close that message.
5. Go to **System Settings > Privacy & Security**, scroll down and press **Open Anyway**. This is needed once for each version you install.
6. If macOS asks whether Mixcarver may use a folder such as Downloads, allow it for the folders you want to use.

Java is included.

**To remove it**, delete Mixcarver from Applications, and the hidden `.mixcarver` folder in your home folder (press Cmd+Shift+. in Finder to see it).

## Reporting problems
Please [open an issue](https://github.com/FossaBu/mixcarver/issues) and say:
- which Mac you have (Apple menu > About This Mac) and its macOS version
- what you did, and what happened instead
- for stems, which engine was used and how long it took
- the text from **Show log** at the bottom right. It can contain folder names from your Mac, and issues are public, so look through it first.

## Run
Open Mixcarver from Applications.

**Dark theme** at the top right switches between a light and a dark look. 

![The app in its light and dark theme](docs/theme.png)

For links, the app uses three helper programs: `yt-dlp`, `ffmpeg` and `deno`. For files on your Mac it only needs `ffmpeg`. It looks for them in this order:
1. `~/.mixcarver/tools`, where the app installs its own copies
2. a `tools` folder next to the app
3. the folder of Stacher, if you have it (its copies are used but never changed)
4. for `ffmpeg` only, the `PATH` and the folders of Homebrew and MacPorts

If any are missing, the app offers to download them when you first add a link or a file. You can also press **Download engine** at the top right. Once they are there, that button says **Update engine** and fetches the latest yt-dlp. yt-dlp and Deno come from their official GitHub releases, and FFmpeg from [Martin Riedl's build server](https://ffmpeg.martin-riedl.de). All are checked against their published SHA-256.

**If downloads start failing, press Update engine first.** Sites change often, and yt-dlp releases follow.

## Use
1. **Links and files**: paste a playlist, album, song or channel link, or type words to [search](#searching), and press Enter. A link to a song *inside* a playlist loads the playlist with only that song ticked.
   For music you already have, press **Add files** or **Add folder**, or drop files, folders and `.cue` sheets anywhere on the window. It reads MP3, M4A, AAC, FLAC, WAV, AIFF, OGG and OPUS. They appear together as *Files on this Mac*. Your original files are never changed.
2. **Songs**: tick what you want. **Tick** *All*, *None*, or add the songs you *Selected*. Select one or more to see their tracks.
3. **Tracks and stems**: double-click an artist, title or start time to change it, and click a picture to see it large. A mix shows the tracks it will be cut into: untick the ones you don't want. Press **+ Stems** on any song you want split.
4. Choose the format and press **Download** or, for files, **Save**.

The save folder, format and *Square* are remembered separately for links and for files.

### Learning it step by step

Press **Tutorial** at the top of the window. The app also offers it once, the first time you start it. It uses two short practice songs that come with the app, and has four parts:

1. **Cut a mix**: search, listen, type a time, cut there, name the tracks and save them.
2. **Split a beat**: take the drums out of a song. The stems were made beforehand, so this takes seconds. Your own songs take longer.
3. **Make drum loops**: snap to the hits, hear the loop repeat, and set short fades and the tempo.
4. **Sample pack and queue**: put the loops in a pack, line up another song, and save everything at once.

- You can begin with any part. The first search is a real one. After that it goes on with the practice songs. A pulsing blue border marks what to press next, and the other buttons are locked meanwhile, so nothing can go wrong.
- It runs in a window of its own. Your list, settings and queue stay as they are.
- At the end of the first part you hear the track you cut before you save it.
- **End tutorial**, Esc or closing the window ends it at any point. It asks first.
- What you save is really saved, in a folder *Mixcarver tutorial* where you usually save. Delete it whenever you like. The practice songs are kept in `~/.mixcarver/practice`.

### Searching
Type words instead of a link. Under the box, choose what to find and where:
- **Songs** searches YouTube, SoundCloud, Mixcloud and HearThis.at. Mixcloud and HearThis.at are mostly long mixes and radio shows. Tick the results you want.
- **Playlists** searches YouTube's playlists and the recordings of the Internet Archive, such as concerts and albums. Double-click one to open it.
- The button next to it switches each site on or off, down to a single one. It always lists all five, and greys out those that can't find what you chose. One site gives up to 20 results at a time, and several give up to 10 each. **Show more** adds the next ones to the end of the list, and what you ticked stays ticked. Press it as often as you like, until the sites have no more. If a site doesn't answer, the app says so and shows the others.

SoundCloud only gives out 30 seconds of some songs, which are marked *Preview only*. Some others are copy-protected, which shows when you select them. **Find full song**, next to the song's details, then searches YouTube for the same artist and title. Your words are sent to the sites that are switched on, and to no others. Bandcamp and Audius can't be searched here, but their links work.

### Adding radio stations and other sites

A plugin teaches Mixcarver to read one more site, such as a radio station with past shows. It is a single `.mixplug` file: double-click it, drop it on the window, or press **Plugins** at the top right. Mixcarver lists the sites it wants to reach and asks before adding it. A plugin can't reach any other site, see your files or run programs.

- **Stations**, under the link box, lists the shows of all your stations together, with a box to find one. Opening a show puts its past episodes on the list, and from there they work like any other mix.
- If the station publishes a setlist, its tracks are there to cut at. Some stations only note the minute a song started, so check those cuts in **Listen and cut**. The app points them out.
- Record labels go into the tags of the tracks, and show notes into the comment of the whole file. A station's MP3 is cut without converting it.
- You can install as many as you like, and switch each one on or off. If one station is slow or down, the others carry on.

No plugins come with the app. [PLUGINS.md](PLUGINS.md) explains how to make one.

### Hearing how a song starts
Click the play sign at the end of a song's row to hear its first 30 seconds, and click it again to stop. For a song behind a link, the app first downloads just that part in low quality, usually less than 1 MB. That takes about 5 to 15 seconds, or less if the song's details have already loaded. These pieces are deleted when you close the app, and they are never used for saving.

To see where a song comes from, right-click it and choose **Open source page**. Its page opens in your browser.

### Finding a song in the list
Type in **Find in this list**, above the songs, or press Cmd+F. Only the songs with all your words in them are shown, and tracks inside a mix count too. Nothing is searched online. **Tick** *All* then ticks just what is shown. Ticked songs that are hidden are still saved, and the app says how many there are. Press Esc to see the whole list again.

### Saving many songs later
**Add to queue** keeps the ticked songs with everything you chose: cuts, names, covers, fades, stems, format and folder. It then clears the ticks, so you can go on with the next songs. Press **Queue** and **Start queue** when you're ready.
- Changing a song in the list afterwards doesn't change it in the queue. If you add a song that already waits, the app asks whether to replace it or keep both.
- The queue is kept when the app closes, crashes or the power goes. It goes on with the first song that isn't finished.
- You can add songs while it runs, and stop it after the song it is working on.
- If a site asks for fewer requests or can't be reached, its songs wait and the others go on. After a few tries they stay in the queue for next time.
- The computer doesn't go to sleep by itself while the queue runs. It stops when less than 1 GB is free.
- Stems you made earlier with other settings are never replaced by the queue. Both versions are kept.
- A file that was changed after you added it is skipped, because the cuts may no longer fit.

### Keeping your work
Your files, ticks, edits, cuts and stem choices are saved every few seconds, so they come back after a crash. That includes cuts you are still making in *Listen and cut*, which come back as *Recovered cuts*.

When you close the app, it asks whether to keep your work for next time or clear it. Clearing also deletes the songs that were downloaded for *Listen and cut*. It says how many there are and how much space they take. Your links stay in the list, and your own files and everything you have saved stay on your Mac. *When closing*, at the bottom right, sets one answer for every time. The work is kept in `~/.mixcarver/session`, and only one open window at a time can keep it.

### Cutting mixes
- For links, timestamps are taken from the description or the video's chapters, whichever lists more tracks. For videos over 10 minutes with neither, the top comments are searched.
- For files, they are taken from chapters in the file, a `.cue` sheet, or a `.txt` file with the same name.
- *Paste timestamps* accepts most tracklist layouts, including lists of track lengths that add up to the whole length.
- **Listen and cut**, the coloured button at the top right of *Tracks and stems*, lets you hear a whole song or mix. It is also for cutting mixes without a track list. It plays the mix and shows its sound as a picture. Press **Cut here** (or M) where a new track starts, then drag a cut or use the 0.1 second buttons to fine-tune it, and type the names. A cut you drag close to the play line jumps onto it.
  - **Play** goes on through all the cuts. **Play track** plays only the selected track and stops at the next cut. A click in the picture plays on from there.
  - Drag the play line to hear where you are. This pauses playing. The music keeps its own pitch however slowly or fast you drag, and dragging backwards plays it in reverse. Very fast drags play short stretches of it instead. When you stop moving, the sound stops too, even with the button still down.
  - Zoom the lower picture with the mouse wheel or the Zoom buttons, from 10 minutes down to 2 seconds. It starts at 20 seconds for every song. Drag the grip under it to make it taller.
  - **Type a time**: click the time next to *Play*, type one such as 1:05 or 1:05.25, and press Enter. The line goes there. 1.05 means 1:05 too, for those who use the number pad.
  - **Snap line to hit** (or S) moves the play line to the start of the nearest drum hit, before or after it. If you used a cut last, the button says **Snap cut to hit** and moves that cut instead. See [Loops and sample packs](#loops-and-sample-packs).
  - Tick **Loop** (or L) to repeat the selected track without a gap.
  - Tick *Fade in* or *Fade out* and set how long the selected tracks take to fade, from 1 ms to 60 s. You can type it too, such as `5 ms` or `2 s`. While **Same for every track** is ticked, all tracks share the same fades, also the ones you cut later. Untick it to give every track its own fades back. You hear the fades when you play the mix, and the picture shows them. **Play fade out** plays only that part of a track. With *Same as the file* or *M4A*, tracks with a fade are encoded once more at high quality, because sound that changes can't be copied as it is. The others are still copied without loss.
  - *Speed* plays from half to four times as fast at the same pitch. It doesn't change what is saved.
  - Nothing is streamed: a song from a link is downloaded in full first, and saving uses that same download. It is kept, so it isn't downloaded again the next time, until you choose **Clear** when closing the app. While this window is open, it also uses about 170 MB of disk space for each hour of sound.
- For Mixcloud and HearThis.at, the app also reads the track times on the mix's page. They can be a few seconds off, or miss songs, so check the cuts in *Listen and cut*. A note under the track options says so for these mixes. Parts without a known song are called *Unknown*, and a mix that is mostly unknown isn't cut until you tick *Cut into tracks*.
- A coloured tag next to *Listen and cut* shows when a mix has track times or a tracklist. Click it to see the songs. In the song list, *Tracklist* or *Track times* says the same.
- Some pages list the songs without times. When you open such a mix, its cuts are spaced evenly, as a place to start: move them in *Listen and cut*. Or untick *Cut into tracks* and place them while listening; each new cut is then named after the next song on the list. The app asks before it saves a mix at guessed cuts. If only some songs have a time, the others can be added this way under *using*. Double-click a song there to give its name to the selected track.
- Comments that people left at a moment of the song, on SoundCloud and YouTube, show as purple dots on the upper picture in *Listen and cut*. Point at one to read it, or untick *comments* to hide them. They are only a help and never become cuts. Names aren't shown or kept.
- *More > Load a .cue or text file* reads a cue sheet from your Mac.
- **Set artist…**, under the tracks and in *Listen and cut*, gives many tracks the same artist: all of them, only the selected ones, or only those by one artist. Hold Cmd or Shift to select several. You can also right-click a track.
- Tracks without an artist in the list get the one in the title of the page, such as *Artist - Album*. Without one there, they get the name of the uploader.
- *More > Swap artist and title* fixes lists written as "Title - Artist".
- *Shift cuts* moves every cut by a number of seconds.
- Anything over 10 minutes with two or more timestamps is cut automatically. Shorter ones aren't, because songs often have chapters such as "Chorus". Tick *Cut into tracks* to override this.
- Anything before the first timestamp is saved as `00 - Intro`.

### Loops and sample packs
For making samples, for example for an MPC or another sampler:
1. To use only the drums, or another part, split the song into stems first. With **Add to list when done** ticked, the stems appear under *Links and files* when they are ready.
2. Select the stem and open **Listen and cut**. Put the line near the hit where the loop should start, press **Snap line to hit**, then **Cut here**. Do the same where it should end. If you already have a cut near it, drag the cut to the line and it jumps onto it. Cuts can be as close as 0.05 seconds, so single hits work too.
3. Select the loop, tick **Loop** and press **Play track** to hear whether it runs smoothly. If it clicks, tick *Fade in* and *Fade out*. For anything up to 15 seconds they start at 2 and 5 ms, which stops clicks and keeps the hits sharp.
4. Under **Bars**, choose how many bars it is. The list shows the tempo for each choice, counting 4 beats a bar, and the one that makes sense is usually right. The tempo goes into the file name, such as `Loop 92 BPM 2 bars.wav`, and follows if you move a cut. MP3, FLAC, OGG and OPUS files also get it as a tag.
5. Press **Use these cuts**, untick the pieces you don't want, choose **WAV** as the format, tick **Sample pack** and give the pack a name. Then save.

**Sample pack** puts everything you save into one folder, also from different songs, with short names for a small screen. A sound never replaces a different one with the same name. It is off again each time you open the app.

**Sort into folders** makes folders in the pack for *Drums*, *Bass*, *Vocals* and so on, by the stem each sound comes from. Sounds that aren't from a stem go into *Mixed*. In each one, tracks with bars go into *Loops* and the other cuts into *One-shots*. Sounds that are already in the pack stay where they are.

**Where a sound came from** is kept in two places:
- In the file: a piece cut from a file on your Mac names the song, the times, and the link if there is one.
- In `Sources.txt`, which every sample pack has. Tick **List sources** to get one next to other files and stems too. It lists the song, the part, the link, and the licence if the song's page names one.

These notes help you give credit. They don't give you permission: check the licence, or ask the owner, before you share or sell something made with other people's music.

### Cover art
- **Original cover** is the picture from the song's page, or the one inside the file.
- **Square** cuts the sides off pictures that aren't square. It starts switched on for links and off for files.
- **Artist photo** or **Release cover** finds a picture on [Deezer](https://www.deezer.com) for every song and every track of a mix, and falls back to the original. Files that have a cover keep it. This sends artist names and titles to deezer.com. Pictures are kept in `~/.mixcarver/pictures`.
- **Find art for all songs** searches for everything on the list at once. It can also replace covers the files already have.
- Click a picture to see it large, choose your own image or search again. The up and down keys step through the songs.

### Formats
For links:
- **MP3 320** and **MP3 V0** are converted from the best audio the site offers. YouTube's is roughly 130-160 kbps and other sites are often similar, so 320 doesn't add quality.
- **WAV** is made from the same audio, for samplers. It can't hold a cover.
- **M4A** keeps AAC audio untouched, even when cutting. YouTube, SoundCloud and Mixcloud offer it. Anything else is converted.

For files:
- **Same as the file** copies the audio untouched, even when cutting. WAV, AIFF and FLAC are saved as FLAC, which sounds identical.
- **MP3 320**, **MP3 V0**, **FLAC** and **WAV** (24-bit) convert it. Converting a compressed file to FLAC or WAV doesn't improve it.
- Cuts saved as FLAC or WAV are exact. MP3, M4A, OGG and OPUS that are copied untouched can only be cut between small blocks of sound, so use WAV or FLAC for loops.
- WAV, OGG and OPUS files are saved without cover art.

## Output
- Playlists and albums: `<Save to>/<Playlist>/01 - Artist - Title.mp3`. A complete download also gets an `.m3u8`.
- Single songs from links, and songs picked from a search: `<Save to>/Singles/`
- Files: `<Save to>/Artist - Title.mp3`, with the track number first if the file has one.
- Sample packs: `<Save to>/<Pack>/`, with `Sources.txt`. With *Sort into folders*, in there `Drums/Loops/`, `Drums/One-shots/` and so on.
- Mixes: their own folder, one file per track. *Also keep the uncut mix* adds the whole file with chapters and a `.cue`, and puts the tracks in `Tracks/`.

Running a playlist again only fetches what is new, unless *Skip files already saved* is off. Songs you edited are always saved again.

## Stems
The **+ Stems** button on each song is separate from the tick that saves it, so you can save twenty songs and split three.
- *Select all* under the song list shows every song here at once.
- Select one or more (hold Shift or Cmd, or press *Select all*) and set the type, quality, format and the parts to keep underneath. A change applies to every selected song that has stems on.
- To treat songs differently, select them separately.
- **Add to list when done** adds the finished stems to *Files on this Mac*, so you can cut them or listen to them right away.
- **Add to list when saved** does the same with everything you save. Without it, the app asks each time it has finished, and you can choose there to always do it.
- To split a file on this Mac without saving a copy, untick it and leave its stems on. The stems go next to the original.
- **Measure songs for the planned player app** is off unless you turn it on, by clicking *Runs on*. The app then notes how each song's stems sound while it splits them: rhythm, notes, tone and loudness, but no sound itself. It also lists the files it saves and the links they came from. A player that is planned for later can use this to find songs that share something you like. It adds 2 to 3 seconds and about 150 KB a song. Everything stays on your Mac in `~/.mixcarver/library`; delete that folder to remove it. Splitting into 4 or 6 stems tells the player more than only vocals and instrumental.
- **Runs on** shows whether the graphics part of the Apple chip or the processor does the work. Click it to measure again, or to choose [another engine](#two-stem-engines) or the processor.

Types:
- *Vocals + instrumental* is handy for karaoke and remixes.
- *4 stems* gives vocals, drums, bass and other. *Best* uses a finer model that takes about four times as long.
- *6 stems* adds guitar and piano. The makers say piano does not work well yet.

**Quality** splits each song several times at slightly different offsets and averages the results: High does 3 rounds, Maximum 10. It takes longer and the improvement is subtle, so if a stem sounds wrong, try *4 stems, best* first. If only the processor is used, the app warns you before using Maximum.

If a song already has stems made with a different quality or model, the app asks what to do:
- *Keep both* puts each version in its own folder, such as `Stems\Maximum quality\`. That song then always uses these folders, and you are not asked again.
- *Replace* overwrites the old files.
- *Skip* leaves the existing stems alone.

Stems are saved in a `Stems` folder next to the song. Each file is named after its song: `01 - Artist - Title (Vocals).flac`. An album's stems are all in one folder. Choose *Folder per song* to give each song its own, or *Folder per stem* to sort them into folders such as `Album - Artist (Vocals)` and `Album - Artist (Instrumental)`. Each of those folders also gets a `.cue` file, which plays that stem of every song in order. Changing this moves the stems you already have the next time you save those songs. `stems.txt` there records the settings used. Stems from older versions are renamed then too. Very long files need a lot of memory (about 7 GB for 20 minutes), so the app skips any that won't fit. Cut them into tracks first.

This uses [Demucs](https://github.com/adefossez/demucs), an add-on the app installs into `~/.mixcarver/stems` the first time you ask for stems, with its own private Python. Each model is fetched when first used. If another app has already installed the same add-on in your user folder, Mixcarver uses that copy. To remove it, delete the `stems` folder.

The Demucs code is MIT licensed, but its makers say the licence of the trained models is unclear. Check before using stems commercially.

### Two stem engines
Both run the same Demucs models. Click **Runs on** next to the stem options to choose:
- **Automatic** uses Demucs with PyTorch on the graphics part of the Apple chip, through Metal. If Metal can't be used, the processor does the work.
- **Faster engine for Apple chips, demucs-mlx (experimental)** uses [demucs-mlx](https://github.com/ssmall256/demucs-mlx), a small separate project built on Apple's MLX. In an automatic test on a virtual M1, 4 stems of a 30-second song took 8 seconds instead of 20, and the results differed no more than two runs of the standard engine do. Its makers report a similar gain on an M4 Max. It is about 300 MB more to download. If it fails on a song, the standard engine takes over and the log says so.

To compare them, split the same song with each. The app asks about stems that already exist, so use a copy of the song with another name for the second one.

## Split songs for your phone
[Mixcarver for Android](https://github.com/FossaBu/mixcarver-android), an early version of the app for phones, can send songs to this computer to be split, and gets the stems back. That is much faster than on the phone, and the phone stays cool. There is no ready-made download of it yet; its page says how to build it.

1. Set up stems here first: tick **Split into stems** and press **Install**.
2. Connect the two: use the same Wi-Fi. The phone's hotspot works too. A USB cable with **USB tethering** may not work: many phones use a method for it that macOS doesn't support.
3. Press **Phone…** at the top right, then **Pair a phone**.
4. On the phone, open **Settings** in Mixcarver and tap **Connect** next to *Computer*, under *Stems*.
5. Check that both show the same six digits, and press **Yes, the same** on both.

The first time, macOS may ask whether Mixcarver may find devices on your local network. Allow it, or the phone won't be found. You can change this later in **System Settings > Privacy & Security > Local Network**.

Mixcarver has to be open here for the phone to use it. If it is busy with its own work, the phone waits. **Cancel** stops the phone's song too.

- It is off until you pair a phone. **Phone…** also lets you switch it off or remove a phone.
- **If they don't find each other:** some routers, and most guest and public Wi-Fi networks, keep devices apart. Use the phone's hotspot there. The Mac may then use the phone's mobile data for its internet.
- Songs are encrypted on the way and don't go over the internet. The copies made here are deleted after each song. Paired phones are kept in `~/.mixcarver/phones.json`.

This is new: it has been tested with one phone and a Windows PC, but not with a Mac yet.

## Sponsor messages
Sponsor messages spoken in a mix are part of the audio. Untick them, or cut around them, in the track list.

## Sites
| Site | What works |
|---|---|
| YouTube, YouTube Music | Songs, playlists, albums, mixes and channels |
| SoundCloud | Songs, sets and artist pages. Some songs are previews or locked |
| Bandcamp | Songs and albums, as the stream the page plays |
| Mixcloud | Shows, playlists and user pages |
| Internet Archive | Recordings and concerts, in the best quality offered |
| Audius | Songs. Playlists couldn't be read when last tested |
| HearThis.at | Songs |

- **Other sites** can be tried, and the app says when it hasn't been tested with one. When last tested, in December 2026, Vimeo asked for a sign-in and yt-dlp couldn't read Audiomack.
- **Spotify, Apple Music, Tidal, Deezer, Amazon Music and similar** lock their music with copy protection. The app doesn't unlock it.
- **Previews** are marked and left unticked, so a 30-second clip isn't mistaken for the song.
- Some sites leave song names out of their lists. The app shows a name made from the link, and fills in the real one shortly after, for the first 200 songs.
- Timestamps are read from chapters and descriptions. Only YouTube comments are searched.

## Limits
- The app doesn't sign in, so it can't see lists that belong to your account: Liked Music, private playlists, and lists YouTube Music makes for you, such as My Supermix. Save the songs to a playlist of your own, set it to Unlisted, and use that link.
- A link to a song inside such a list adds just that song. Press *Why?* to see the reason.
- Members-only and age-restricted videos need a sign-in too.
- If a link can't be loaded, select it to see why and what to do.
- Endless mixes load their first 50 songs.

## Build
See [mac/README.md](mac/README.md). GitHub builds and tests every change to this branch on a Mac with an Apple chip.

## How it relates to yt-dlp
Mixcarver is a window around [yt-dlp](https://github.com/yt-dlp/yt-dlp), a widely used open-source project that does all the reading and fetching of online audio. The app adds the song list, tag editing, cutting and stem splitting. It is not affiliated with yt-dlp, and yt-dlp is not included here: the app fetches the official release when you ask it to.

The app and this repository:
- contain and host no music, and link to none
- do not decrypt or remove DRM
- do not ask for an account, password or browser cookies
- do not include or need an ad blocker

It is meant for things you may lawfully save, such as your own uploads, Creative Commons and public domain recordings, and music whose owner allows it.

**Background.** In 2020 GitHub removed youtube-dl, the project yt-dlp grew out of, after a claim that it circumvented copy protection. GitHub later [put it back](https://github.blog/news-insights/policy-news-and-insights/standing-up-for-developers-youtube-dl-is-back/), concluding that the allegations did not establish a violation of the law. The [Electronic Frontier Foundation's letter](https://github.com/github/dmca/blob/master/2020/11/2020-11-16-RIAA-reversal-effletter.pdf) sets out the technical reasons. That was GitHub's decision about that project under US law. It was not a court ruling, it does not cover other countries, and it does not give anyone permission to copy music.

## Rights holders
This project hosts no music, and has no wish to infringe anyone's rights. If something **in this repository** concerns you, please open an issue saying what it is and what you would like changed. Reasonable requests will be dealt with promptly.

## Licence
The app's own code is under the [MIT licence](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the practice songs of the tutorial, which are not under that licence, and for the projects it builds on, above all [yt-dlp](https://github.com/yt-dlp/yt-dlp), [FFmpeg](https://ffmpeg.org) and [Demucs](https://github.com/adefossez/demucs).

"YouTube" and "YouTube Music" are trademarks of Google LLC. Other site names belong to their owners.
