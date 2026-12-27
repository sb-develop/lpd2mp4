# Origin of the code

`src/` and `test/` were written for this project.

`vendor/openlecturnity/` contains 53 files, 47 of them from
[OpenLECTURNITY](https://github.com/openlecturnity/os45), the open source version of
LECTURNITY 4.5 by imc AG, commit `09c63ec8f6dbe9b132d2ed20ce99993c5352c5ac` (22 April 2013),
licensed under the GNU Lesser General Public License, version 3.

Changes made in this project (2026-12-27):

- `VisualComponent.java`: removed an unused import of an internal Java class.
- `ImageVault.java`: uses a plain component instead of a label, so that no screen is needed.
- `Manager`, `FileUtils`, `NativeUtils`, `Archiver`, `ConsistencyChecker` and `SearchEngine`
  were rewritten as small stand-ins. The originals open windows or load Windows libraries.

`src/lpd2mp4/ScreenClip.java` is a Java port of the decoder in
`imc/native/twlc/twlc.cpp`, and `src/lpd2mp4/Aqs.java` follows `AQSInputStream.java` and
`AQSFileReader.java` from the same source.

This project is licensed under the same licence: see `LICENSE.md` (LGPL 3) and `COPYING.GPL`
(GPL 3, which the LGPL refers to).

LECTURNITY is a product name of its owner. This project is not connected with imc AG.
