**This is an experimental version for Macs with an Apple chip (M1 or newer) and macOS 14 or newer.** It has passed automatic tests on GitHub's virtual Macs, but hasn't been tried by a person on a real one yet. For Windows, use the release marked *Latest*.

It does what Mixcarver 2.4.1 for Windows does: save songs and playlists from links, cut long mixes into tracks, and split songs into stems.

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
