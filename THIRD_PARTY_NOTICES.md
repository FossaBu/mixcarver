# Third-party software

This is the list for the Mac version.

Mixcarver's own code is under the MIT licence (see `LICENSE`). It relies on the work below, which belongs to its respective authors.

## Included in the app

**Eclipse Temurin 21**, a build of OpenJDK, reduced to the parts the app uses.
- Licence: GNU General Public License v2 with the Classpath Exception. Some parts have their own licences.
- The full licence texts are inside the app, in `Mixcarver.app/Contents/runtime/Contents/Home/legal`.
- Source code: <https://github.com/adoptium/jdk21u>

The app runs on this Java runtime as a separate, replaceable component. The runtime's licence does not change the licence of the app's own code.

**Practice songs of the tutorial** (`res/practice`): short, edited excerpts of a song made with [Suno](https://suno.com) on its free plan, and two of its stems.
- **Not** under the MIT licence. They are here only for the tutorial, and [Suno's terms](https://suno.com/terms) limit their use to personal and non-commercial purposes.
- If you reuse or pass on this project, take them out or put your own in their place.

## Downloaded by the app when you ask for it

None of this is included in the source code or the app. The app fetches the projects' own builds, and FFmpeg from the build server named below, after asking.

| Project | Used for | Licence |
|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | Reading music sites and fetching audio | Unlicense; the Mac program also contains [components under other licences](https://github.com/yt-dlp/yt-dlp/blob/master/THIRD_PARTY_LICENSES.txt), including GPLv3+ |
| [FFmpeg](https://ffmpeg.org), [Martin Riedl's builds](https://ffmpeg.martin-riedl.de) | Converting, cutting and tagging | GPL (this build) |
| [Deno](https://github.com/denoland/deno) | Needed by yt-dlp for YouTube | MIT |
| [uv](https://github.com/astral-sh/uv) | Setting up the stems add-on | MIT or Apache 2.0 |
| [Python](https://www.python.org) | Running the stems add-on | PSF License |
| [PyTorch](https://pytorch.org) | Running the stems models | BSD-style |
| [Demucs](https://github.com/adefossez/demucs) | Splitting songs into stems | MIT |
| [demucs-mlx](https://github.com/ssmall256/demucs-mlx) | The second, experimental stem engine | MIT |
| [MLX](https://github.com/ml-explore/mlx) | Running that engine | MIT |

The **trained Demucs models** are separate from the Demucs code. Their authors say the licence of the models is not clear, because some training data was for research use only. Check before using stems commercially.

If you use Demucs in published work, its authors ask you to cite their papers: see the [Demucs page](https://github.com/adefossez/demucs).

## Online service

**Deezer** (<https://www.deezer.com>): artist photos and release covers, through Deezer's public API, only if you choose a Deezer option. The images belong to their owners, and their use is subject to [Deezer's API terms](https://developers.deezer.com/termsofuse).
