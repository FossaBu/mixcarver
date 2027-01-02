**This is an experimental version for Macs with an Apple chip (M1 or newer) and macOS 14 or newer.** It has passed automatic tests on GitHub's virtual Macs, but hasn't been tried by a person on a real one yet. For Windows, use the release marked *Latest*.

It does what Mixcarver 2.8.0 for Windows does: save songs and playlists from links, cut long mixes into tracks, and split songs into stems.

### New since 2.7.0 beta 1

**Plugins and stations**
- A plugin adds a radio station or another site with a single file. Double-click a `.mixplug` file, drop it on the window, or press **Plugins** at the top right. Mixcarver lists the sites it wants to reach and asks before adding it. A plugin can't reach other sites, see your files or run programs
- **Stations**, under the link box, lists the shows of all your stations together. Open one to get its past episodes
- If the station publishes a setlist, the episode can be cut at it. Record labels go into the tags
- Install as many as you like. If one station is slow or down, the others carry on
- No plugins come with the app. [Making a plugin](https://github.com/FossaBu/mixcarver/blob/main/PLUGINS.md) explains how to write one

**Find full song**
- Some SoundCloud songs are only a 30-second preview, or locked. **Find full song** searches for the same artist and title on another site. It is next to the song's details, and in the right-click menu

**Cutting mixes**
- Mixcloud mixes are now cut at the track times on their page by default, with a note to check them. If most of the songs are unknown, **Cut into tracks** stays off
- HearThis.at track times are read too
- If a page lists the songs without times, the mix starts with evenly spaced cuts for you to move. The app asks before it saves a mix at guessed cuts

**Fixed**
- The tutorial could get stuck at *Save and split* if you double-clicked **Add to list when done** in the step before
- Times typed with dots only, such as `1.05.25`, work in *Listen and cut*
- Titles with a dash inside brackets are no longer split in the wrong place

### New since 2.6.0 beta 1

**A tutorial you learn by doing**
- Press **Tutorial** at the top. It has a checklist and a blue border around what to press next, and it takes you through cutting a mix, splitting a beat, making drum loops, and filling a sample pack from the queue
- It uses practice songs that come with the app, in a window of its own, so your list, settings and queue stay as they are
- Start with any part, and end it whenever you like

**Help where you need it**
- Point at a button to read what it does
- The blue **i** next to *Sort into folders* explains sample packs, with an example of the folders
- A short tip shows now and then. **Stop showing tips** turns them off, and a tick box in the *Tutorial* menu turns them on again

**Go on with what you saved**
- When the app has finished saving, it offers to add the new files to your list, so you can cut or split them again
- **Add to list when saved** does it every time

**Listen and cut**
- Type a time to move the play line there. `1:20` and `1.20` both work
- Times are easier to read

**Mixcloud mixes**
- The app now explains in yellow why **Cut into tracks** is off for them: the times on those pages can be a few seconds off or miss songs

**Fixed**
- Loops saved from the queue have their tempo and bars in the file name again

### New since 2.5.0 beta 2

**Cut loops and hits**
- **Snap line to hit** in *Listen and cut* moves the play line to the start of the nearest drum hit, ready for **Cut here**. It can move a cut you already made too
- Drag a cut close to the play line and it jumps onto it. Dragging a cut no longer moves the play line
- **Loop** repeats the selected track without a gap
- Cuts can be as close as 0.05 seconds, so you can cut single hits
- Choose how many **Bars** a loop is, and its tempo goes into the file name, such as `Loop 92 BPM 2 bars.wav`

**Sample packs**
- Tick **Sample pack** to collect sounds from many songs in one folder, with short names
- **Sort into folders** sorts them by drums, bass, vocals and so on, with loops and single hits apart
- **WAV** (24-bit) is a new format, and cuts saved as WAV or FLAC are exact

**Know where each sound came from**
- A piece you cut from a file names its song, times and link in its tags
- Every sample pack gets a `Sources.txt` with the same, and the licence if the song's page names one. Tick **List sources** to get one for other files and stems too

**Fades**
- Fades can be as short as 1 ms, which stops clicks in loops
- **Same for every track** now really is a switch: untick it, and every track gets its own fades back

**Artist names**
- **Set artist…** gives all tracks, or only the selected ones, the same artist. It is under the tracks and in *Listen and cut*
- Tracks without an artist now start with the one in the page's title instead of the uploader's name

**Smaller changes**
- Point at a comment's dot in *Listen and cut* and its text shows at once
- **Add to list when done** puts finished stems in your list, so you can go on with them right away
- Tracks cut from OGG and OPUS files are checked after cutting, because the newest ffmpeg can cut them wrongly. In beta 2, tracks after the first could come out wrong or silent

### New since 2.5.0 beta 1

- Buttons have icons, and the less used ones are plainer, so the window is easier to read
- The tick buttons above the songs are now **All**, **None** and **Selected**. *Selected* adds the songs you selected and leaves the other ticks alone
- **Same for every track** in *Listen and cut* is a tick box: while it is on, all tracks share the same fades
- Splitting into stems starts with **Vocals + instrumental**. If you pick another kind, the app remembers it
- The button to choose which sites to search no longer cuts off long names

### New since 2.4.1 beta 1

**Search and listen**
- Type words instead of a link to find songs on YouTube, SoundCloud, Mixcloud and HearThis.at
- Choose **Playlists** to find YouTube playlists, and concerts and albums on the Internet Archive. **Show more** gets the next results
- Switch each site on or off. Your words only go to the sites that are on
- Click the play sign next to a song to hear its first 30 seconds before you save it

**Queue**
- **Add to queue** keeps the ticked songs with everything you chose, so you can prepare as many as you like and start them all at once, for example overnight
- The queue is kept when the app closes or the power goes, and goes on where it was

**Find songs in the list**
- Type in **Find in this list** above the songs, or press Cmd+F, to see only those with your words in them

**Tracklists**
- A coloured tag shows when a mix has track times or a tracklist
- *Listen and cut* shows comments that people left at a moment of the song as dots on the upper picture. They never become cuts
- Track times on a Mixcloud page are offered as cuts for you to check
- Tracklists without times are shown too, and name the cuts you make

**Split songs for an Android phone**
- Mixcarver for Android can send songs to this Mac to be split, over Wi-Fi, and gets the stems back. Pair it with the new **Phone…** button. macOS may ask to allow the local network the first time
- The phone app is an early version without a ready-made download yet: see [its page](https://github.com/FossaBu/mixcarver-android)

**For later**
- Under **Runs on** you can let the app measure your songs while it makes stems, for a player app that is planned. It is off until you switch it on, and nothing leaves your Mac

**Smaller changes**
- The **Listen and cut** button is easier to spot, and opens every song zoomed to 20 seconds
- Right-click a song and choose **Open source page** to see its page in your browser

**Most useful to try on a real Mac:** cutting and looping in *Listen and cut* and how it sounds, the queue, both stem engines, and pairing an Android phone if you have one.

**Stems on Apple chips**
- Stems run on the graphics part of the chip, through Metal
- A second engine, demucs-mlx, can be chosen under **Runs on**. It was about 2.5 times faster in the automatic test, but it is a small, experimental project

**Install**
1. Download the `.dmg` below, open it and drag Mixcarver into Applications
2. Open Mixcarver. macOS blocks it, because the app isn't signed with a paid Apple developer account. Close that message
3. Go to **System Settings > Privacy & Security**, scroll down and press **Open Anyway**
4. In Mixcarver, press **Download engine** at the top right

Stems are optional: about 300 MB plus the models, and about 300 MB more for the second engine. 16 GB of memory or more is recommended.

The [README of the Mac version](https://github.com/FossaBu/mixcarver/tree/mac#readme) has the details, and says [what to include when reporting a problem](https://github.com/FossaBu/mixcarver/tree/mac#reporting-problems).

Unofficial: not made or supported by YouTube or any other site it can read. Only download music you have the right to keep.
