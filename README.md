<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/logo-dark.png">
    <img src="docs/logo-light.png" alt="Mixcarver: A desktop app for cutting mixes and splitting stems" width="560">
  </picture>
</h1>

**A graphical front end for FFmpeg and Demucs, with mix cutting, tagging and cover art built in.**

Windows app that cuts long mixes into separate tagged tracks, and splits songs into stems (vocals, drums, bass and more).

## What it does
![The three steps: add your files, paste the track list, save](docs/overview.png)

### Cut a long mix into tracks
Paste a track list, load a `.cue` file, or use the chapters already in the file.

![A long mix cut into six tracks at their start times](docs/cut.png)

### Split songs into stems
Get the vocals, drums, bass and the rest as separate files, and keep only the ones you want.

![The stem options, and one song split into vocals, drums, bass and other](docs/stems.png)

### Give each track its own cover
Use your own picture, search Deezer, or keep the original.

![Clicking a track's cover opens it large, with buttons to change it](docs/covers.png)

<sub>Music and covers shown: songs from *Ashes* and *The Shade From Our Trees* by [Josh Woodward](https://www.joshwoodward.com/), licensed under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). For these pictures, six of the songs were joined into one mix and "Let It In" was split into stems. Josh Woodward isn't connected with this app.</sub>

## Requirements

> **Windows 10 or 11, 64-bit. No graphics card is needed to cut and tag files.**
>
> **Stems are optional, and need more:**
> - **Extra download: 2 to 3 GB with an NVIDIA card, about 300 MB without**
> - **Free disk space: about 5 GB with an NVIDIA card, about 1 GB without**
> - **Memory: 8 GB or more recommended**
> - **NVIDIA graphics card: optional.** 2 GB of memory or more, GTX 900 series or newer, with an up-to-date driver. AMD and Intel cards are not used.

How long a 4-minute song takes to split:

| | 4 stems, normal | High | Best | Maximum |
|---|---|---|---|---|
| NVIDIA RTX 3090 | 9 seconds | 20 seconds | 30 seconds | 1 min 10 s |
| No graphics card, 16-core Ryzen 9 5950X desktop | 44 seconds | 2 min 20 s | 3 minutes | 10 minutes |
| No graphics card, 8-core Ryzen AI 7 350 laptop | 1 min 10 s | 4 minutes | 5 minutes | 18 minutes |

The normal times were measured. The others are worked out from 1-minute tests. An older laptop will take longer. Once stems are set up, the app measures your own computer and shows a rough time next to the stem options. Click **Runs on** to see more or to measure again.

Older NVIDIA cards get a PyTorch version that still supports them, but only an RTX 3090 has been tested. If the card can't do it, the app carries on with the processor.

## Install
Download the latest `Mixcarver-Setup` from this page's **Releases** and run it. Java is included.
The installer isn't code-signed, so Windows SmartScreen may warn you about it.

The first time you add files, the app offers to get `ffmpeg` (about 180 MB). You can also press **Get ffmpeg** at the top right. The app looks for `ffmpeg` in `%USERPROFILE%\.mixcarver\tools`, then in a `tools` folder next to the app, then on the `PATH`. Downloads come from GitHub and are checked against their published SHA-256.

## Use
1. **Files**: add audio files or whole folders, or drop files, folders and `.cue` sheets anywhere on the window. It reads MP3, M4A, AAC, FLAC, WAV, AIFF, OGG and OPUS.
2. **Songs and stems**: select a file to see its songs: every track of a mix, or the file itself. Double-click an artist, title or start time to change it, and click a picture to see it large.
3. Press **+ Stems** on any song you want split.
4. Choose the format and press **Save**. Your original files are never changed.

**Dark theme** at the top right switches between a light and a dark look. The installer asks which one to start with.

![The app in its light and dark theme](docs/theme.png)

### Cutting mixes
Timestamps are taken from chapters in the file, a `.cue` sheet, or a `.txt` file with the same name.
- *Paste timestamps* accepts most tracklist layouts, including lists of track lengths that add up to the whole file.
- *Load .cue* reads a cue sheet or text file from anywhere.
- *Swap artist/title* fixes lists written as "Title - Artist".
- *Shift cuts* moves every cut by a number of seconds.
- Files over 10 minutes with two or more timestamps are cut automatically. Tick *Cut into tracks* to override this.
- Anything before the first timestamp is saved as `00 - Intro`.

### Cover art
- **The file's own cover** is the default. Nothing is looked up.
- **Artist photo** or **Release cover** finds a picture on [Deezer](https://www.deezer.com) for every track of a mix, and for files that have no cover. This sends artist names and titles to deezer.com. Pictures are kept in `%USERPROFILE%\.mixcarver\pictures`.
- **Find art for all songs** searches for every song in every file on the list at once. It can also replace covers the files already have.
- Click a picture to see it large, choose your own image or search again. The up and down keys step through the songs.

### Formats
- **Same as the file** copies the audio untouched, even when cutting. WAV, AIFF and FLAC are saved as FLAC, which sounds identical.
- **MP3 320**, **MP3 V0** and **FLAC** convert it. Converting a compressed file to FLAC doesn't improve it.
- OGG and OPUS files are saved without cover art.

## Stems
The **+ Stems** button on each song is separate from the tick that saves it, so you can save twenty tracks and split three.
- *Select all* under the file list shows every file here at once.
- Select one or more songs (hold Shift or Ctrl, or press *Select all*) and set the type, quality, format and the parts to keep underneath. A change applies to every selected song that has stems on.
- To treat songs differently, select them separately.
- To split a file without saving a copy, untick the file and leave its stems on. The stems go next to the original.
- **Runs on** shows whether your graphics card or the processor does the work. Click it to check again after changing hardware, or to choose the processor.

Types:
- *Vocals + instrumental* is handy for karaoke and remixes.
- *4 stems* gives vocals, drums, bass and other. *Best* uses a finer model that takes about four times as long.
- *6 stems* adds guitar and piano. The makers say piano does not work well yet.

**Quality** splits each song several times at slightly different offsets and averages the results: High does 3 rounds, Maximum 10. It takes longer and the improvement is subtle, so if a stem sounds wrong, try *4 stems, best* first. Without an NVIDIA card, the app warns you before using Maximum.

If a song already has stems made with a different quality or model, the app asks what to do:
- *Keep both* puts each version in its own folder, such as `Stems\Maximum quality\`. That song then always uses these folders, and you are not asked again.
- *Replace* overwrites the old files.
- *Skip* leaves the existing stems alone.

Very long files need a lot of memory (about 7 GB for 20 minutes), so the app skips any that won't fit. Cut them into tracks first.

This uses [Demucs](https://github.com/adefossez/demucs), an add-on the app installs into `%USERPROFILE%\.mixcarver\stems` the first time you ask for stems, with its own private Python. Each model is fetched when first used. If another app has already installed the same add-on in your user folder, Mixcarver uses that copy. To remove it, delete the `stems` folder.

The Demucs code is MIT licensed, but its makers say the licence of the trained models is unclear. Check before using stems commercially.

## Output
- Songs: `<Save to>\Artist - Title.mp3`, with the track number first if the file has one.
- Mixes: a folder of their own, one file per track, with an `.m3u8` playlist. *Also save the uncut mix* adds the whole file with chapters and a `.cue`, and puts the tracks in `Tracks\`.
- Stems: a `Stems` folder next to the song. Each file is named after its song: `01 - Artist - Title (Vocals).flac`. An album's stems are all in one folder. Choose *Folder per song* to give each song its own, or *Folder per stem* to sort them into folders such as `Album - Artist (Vocals)` and `Album - Artist (Instrumental)`. Changing this moves the stems you already have the next time you save those songs. `stems.txt` there records the settings used. Stems from older versions are renamed then too.

*Skip files already saved* leaves finished files and stems alone, except for songs you have edited since.

## Build
- `build.bat` compiles with the Android Studio JDK (or `%JAVA_HOME%`) into `dist\`.
- `build-installer.bat` also makes `release\Mixcarver-Setup-<version>.exe` with Inno Setup 6.
- `test.bat` runs the offline checks. `WindowTest` and `StemInstall` in `tests\` split real songs, and `StemInstall` downloads the add-on.

## Your responsibility
Only use recordings you own, that are free to use, or that you have permission to use. Mixcarver doesn't download music or remove copy protection, and this repository contains no music.

If something **in this repository** concerns you, please open an issue saying what it is and what you would like changed.

## Licence
The app's own code is under the [MIT licence](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the projects it builds on, above all [FFmpeg](https://ffmpeg.org) and [Demucs](https://github.com/adefossez/demucs).
