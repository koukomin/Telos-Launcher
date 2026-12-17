#!/usr/bin/env bash
# Synthetic test files only. Requires FFmpeg with libx264, libvpx, libvorbis and libmp3lame.
set -eu
destination="${1:-app/ui/src/androidTest/assets/media-compatibility}"
mkdir -p "$destination"
clip() {
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'testsrc2=size=160x96:rate=12:duration=3' \
    -f lavfi -i 'sine=frequency=440:sample_rate=48000:duration=3' -map_metadata -1 -threads 1 "$@"
}
clip -c:v libx264 -profile:v baseline -preset veryfast -pix_fmt yuv420p -g 12 \
  -c:a aac -b:a 48k -movflags +faststart "$destination/h264-aac.mp4"
clip -c:v libvpx -pix_fmt yuv420p -g 12 -b:v 110k -c:a libvorbis -q:a 2 "$destination/vp8-vorbis.webm"
clip -c:v mpeg4 -q:v 7 -g 12 -c:a libmp3lame -b:a 48k "$destination/mpeg4-mp3.avi"
clip -c:v wmv2 -b:v 95k -c:a wmav2 -b:a 48k "$destination/wmv2-wma.asf"
ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'sine=frequency=300:sample_rate=44100:duration=3' \
  -map_metadata -1 -c:a flac "$destination/example.flac"
cat >"$destination/greek.srt" <<'SRT'
1
00:00:01,100 --> 00:00:02,650
Ελληνικά
SRT
