# X-T5 in-camera RAW calibration

## Current conversion path

`RawDevelopmentSession.kt` checks the PTP capabilities and uploads the RAF as
a Fujifilm RAW object. It reads property `0xD185` for the loaded RAF on each
render. `RawDevelopmentProfile.kt` dispatches on the normalized model name
and patches a copy of the native profile using the shared field encoders.
Unknown profiles raise a calibration error that carries the captured bytes
for the Lab's existing profile export.

A successful patch is written to `0xD185`. The session then sets the
model-specific `0xD183` trigger, waits for a new object, downloads the
thumbnail or JPEG, and cleans up the conversion object. The trigger is
model-gated independently of the adapter. X-T5 support is limited to the
profile layout and settings established below.

## Captured X-T5 profile

The supplied capture from `DSCF0281.RAF` has 625 bytes. Its first two bytes
are `1d 00` (29 in little-endian), followed by the length byte `08` and
UTF-16LE identifier `FF179502`. Interpreting the tail using the app's
29-word convention gives a start at `0x1fd`. The first nonzero word begins at
`0x201`. The X-T50 fixture has the same size and count, with identifier
`FF189504`.

| Existing adapter candidate | Word | Offset | X-T5 capture |
| --- | ---: | --- | ---: |
| Exposure compensation | 4 | `0x20d` | 2 |
| Dynamic range | 6 | `0x215` | 100 |
| Film simulation | 8 | `0x21d` | 1 |
| Grain | 9 | `0x221` | 1 |
| Color Chrome | 10 | `0x225` | 1 |
| White balance / red / blue / Kelvin | 12–15 | `0x22d`–`0x239` | 0 / 0 / 0 / 0 |
| Highlight / shadow / color / sharpness | 16–19 | `0x23d`–`0x249` | 0 / 0 / 0 / 0 |
| High ISO noise reduction | 20 | `0x24d` | 8192 |
| Color Chrome FX Blue | 25 | `0x261` | 1 |
| Clarity | 27 | `0x269` | 0 |

These were candidate offsets from the first export. The Vision3 captures
below place X-T5 Push/Pull at `0x211`. The word at `0x20d` stayed at 2,
consistent with the fixed JPEG quality and the role documented by libfuji.

## Reference source review

- FilmKit's native patcher documents offsets and encodings for X100VI.
  It supplies candidates for controlled probes.
  [FilmKit native patcher](https://github.com/eggricesoy/filmkit/blob/9e3bbcf858b1f9dc522e90adf7e385554f5969e2/src/profile/d185.ts)
- The archived Fujifilm Profile Parser and its successor libfuji parse from
  `0x201`; their early field names differ from FilmKit's layout. libfuji
  includes X-T5 blobs of 601 and 629 bytes carrying `FF129504`, with some
  nonzero fields at the same absolute offsets as the supplied capture. Its
  X-T5 FP2 files document settings in XML without a paired 625-byte capture
  for the supplied identifier.
  [Archived parser](https://github.com/petabyt/fp/blob/562df0d2de4ced7e3f0be587ed7d880a6dc14e3b/src/d185.c)
  [Current parser](https://github.com/petabyt/libfuji/blob/59034fb7aa26a7a62f9c20e2f5f9442454753c1f/fp/src/d185.c)
  [Binary examples](https://github.com/petabyt/libfuji/tree/59034fb7aa26a7a62f9c20e2f5f9442454753c1f/fp/d185)
- libgphoto2 has X-T5 configuration probes for camera properties such as
  `0xD02E`. Those probes do not establish offsets inside the RAW profile.
  [libgphoto2 camera configuration](https://github.com/gphoto/libgphoto2/blob/6d5c61ef7687b74fe792e4aeae7fc40f2ad42d88/camlibs/ptp2/config.c)

## Controlled captures

Two Provia conversions and one Velvia conversion were captured in X RAW
Studio. The two Provia writes are byte-identical. Velvia changes only the
little-endian word at `0x21d`, from 1 to 2.

All three `0xD185` writes are 629 bytes. Their matching 625-byte reads after
conversion equal the first 625 bytes of the write, and each write ends in
four zero bytes. The identifier length in the X RAW Studio writes and
reads is 9, including the UTF-16 NUL. The original Lab read uses length 8
and already has zeros at the terminator positions. The adapter accepts both
captured read forms for `FF179502`, sets the write length byte to 9, and
appends the zero word. The tests compare complete writes to captured payloads.

The camera accepted `0xD185` and the subsequent `0xD183` write of `01 00`
with PTP response `0x2001` in all three runs. X RAW Studio then fetched a new
object with a JPEG signature. The app uses trigger 1 for X-T5. Provia and
Velvia were subsequently verified in the Android Lab on the physical body.

### Kodak Vision3 250D v2 series

The capture used `DSCF0268.RAF`, X-T5 firmware 4.32, and X RAW Studio 1.28.0.
The RAF limited development to DR100, so the DR200 probe was omitted and
the full-recipe reference used DR100. All 16 completed JPEG conversions
wrote a 629-byte profile and trigger 1. Each SetDevicePropValue completed
with response `0x2001`. The recorded variants each changed one 32-bit word.
An earlier preview switching from as-shot to an explicit white balance
changed both the WB selector and the WB mode word.

| Setting | Offset | Observed encoding |
| --- | --- | --- |
| Push/Pull | `0x211` | 0 EV → 0, +2/3 EV → 667 |
| Film simulation | `0x21d` | Provia 1, Velvia 2, Nostalgic Neg. 19 |
| Grain | `0x221` | Off 1, Strong/Small 3, Weak/Large 4, Strong/Large 5 |
| Color Chrome | `0x225` | Off 1, Strong 3 |
| White balance selector | `0x229` | As shot 1, explicit white balance 2 |
| White balance mode | `0x22d` | Fluorescent 1 `0x8001`, Daylight `0x0004` |
| WB red, blue | `0x231`, `0x235` | Signed shift, including red −5 and blue +3 |
| Highlights, shadows | `0x23d`, `0x241` | Signed tenths, including −1.5 → −15 |
| Color, sharpness | `0x245`, `0x249` | Signed tenths |
| High ISO NR | `0x24d` | −4 → `0x8000`, 0 → `0x2000` |
| Color Chrome FX Blue | `0x261` | Off 1, Strong 3 |
| Clarity | `0x269` | Signed tenths |

The fixture `x-t5-vision3-d185-read.b64` contains the 625-byte read from
frame 244. `x-t5-vision3-d185-writes.b64` stores one Base64 payload per line
in conversion order (run 01, 02, 04–17). The tests reproduce all 16 writes
from the same native read and the reported settings, including untouched
JPEG-quality and DR words. The full USB capture stays outside the repository.

### DR200 follow-up

The Windows follow-up used `DSCF0311.RAF` at ISO 6400 with DR200 set at
capture. X RAW Studio converted it with DR100, DR200, then DR100. All
three conversions wrote a 629-byte profile and accepted trigger 1. The
DR100 profiles were identical. The only difference for DR200 was the
word at `0x215` (100 to 200, little-endian). The `-dr-read` and `-dr`
fixtures contain the native read and three conversion profiles.
DR400 was unavailable for this DR200 RAF.

### DR400 follow-up

The capture used `DSCF0318.RAF` at ISO 1600 and fixed DR400, X-T5
firmware 4.32, and X RAW Studio 1.28.0. With D-Range Priority off,
X RAW Studio exported Provia JPEGs at DR100, DR200, DR400, then DR100.
The four 629-byte writes and trigger 1 received response `0x2001`.
The DR100 writes are identical. The only changes are in the 32-bit
little-endian field at `0x215`, which contains 100, 200, or 400.
The recorded 625-byte reads after each export match the corresponding
write without its final zero word. The `x-t5-d185-dr400-*` fixtures
contain the DR400 read and the four writes in order.

The Lab offers DR100, DR200 and DR400 up to the original capture DR. It reads
`DevelopmentDynamicRange` (Fujifilm MakerNote `0x1403`) from the JPEG
embedded in the RAF, including captures made with DR Auto. The ISO limits
in the X-T5 manual apply to shooting. In the X RAW Studio comparison,
`DSCF0268.RAF` was limited to DR100 at ISO 400 and `DSCF0311.RAF` was
limited to DR200 at ISO 6400.

The menu and camera render both use this limit. An explicit recipe
request above the limit is reduced for that RAF and the Lab indicates
the adjustment. The recipe retains its original value for other RAFs.
If the capture DR cannot be read, the app offers explicit DR100 and
Auto (preserve the native profile word). D-Range Priority captures still need hardware verification.

### Film simulation follow-up

The rest calibration capture used `DSCF0318.RAF` with DR100 selected in
X RAW Studio. The two Provia writes were identical. Astia (3), Classic
Chrome (11), Reala Ace (20), and Acros (12) changed only the film word
at `0x21d`. The `x-t5-d185-film-*` fixtures contain the Provia read and
all six writes. A separate Acros export with WC +6 and MG −6 changed
two words. Individual axis probes are still needed to assign the words
to their controls and verify the encoding.

Other film and white balance modes, Kelvin, Weak/Small
grain, weak Color Chrome values, and other High ISO NR values still need
evidence. The adapter preserves the camera's corresponding values.
Test the expanded adapter on Android with the DR200 reference and the same
RAF, and compare the saved JPEG with the Windows DR200 conversion. Repeat
with `DSCF0318.RAF` and the Windows DR400 reference.

## Capturing further calibration data

1. In Fujifilm X RAW Studio, connect the X-T5 in USB RAW CONV. / BACKUP RESTORE
   mode. Use the same RAF and firmware throughout. Capture the USB session
   locally and record the RAW Studio and firmware versions.
2. Render an as-shot baseline twice, then change only film simulation
   (for example Provia to Velvia) and render again. Extract the host-to-camera
   PTP SetDevicePropValue (`0x1016`) data payload for `0xD185` each time,
   without the PTP container header. Record the preceding GetDevicePropValue
   (`0x1015`) payload separately if available, plus the `0xD183` trigger
   value and output dimensions. The Lab's Share profile exports the camera
   read payload; reads after staging can expose an internal representation.
   Keep full USB captures local because they can contain the uploaded photo.
3. Compare repeat baselines before attributing changes to settings. For
   625-byte captures of the same layout and identifier, run this from the
   repository in the devcontainer:
   
   ```sh
   python3 scripts/compare-d185.py baseline.bin baseline-repeat.bin film-velvia.bin
   ```

   The script reports every changed header byte and trailing word. Compare
   camera reads with reads and host writes with writes. If the host writes
   a different-sized payload, record it as a separate format. Compare its
   equal-sized variants with `--bytes` before deciding how to decode it.
4. Once the capture method produces repeatable differences, vary one field
   at a time from a documented baseline. Cover exposure and signed tone
   controls with positive and negative values, DR100/200/400 where the RAF
   permits them, each supported film enum, grain strength and size, and both
   Color Chrome effects. For white balance test modes first, red and blue
   independently, and two temperatures with Kelvin mode already selected.
   Probe sharpness, saturation, noise reduction and clarity independently.
   Use a separate monochrome baseline for both monochromatic axes and a
   separate probe for D-range priority. Check JPEG quality independently of
   exposure to resolve the conflicting early offset.
5. Record each baseline and variant with the setting and value in its
   filename or a manifest. Retain paired expected JPEGs or their dimensions,
   relevant EXIF and visual comparison results for render verification.

## Adapter and acceptance

- Extend the X-T5 dispatch in `RawDevelopmentProfile.kt` as additional
  fields and enum values are verified. Preserve the native words for
  unsupported settings and validate each encoding against a controlled capture.
- Extend the Lab's supported field IDs and film options in `RawFieldSupport.kt`
  alongside the adapter. Unexpected profiles still use the calibration export.
- Keep using the existing upload, trigger, fetch and cleanup path in
  `RawDevelopmentSession.kt`.
- Add fixture tests for each enabled field, byte preservation and rejection
  of unexpected identifiers, lengths and counts. Test on the camera in
  order: unchanged native settings, one setting, then a combined recipe.
  Verify preview, full-resolution download and existing adapter regressions
  before marking the model supported in the README.
