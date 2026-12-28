#!/usr/bin/env bash
# Regenerates the small video files used by Mp4FrameTableTest.
#
# Usage: tools/playback/make-unit-fixtures.sh
# Output: src/test/resources/video/*.mp4|.mov|.mkv, a few kilobytes each.
# The expected frame times in Mp4FrameTableTest come from:
#   ffprobe -v error -select_streams v:0 -show_entries frame=pts_time,duration_time -of csv=p=0 FILE
set -euo pipefail

out="$(cd "$(dirname "$0")/../.." && pwd)/src/test/resources/video"
mkdir -p "$out"
x264=(-c:v libx264 -preset ultrafast -pix_fmt yuv420p -bsf:v filter_units=remove_types=6)

# 30 fps, 12 frames, B-frames so presentation order differs from decode order (ctts + elst).
ffmpeg -v error -y -f lavfi -i "testsrc2=size=64x48:rate=30" -frames:v 12 \
    "${x264[@]}" -preset medium -bf 2 -g 12 -map_metadata -1 "$out/cfr-bframes.mp4"

# Variable frame rate: 4 frames at 30 fps, then 4 frames at 10 fps.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=64x48:rate=30" -frames:v 8 \
    -vf "setpts='if(lt(N,4),N/30,4/30+(N-4)/10)/TB'" -fps_mode vfr -video_track_timescale 90000 \
    "${x264[@]}" -bf 0 -map_metadata -1 "$out/vfr.mp4"

# Track starting 0.5 s into the movie: an empty edit before the media.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=64x48:rate=25" -frames:v 5 \
    -vf "setpts=PTS+0.5/TB" -fps_mode passthrough "${x264[@]}" -bf 0 -map_metadata -1 "$out/delayed.mp4"

# QuickTime container with the same layout as cfr-bframes.
ffmpeg -v error -y -i "$out/cfr-bframes.mp4" -c copy "$out/cfr-bframes.mov"

# A codec the player cannot show, in a container it cannot open, for distCheck's conversion.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=320x240:rate=30" -frames:v 10 -c:v libsvtav1 -preset 10 -crf 50 \
    -pix_fmt yuv420p -map_metadata -1 "$out/av1.mkv"

# Media the player cannot open, for the converter's tests (MediaConverterTest).
moving=(-f lavfi -i "testsrc2=size=320x240:rate=30")
tone=(-f lavfi -i "sine=frequency=440:sample_rate=48000")
bare=(-map_metadata -1 -fflags +bitexact -flags:v +bitexact -flags:a +bitexact)
ffmpeg -v error -y -i "$out/cfr-bframes.mp4" -c copy "${bare[@]}" "$out/h264.mkv"
ffmpeg -v error -y -i "$out/cfr-bframes.mp4" -c copy "${bare[@]}" "$out/h264.ts"
ffmpeg -v error -y "${moving[@]}" "${tone[@]}" -t 0.4 -c:v mpeg4 -bf 2 -q:v 12 -c:a libmp3lame -b:a 64k \
    "${bare[@]}" "$out/mpeg4.avi"
# A codec the player opens and does not show, and an MP4 in fragments, whose frames are not listed in one place.
ffmpeg -v error -y -i "$out/av1.mkv" -c copy "${bare[@]}" "$out/av1.mp4"
ffmpeg -v error -y -i "$out/cfr-bframes.mp4" -c copy -movflags +frag_keyframe+empty_moov+default_base_moof \
    "${bare[@]}" "$out/fragmented.mp4"
# Says it is five seconds long, and holds about half of them.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=160x120:rate=10" -t 5 -c:v mpeg4 -q:v 12 "${bare[@]}" "$out/whole.mkv"
head -c 36000 "$out/whole.mkv" > "$out/cut-short.mkv"
rm "$out/whole.mkv"
# A second that does not say how long it is, as a browser records.
ffmpeg -v error -y "${moving[@]}" -frames:v 30 -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -crf 60 -b:v 0 \
    "${bare[@]}" -live 1 "$out/live.webm"
# Interlaced, its pixels 10:11 as an NTSC camcorder's are.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=352x240:rate=30000/1001" "${tone[@]}" -t 0.4 -vf "setfield=tff,setsar=10/11" \
    -c:v mpeg2video -flags:v +ildct+ilme -q:v 12 -c:a mp2 -b:a 64k "${bare[@]}" -flags:v +ildct+ilme+bitexact "$out/interlaced.mpg"
# Variable rate, its picture starting half a second after its sound.
ffmpeg -v error -y "${moving[@]}" "${tone[@]}" -t 1.2 -vf "select='lt(n,6)+not(mod(n,3))',setpts=PTS+0.5/TB" \
    -fps_mode passthrough -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -crf 50 -b:v 0 -c:a libopus -b:a 32k \
    "${bare[@]}" "$out/late-vfr.webm"
# 10-bit, with an odd width.
ffmpeg -v error -y -f lavfi -i "testsrc2=size=321x240:rate=25" -frames:v 5 -c:v ffv1 -pix_fmt yuv422p10le \
    "${bare[@]}" "$out/deep.mkv"
ffmpeg -v error -y "${tone[@]}" -t 0.5 -c:a libopus -b:a 32k "${bare[@]}" "$out/tone.ogg"
# Two sound tracks in different codecs, the second marked as off.
ffmpeg -v error -y "${moving[@]}" "${tone[@]}" -f lavfi -i "sine=frequency=1500:sample_rate=48000" -t 0.5 \
    -map 0 -map 1 -map 2 -c:v mpeg4 -q:v 12 -c:a:0 aac -c:a:1 libopus -b:a 32k -disposition:a:0 default \
    -disposition:a:1 0 "${bare[@]}" "$out/two-microphones.mkv"

ls -l "$out"
