# Device validation before release

Record model, OS, GPU, decoder, media format, packed size, frame rate, observed result and any logs. Test an older phone, a midrange phone, a high-end phone and a tablet, including Adreno and Mali. These are acceptance targets, not measured results.

- Run the connected tests on compact and expanded windows. Try portrait, landscape, split screen and resizing while playing. Confirm no restart, clipped actions or unexpected loss of the selected tracks.
- Use labeled stereo charts for HSBS, FSBS, HOU and FOU with matching circles. Check both single-eye modes, swap, original, saved overrides, convergence, vertical correction, saturation and reset. Check rotation metadata and non-square pixels separately. View each glasses preset through the corresponding lenses.
- Try MP4 and MKV with embedded captions, external SRT/VTT/ASS, multiple audio tracks, a silent movie and a device-unsupported codec. Confirm subtitles remain readable, seek stays synchronized and original playback can recover from a processing error.
- Grant and decline library access. Scan a USB folder, disconnect the drive during playback, reconnect and reopen. Check Open With, expired grants, corrupt files and clearing history.
- Exercise notification controls, headphone removal, audio focus loss, lock, background pause and picture-in-picture transitions. Verify keyboard and TalkBack navigation and increased text size.
- Measure local startup under two seconds, fewer than 1% dropped frames at 1080p30, steady A/V drift within 80 ms and live adjustments below 200 ms. Record Media3 decoder counters and Perfetto traces over a two-hour run. Check memory, thermal throttling, 1080p60 and 4K separately. Qualify devices individually.

The small test.fsbs.mp4 fixture uses FFmpeg testsrc2 and a mirrored second image. It exercises the decoder and is not intended for viewing with glasses. Recreate it with this command.

```sh
ffmpeg -f lavfi -i 'testsrc2=size=320x180:rate=24:duration=4' \
  -filter_complex '[0:v]split[a][b];[b]hflip[r];[a][r]hstack' \
  -c:v libx264 -crf 32 -profile:v baseline -movflags +faststart test.fsbs.mp4
```
