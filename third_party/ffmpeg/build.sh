#!/usr/bin/env bash
# Builds the ffmpeg and ffprobe that Watavyu carries to convert media its player cannot play.
#
# - LGPL: no --enable-gpl, --enable-version3 or --enable-nonfree. dav1d, for AV1, is BSD-licensed.
# - Every decoder and demuxer FFmpeg has of its own, but only the encoders, muxer and filters that conversion uses:
#   HEVC on the Mac's video hardware, AAC, MP4.
# - No network, devices or libraries beyond macOS's own; only files and pipes can be opened.
#
# Requirements: Xcode command line tools, curl, python3 (meson, ninja and pkgconf go into a temporary environment).
# Usage: third_party/ffmpeg/build.sh [KEEP_SOURCES_DIR]
# Output: third_party/ffmpeg/dist: ffmpeg and ffprobe, the libraries they share, which they look for beside
#         themselves, and LICENSE.txt (arm64). With KEEP_SOURCES_DIR, the source archives they
#         were built from are left there, to publish beside a release as the LGPL asks.
set -euo pipefail

ffmpeg_version="9.1"
ffmpeg_sha256="1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433"
dav1d_version="1.6.0"
dav1d_sha256="bf6e056c1260cd0de03bacc41a49c738809750c7c3544ec2629070dc512562b7"
macos="27.0"

here="$(cd "$(dirname "$0")" && pwd)"
# A fixed folder, as FFmpeg writes the paths it was configured with into its programs.
work="/tmp/watavyu-ffmpeg-build"
rm -rf "$work"
mkdir -p "$work"
trap 'rm -rf "$work"' EXIT

fetch() { # URL SHA256
    curl -sSfL -o "$work/$(basename "$1")" "$1"
    echo "$2  $work/$(basename "$1")" | shasum -a 256 -c - > /dev/null
}
fetch "https://ffmpeg.org/releases/ffmpeg-$ffmpeg_version.tar.xz" "$ffmpeg_sha256"
fetch "https://downloads.videolan.org/pub/videolan/dav1d/$dav1d_version/dav1d-$dav1d_version.tar.xz" "$dav1d_sha256"
if [[ $# -ge 1 ]]; then
    mkdir -p "$1"
    cp "$work"/*.tar.xz "$1"
fi
for archive in "$work"/*.tar.xz; do
    tar -xf "$archive" -C "$work"
done

python3 -m venv "$work/tools"
"$work/tools/bin/pip" install -q --disable-pip-version-check "meson==1.9.1" "ninja==1.13.0" "pkgconf==2.5.1.post1"
export PATH="$work/tools/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export MACOSX_DEPLOYMENT_TARGET="$macos"
export PKG_CONFIG_LIBDIR="$work/prefix/lib/pkgconfig"
# Leaves out the time of linking, so a rebuild is the same.
export ZERO_AR_DATE=1

meson setup "$work/dav1d" "$work/dav1d-$dav1d_version" --prefix "$work/prefix" --libdir lib --buildtype release \
    --default-library static -Denable_tools=false -Denable_tests=false > "$work/dav1d.log"
ninja -C "$work/dav1d" install >> "$work/dav1d.log"

cd "$work/ffmpeg-$ffmpeg_version"
./configure --prefix="$work/prefix" --cc=clang --arch=arm64 --pkg-config=pkgconf --pkg-config-flags=--static \
    --enable-shared --disable-static --install-name-dir=@loader_path --disable-autodetect --disable-doc --disable-debug --disable-ffplay \
    --disable-network --disable-avdevice --disable-protocols --enable-protocol=file,pipe \
    --enable-libdav1d --enable-videotoolbox --enable-zlib \
    --disable-encoders --enable-encoder=hevc_videotoolbox,aac \
    --disable-muxers --enable-muxer=mp4 \
    --disable-filters \
    --enable-filter=scale,format,null,transpose,hflip,vflip,rotate,bwdif,setsar,aresample,aformat,anull \
    --extra-cflags="-mmacosx-version-min=$macos" --extra-ldflags="-mmacosx-version-min=$macos" > "$work/configure.log"
make -j"$(sysctl -n hw.ncpu)" install > "$work/make.log" 2>&1 || { tail -30 "$work/make.log"; exit 1; }

out="$work/dist"
mkdir "$out"
cp "$work/prefix/bin/ffmpeg" "$work/prefix/bin/ffprobe" "$out/"
# Each library under the one name the programs ask for (libavcodec.63.dylib), of the three it is installed by.
for library in "$work"/prefix/lib/lib{av,sw}*.dylib; do
    name="$(basename "$(otool -D "$library" | tail -1)")"
    cp -L "$library" "$out/$name"
done
for program in ffmpeg ffprobe; do
    strip "$out/$program"
done
for library in "$out"/*.dylib; do
    strip -x "$library"
done

# What must hold of the programs, whatever the options above become.
"$out/ffmpeg" -hide_banner -L | grep -q "GNU Lesser General Public"
if otool -L "$out"/* | grep -E '^\s' | grep -vE '^\s+(/usr/lib/|/System/|@loader_path/)'; then
    echo "links to a library outside macOS" >&2
    exit 1
fi

{
    echo "Watavyu carries FFmpeg $ffmpeg_version (https://ffmpeg.org), unmodified, under the GNU Lesser General Public"
    echo "License 2.1 or later, built with dav1d $dav1d_version (https://code.videolan.org/videolan/dav1d), under the BSD"
    echo "2-Clause License, by third_party/ffmpeg/build.sh. Their source is attached to each Watavyu release."
    printf '\n---- FFmpeg ----\n\n'
    cat COPYING.LGPLv2.1
    printf '\n---- dav1d ----\n\n'
    cat "$work/dav1d-$dav1d_version/COPYING"
} > "$out/LICENSE.txt"
rm -rf "$here/dist"
cp -R "$out" "$here/dist"
cd "$here/dist"
shasum -a 256 ffmpeg ffprobe *.dylib
du -sh .
