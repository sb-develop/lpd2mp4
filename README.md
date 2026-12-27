# lpd2mp4

Converts LECTURNITY lecture recordings (`.lpd`) to ordinary `.mp4` videos.
[Deutsche Kurzanleitung](#deutsch)

![Invented slide with handwriting and pointer, drawn by lpd2mp4](docs/sample.png)

*An invented slide, drawn by lpd2mp4 from LECTURNITY's own format.*

LECTURNITY was used at many universities, mainly in Germany, to record lectures: slides,
handwriting, mouse pointer and sound. The files only open in the old Windows player.
lpd2mp4 draws the slides itself instead of filming the player, so a 45 minute lecture takes
a few minutes and the picture is sharp at any size.

## Use

With Docker (nothing else to install):

```
docker run --rm -v "$PWD:/data" ghcr.io/sb-develop/lpd2mp4 /data/lecture.lpd
```

To build the image yourself, run `docker build -t lpd2mp4 .` and use `lpd2mp4` as the image name.

Without Docker you need Java 17 or newer (JDK) and `ffmpeg`:

```
sh build.sh
java -jar build/lpd2mp4.jar lecture.lpd
```

The video is written next to the `.lpd`. The `.lpd` itself is never changed. Options:

| Option | Meaning |
| --- | --- |
| `-o <file or folder>` | where to write |
| `--height <pixels>` | picture height, default 1080 |
| `--fps <n>` | pictures per second, default 15 |
| `--crf <n>` | quality, lower is better, default 23 (21 with camera video, 32 with `--archive`) |
| `--archive` | AV1 video and lossless FLAC sound, see below |
| `--keep-volume` | leave the volume as recorded; by default every lecture is brought to -20 LUFS |
| `--overwrite` | replace an existing `.mp4` |

### Smaller files with lossless sound

`--archive` writes AV1 video and FLAC sound into the `.mp4`. The result is smaller and
sharper than the default, but needs a current player (VLC, mpv, a recent browser). The sound
is kept bit for bit. Quiet lectures are only made louder by exact doubling, which cuts at
most 0.02 % of the samples; `--keep-volume` turns that off too.

## What works

- Slides, handwriting, pointer and embedded pictures
- Camera video, shown to the right of the slides
- Embedded screen clips (LSGC codec), shown in the middle of the slide
- Damaged screen clips: the last good picture stays, the rest of the lecture is converted
- Damaged sound: the original player stops there, lpd2mp4 inserts silence and carries on

After each conversion the program compares its slides with the small preview pictures stored
in the `.lpd` and reports how many differ. A few can differ because the previews are tiny
(100 pixels wide); check the video if most of them do.

## Fonts

Slides use the fonts embedded in the recording, then the installed ones. Without Arial, Times
New Roman and Courier New, the Liberation fonts are used, which have the same widths.

Formula fonts matter most: if `cmsy10` is missing, "∈" appears as "2" and "→" as "!". The
container therefore includes `fonts-lyx`; without Docker, install that package or the BaKoMa
TrueType fonts yourself. The program lists every font it could not find, so check that line.

You can mount your own fonts into the container: `-v /path/to/fonts:/usr/share/fonts/extra:ro`.

## Limits

- Only `.lpd` files, not unpacked recordings (`.lrd`).
- Quizzes and other interactive parts are not supported.
- Tested with more than 200 hours of recordings, all converted without an error.
  Recordings from other versions of LECTURNITY may behave differently.

## Tests

`sh test.sh` builds the program and runs the tests. They use generated data, because
real lectures cannot be published. Please do not attach recordings to issues unless you
have the right to share them.

## Deutsch

lpd2mp4 wandelt Vorlesungsaufzeichnungen aus LECTURNITY (`.lpd`) in normale MP4-Videos um,
mit Folien, Handschrift, Mauszeiger, Kamerabild und Ton. Der alte LECTURNITY Player und
Windows sind dafür nicht nötig.

Mit [Docker](https://www.docker.com/) im Ordner mit den Aufzeichnungen (unter Windows in der
PowerShell):

```
docker run --rm -v "${PWD}:/data" ghcr.io/sb-develop/lpd2mp4 /data/vorlesung.lpd
```

Das Video liegt anschließend neben der `.lpd`-Datei, die unverändert bleibt. Mehrere Dateien
können hintereinander angegeben werden. Mit `--archive` vor dem Dateinamen werden die Videos
kleiner und der Ton bleibt verlustfrei; dafür braucht man ein aktuelles Abspielprogramm wie VLC.

Zeigen Formeln Ziffern statt Symbolen, fehlt die Schriftart `cmsy10`. Im Docker-Container ist
sie enthalten. Fehler bitte als Issue melden, gern auf Deutsch, aber ohne fremde
Aufzeichnungen anzuhängen.

## Licence

LGPL 3. The slide code comes from [OpenLECTURNITY](https://github.com/openlecturnity/os45);
see [NOTICE.md](NOTICE.md).
