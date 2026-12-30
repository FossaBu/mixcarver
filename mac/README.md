# Mixcarver for Mac

The same program as on Windows: one source, with the differences in `src/mixcarver/Os.java`. For Macs with an Apple chip (M1 or newer) and macOS 14 or newer.

Stems run on the graphics part of the Apple chip, through Metal, with the same Demucs models and settings as on Windows. If Metal can't be used, the processor does the work. The app measures the Mac's own speed after setting up.

Click **Runs on** next to the stem options to switch to a second engine, [demucs-mlx](https://github.com/ssmall256/demucs-mlx) (MIT). It runs the same models with Apple's MLX and was about 2.5 times faster in the automatic test, but it is a small project, so it is marked experimental. If it fails on a song, the standard engine takes over.

## Building
On a Mac with JDK 21 or newer:

    bash mac/build.sh    # release/Mixcarver-<version>-mac.dmg
    bash mac/test.sh     # offline checks, then real downloads and a real split

Without a Mac, GitHub can do it: Actions > Mac > Run workflow, or push to a branch called `mac`. The .dmg and pictures of the window are attached to the run. If every test passes, the .dmg is also put in a draft pre-release, which stays invisible to others until it is published by hand.

## First start
The app isn't signed with a paid Apple developer account, so macOS blocks it the first time. Open it once, then go to System Settings > Privacy & Security and press Open Anyway.

## Helper programs
Fetched by the app when needed and checked against their published checksums: yt-dlp, Deno and uv from their own GitHub pages, and FFmpeg (GPL) from [Martin Riedl's build server](https://ffmpeg.martin-riedl.de). An FFmpeg from Homebrew is used if there is one. Everything is kept in `~/.mixcarver`.
