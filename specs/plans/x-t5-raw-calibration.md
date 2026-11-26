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
model-gated independently of the adapter. Both gates currently exclude X-T5.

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

These are observed values at candidate offsets. The capture lacks the
corresponding conversion settings, so no writable recipe field or checksum
behavior has been verified for this X-T5 profile. In particular, exposure
offset `0x20d` is also the image-quality slot in libfuji's parser, and differs
from 2 to 3 between its X-T5 examples. Copying the existing adapter could
overwrite a field with different semantics.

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

## First calibration pass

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

- In `RawDevelopmentProfile.kt`, add X-T5 dispatch for the observed model,
  identifier and validated layout only after the format is established.
  Reuse the existing copy-and-patch mechanism and recipe encoders where
  probes agree. Keep unproven fields and native bytes intact. Validate the
  accepted field ranges and encodings against the controlled captures.
- In `RawFieldSupport.kt`, expose only the field IDs that the X-T5 adapter can
  write. Keep the Lab's existing capture flow and the model gate for unknown
  profiles.
- In `RawDevelopmentSession.kt`, register the trigger value only once the
  X-T5 trace and returned JPEG substantiate it. Reuse the existing upload,
  fetch and cleanup path.
- Add fixture tests for each enabled field, byte preservation and rejection
  of unexpected identifiers, lengths and counts. Test on the camera in
  order: unchanged native settings, one setting, then a combined recipe.
  Verify preview, full-resolution download and existing adapter regressions
  before marking the model supported in the README.
