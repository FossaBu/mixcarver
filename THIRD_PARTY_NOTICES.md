# Third-party software

Mixcarver's own code is under the MIT licence (see `LICENSE`). It relies on the work below, which belongs to its respective authors.

## Included in the installer

**JetBrains Runtime 21.0.10** (build 21.0.10+-14961533-b1163.108), a build of OpenJDK, unmodified.
- Licence: GNU General Public License v2 with the Classpath Exception. Some parts have their own licences, including the NVDA controller client (LGPL 2.1).
- The full licence texts are installed with the app, in `runtime\legal`.
- Source code: <https://github.com/JetBrains/JetBrainsRuntime>

The app runs on this Java runtime as a separate, replaceable component. The runtime's licence does not change the licence of the app's own code.

## Downloaded by the app when you ask for it

None of this is included in the source code or the installer. The app fetches official builds after asking.

| Project | Used for | Licence |
|---|---|---|
| [FFmpeg](https://ffmpeg.org), [BtbN builds](https://github.com/BtbN/FFmpeg-Builds) | Reading, converting, cutting and tagging | LGPL (this build) |
| [uv](https://github.com/astral-sh/uv) | Setting up the stems add-on | MIT or Apache 2.0 |
| [Python](https://www.python.org) | Running the stems add-on | PSF License |
| [PyTorch](https://pytorch.org) | Running the stems models | BSD-style; the NVIDIA version also contains NVIDIA libraries under NVIDIA's terms |
| [Demucs](https://github.com/adefossez/demucs) | Splitting songs into stems | MIT |

The **trained Demucs models** are separate from the Demucs code. Their authors say the licence of the models is not clear, because some training data was for research use only. Check before using stems commercially.

If you use Demucs in published work, its authors ask you to cite their papers: see the [Demucs page](https://github.com/adefossez/demucs).

## Online service, only if you choose it

**Deezer** (<https://www.deezer.com>): artist photos and release covers, through Deezer's public API. The images belong to their owners, and their use is subject to [Deezer's API terms](https://developers.deezer.com/termsofuse).
