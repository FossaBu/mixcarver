# Making a plugin

A plugin teaches Mixcarver to read one more site, such as a radio station with past shows. It is a single text file ending in `.mixplug`, with a few lines about itself and some JavaScript. It only says what is where. Mixcarver does the downloading, cutting, tagging, covers, stems and the queue.

To add one, double-click it, drop it on the main window, or press **Plugins** at the top right. Mixcarver shows which sites it wants to reach and asks before adding it. Any number can be installed. Each call of each plugin runs by itself, so a slow or broken one doesn't hold up the others.

## A complete example

```js
/* mixplug
{
  "id": "harbour",
  "name": "Harbour FM",
  "version": "1.0",
  "app": 1,
  "by": "Your name",
  "about": "All shows of Harbour FM with their setlists.",
  "sites": ["harbour.example", "harbour-cdn.example"],
  "opens": ["harbour.example/shows"]
}
*/

async function shows() {
  const page = await get("https://harbour.example/shows.json");
  return page.json().map(s => ({ name: s.name, link: "https://harbour.example/shows/" + s.id, about: s.genre }));
}

async function list(link) {
  const show = (await get(link + "/episodes.json")).json();
  return {
    title: show.name,
    episodes: show.episodes.map(e => ({ title: show.name + " " + e.date, link: link + "/" + e.date, date: e.date, duration: e.seconds })),
  };
}

async function episode(link) {
  const e = (await get(link + "/details.json")).json();
  return {
    audio: e.mp3,
    notes: plain(e.html),
    times: "minute",
    setlist: e.songs.map(s => ({ at: s.second, artist: s.artist, title: s.title, label: s.label })),
  };
}
```

Two working plugins for invented stations are in [tests/plugins](tests/plugins).

## The lines at the top

| | |
| --- | --- |
| `id` | Small letters, digits and hyphens. A file with the same id replaces the one that is installed, so keep it the same in new versions and different from other plugins. |
| `name` | The name of the station, as shown in the app. |
| `sites` | Every site the plugin needs, including the ones that hold the sound and the pictures. `harbour.example` covers `www.harbour.example` too. If a new version names more sites, the user is asked again. |
| `opens` | Which pasted links belong to this plugin, as the beginning of an address. Without it, all links of the first site do. If two plugins fit, the more exact one gets the link. Sites that Mixcarver reads itself can't be taken over. |
| `version`, `by`, `about` | Shown to the user. Optional. |
| `app` | `1`, the version of what is described here. |

## The functions

**`shows()`** returns the shows for the **Stations** window: a list of `{ name, link, about }`. Leave it out if the site has no such list. The answer is kept for a week. If reading it takes long, call `soon(list)` with what there is so far.

**`list(link)`** is called for a link from `shows()` or one the user pasted. It returns `{ title, episodes, wanted, note, show }`:

- `episodes`: a list of `{ title, link, date, duration, artist, show, picture }`. Only `link` is required. Give each its own title, because it becomes the name of the file and folder; the date in it is usually enough. `date` is `2026-10-14` and `duration` is in seconds.
- `wanted`: the link of the episode the user asked for, if the pasted link was of one episode. That one gets ticked.
- `note`: a sentence for the user, such as why an episode is missing.
- `show`: `true` if this is a show that happens to have one episode, so that it isn't treated as a single.

**`episode(link)`** is called when an episode is selected, and again for the download if that is more than five minutes later. It returns any of the above, and:

- `audio`: the address of the sound, either a file or a stream in pieces (`.m3u8`). Leave it out if the episode can't be listened to.
- `setlist`: a list of `{ at, artist, title, label }`. `at` is in seconds. Leave it out for songs without a time; the app then spaces their cuts evenly and marks them as guesses.
- `times`: `"minute"` if the times aren't exact. The app cuts at them, and tells the user to check the cuts.
- `notes`: plain text. It goes into the comment of the whole file.

An `Error` you throw is shown to the user, so word it for them.

## What a plugin can use

Plain JavaScript, and these:

| | |
| --- | --- |
| `await get(url, options)` | Loads a page of one of the sites. Gives `{ status, url, headers, text, json() }`. Options: `method` (`GET`, `HEAD`, `POST`), `headers`, `form` (an object that is sent as a form), `body`, and `any: true` to get the answer even if it is an error such as 404. |
| `plain(html)` | HTML as plain text. |
| `await today("Australia/Perth")` | The date there, as `2026-10-14`. |
| `day("2026-10-14", -7)` | Another date, counted in days. |
| `await wait(1000)` | Waits that many milliseconds. |
| `soon(list)` | Shows a list of shows that isn't complete yet. |
| `log("…")` | Writes to the app's log, which **Show log** opens. |

There is no `fetch`, `import`, `eval`, `setTimeout`, `URL`, `Intl` or page to work on, and no files, programs, cookies or network. Only `https` addresses of the named sites can be loaded, also when a site sends the app on to another address.

Nothing is kept between two calls. A call ends after 45 seconds without an answer from a site, after four minutes, or after 400 pages.

## Be easy on the station

Many sites turn away whoever asks for dozens of pages at once. Look for one page that has all the names rather than opening each show, and put a `wait` between large pages. If a site answers that there were too many requests, Mixcarver leaves it alone for at least a minute and tells the user.
