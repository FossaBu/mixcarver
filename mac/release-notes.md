**This is an experimental version for Macs with an Apple chip (M1 or newer) and macOS 14 or newer.** It has passed automatic tests on GitHub's virtual Macs, but hasn't been tried by a person on a real one yet. For Windows, use the release marked *Latest*.

It does what Mixcarver 2.5.0 for Windows does: save songs and playlists from links, cut long mixes into tracks, and split songs into stems.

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

**Most useful to try on a real Mac:** the queue, the sound in *Listen and cut*, both stem engines, and pairing an Android phone if you have one.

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
