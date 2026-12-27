# AGENTS.md

lpd2mp4 converts LECTURNITY recordings (`.lpd`) to `.mp4`. It draws the slides itself and
sends only changed pictures to `ffmpeg`. See [README.md](README.md) for usage and options.

## Commands

- Build: `sh build.sh` (JDK 17 or newer), result in `build/lpd2mp4.jar`
- Test: `sh test.sh`
- Without a local JDK:
  `docker run --rm -v "$PWD:/src:ro" eclipse-temurin:21-jdk sh -c 'cp -r /src /b && cd /b && sh test.sh'`
- Container: `docker build -t lpd2mp4 .`

There is no build tool and no dependency besides the JDK and `ffmpeg`. Keep it that way.

## Layout

| Path | Content |
| --- | --- |
| `src/lpd2mp4/Main.java` | command line, `ffmpeg` call, volume |
| `src/lpd2mp4/Lecture.java` | finds the parts inside an `.lpd` |
| `src/lpd2mp4/Board.java` | draws slides, handwriting, pointer and clips; font substitution |
| `src/lpd2mp4/Aqs.java` | sound decoder |
| `src/lpd2mp4/ScreenClip.java` | screen clip decoder (LSGC) |
| `src/lpd2mp4/RawVideo.java` | picture stream for `ffmpeg` |
| `src/lpd2mp4/Previews.java` | compares slides with the previews stored in the `.lpd` |
| `test/lpd2mp4/SelfTest.java` | all tests |
| `docs/SamplePicture.java` | draws `docs/sample.png` for the README from an invented slide |
| `vendor/openlecturnity/` | code from OpenLECTURNITY |

## Rules

- **No private data.** Never commit recordings, frames or sound from real lectures, names of
  people, courses or universities, or local paths. This also applies to commit messages.
  Tests use generated data only.
- **Leave `vendor/` alone** where possible. If a change is unavoidable, keep it small and list
  it in `NOTICE.md`. The files are ISO-8859-1; do not re-encode them.
- **Nothing may need a screen.** The program runs headless, also in the container.
- **Never change the `.lpd`.** Write to a `.part` file and rename it when the video is complete.
- **Damaged input must not stop a conversion** if the rest can be read. Keep the timing and
  report what was lost.
- New options and changed defaults also go into the table in `README.md`.
- Comments only for reasons the code cannot show, as `// Why: ...`.

## Before you call a change done

1. `sh test.sh` ends with `all tests passed`.
2. For a decoder change, add a test with generated data and check that it fails without the
   change.
3. For a change to drawing or encoding, convert a recording you are allowed to use, decode the
   whole result (`ffmpeg -v error -i out.mp4 -fps_mode passthrough -enc_time_base demux -f null -`
   must print nothing) and look at a few frames. A clean `ffmpeg` exit does not prove that the file can be decoded.
4. If formulas show digits instead of symbols, the `cmsy10` font is missing, not the decoder
   broken.
