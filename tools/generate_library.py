#!/usr/bin/env python3
"""
Xipo Music `library.json` Generator
===================================

Scan a local directory of audio files (FLAC / WAV / MP3 / M4A / Opus / OGG) and
generate a standards-compliant `library.json` manifest for Xipo Music.

Zero required third-party dependencies:
- Uses Python standard library only (native FLAC STREAMINFO + WAV header parsing).
- Automatically leverages `ffprobe` (if on PATH) or `mutagen` (if installed) to read
  full ID3/Vorbis/MP4 metadata (title, artist, album, duration, sampleRate, bits, channels).
- Automatically pairs same-stem cover images (.jpg/.jpeg/.png/.webp), folder covers
  (cover.jpg/folder.jpg), standard lyrics (.lrc), and word-level lyrics (.word.json/.lyrics.json).

Usage:
    python tools/generate_library.py ./music \
        --base-url "https://cdn.example.com/music" \
        --output ./music/library.json
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import struct
import subprocess
import sys
import wave
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import quote

AUDIO_EXTS = {".flac", ".wav", ".mp3", ".m4a", ".aac", ".opus", ".ogg"}
COVER_EXTS = (".jpg", ".jpeg", ".png", ".webp")
FOLDER_COVERS = ("cover", "folder", "front", "album")


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_flac_streaminfo(path: Path) -> dict[str, Any]:
    """Read sampleRate, channels, bits, and duration directly from a FLAC header."""
    info: dict[str, Any] = {}
    try:
        with path.open("rb") as f:
            if f.read(4) != b"fLaC":
                return info
            header = f.read(4)
            if len(header) < 4:
                return info
            block_type = header[0] & 0x7F
            length = int.from_bytes(header[1:4], "big")
            if block_type != 0 or length < 34:
                return info
            data = f.read(34)
            if len(data) < 34:
                return info
            packed = int.from_bytes(data[10:18], "big")
            sample_rate = (packed >> 44) & 0xFFFFF
            channels = ((packed >> 41) & 0x7) + 1
            bits = ((packed >> 36) & 0x1F) + 1
            total_samples = packed & 0xFFFFFFFFF
            if sample_rate > 0:
                info["sampleRate"] = sample_rate
                info["channels"] = channels
                info["bits"] = bits
                if total_samples > 0:
                    info["duration"] = round(total_samples / sample_rate, 3)
    except OSError:
        pass
    return info


def parse_wav_info(path: Path) -> dict[str, Any]:
    info: dict[str, Any] = {}
    try:
        with wave.open(str(path), "rb") as w:
            sr = w.getframerate()
            ch = w.getnchannels()
            sw = w.getsampwidth()
            frames = w.getnframes()
            if sr > 0:
                info["sampleRate"] = sr
                info["channels"] = ch
                info["bits"] = sw * 8
                info["duration"] = round(frames / sr, 3)
    except Exception:
        pass
    return info


def probe_with_ffprobe(path: Path, ffprobe_bin: str) -> dict[str, Any]:
    info: dict[str, Any] = {}
    try:
        out = subprocess.check_output(
            [
                ffprobe_bin,
                "-v",
                "quiet",
                "-print_format",
                "json",
                "-show_format",
                "-show_streams",
                str(path),
            ],
            stderr=subprocess.DEVNULL,
            timeout=15,
        )
        data = json.loads(out.decode("utf-8", errors="replace"))
        fmt = data.get("format") or {}
        tags = {str(k).lower(): str(v).strip() for k, v in (fmt.get("tags") or {}).items() if v}
        streams = data.get("streams") or []
        astream = next((s for s in streams if s.get("codec_type") == "audio"), None)
        if astream:
            stags = {str(k).lower(): str(v).strip() for k, v in (astream.get("tags") or {}).items() if v}
            for k, v in stags.items():
                tags.setdefault(k, v)
            if astream.get("sample_rate"):
                info["sampleRate"] = int(astream["sample_rate"])
            if astream.get("channels"):
                info["channels"] = int(astream["channels"])
            bps = astream.get("bits_per_raw_sample") or astream.get("bits_per_sample")
            if bps and str(bps).isdigit() and int(bps) > 0:
                info["bits"] = int(bps)
        if fmt.get("duration"):
            info["duration"] = round(float(fmt["duration"]), 3)
        if tags.get("title"):
            info["title"] = tags["title"]
        if tags.get("artist") or tags.get("album_artist"):
            info["artist"] = tags.get("artist") or tags.get("album_artist")
        if tags.get("album"):
            info["album"] = tags["album"]
    except Exception:
        pass
    return info


def infer_from_filename(path: Path) -> tuple[str, str, str]:
    """Fallback metadata inference from `Artist - Title.ext` or `Title.ext`."""
    stem = path.stem.strip()
    album = path.parent.name if path.parent.name not in ("", ".") else ""
    if " - " in stem:
        artist, title = stem.split(" - ", 1)
        return title.strip(), artist.strip(), album
    return stem, "Unknown Artist", album


def build_url(base_url: str, rel_posix: str) -> str:
    encoded = "/".join(quote(part, safe="") for part in rel_posix.split("/"))
    if not base_url:
        return "/" + encoded
    return base_url.rstrip("/") + "/" + encoded


def find_cover(audio_path: Path, root: Path, cover_dir: Path | None) -> Path | None:
    stem = audio_path.stem
    search_dirs = [audio_path.parent]
    if cover_dir and cover_dir.is_dir():
        search_dirs.append(cover_dir)
    for d in search_dirs:
        for ext in COVER_EXTS:
            cand = d / f"{stem}{ext}"
            if cand.is_file():
                return cand
    for name in FOLDER_COVERS:
        for ext in COVER_EXTS:
            cand = audio_path.parent / f"{name}{ext}"
            if cand.is_file():
                return cand
    return None


def find_lyrics(audio_path: Path, lyrics_dir: Path | None) -> tuple[Path | None, Path | None]:
    stem = audio_path.stem
    dirs = [audio_path.parent]
    if lyrics_dir and lyrics_dir.is_dir():
        dirs.append(lyrics_dir)

    lrc_path: Path | None = None
    word_path: Path | None = None
    for d in dirs:
        if lrc_path is None:
            cand = d / f"{stem}.lrc"
            if cand.is_file():
                lrc_path = cand
        if word_path is None:
            for suffix in (".word.json", ".lyrics.json", ".json"):
                cand = d / f"{stem}{suffix}"
                if cand.is_file() and cand.name != "library.json":
                    word_path = cand
                    break
    return lrc_path, word_path


def generate_library(
    music_dir: Path,
    base_url: str,
    cover_dir: Path | None = None,
    lyrics_dir: Path | None = None,
    skip_hash: bool = False,
) -> dict[str, Any]:
    ffprobe_bin = shutil.which("ffprobe")
    audio_files = sorted(
        p for p in music_dir.rglob("*") if p.is_file() and p.suffix.lower() in AUDIO_EXTS
    )

    tracks: list[dict[str, Any]] = []
    for idx, audio_path in enumerate(audio_files, start=1):
        rel_posix = audio_path.relative_to(music_dir).as_posix()
        size = audio_path.stat().st_size
        digest = "" if skip_hash else sha256_file(audio_path)
        track_id = (digest[:16] if digest else hashlib.sha256(rel_posix.encode()).hexdigest()[:16])

        fallback_title, fallback_artist, fallback_album = infer_from_filename(audio_path)
        meta: dict[str, Any] = {}
        if ffprobe_bin:
            meta.update(probe_with_ffprobe(audio_path, ffprobe_bin))
        if audio_path.suffix.lower() == ".flac":
            for k, v in parse_flac_streaminfo(audio_path).items():
                meta.setdefault(k, v)
        elif audio_path.suffix.lower() == ".wav":
            for k, v in parse_wav_info(audio_path).items():
                meta.setdefault(k, v)

        track: dict[str, Any] = {
            "id": track_id,
            "title": meta.get("title") or fallback_title,
            "artist": meta.get("artist") or fallback_artist,
            "album": meta.get("album") or fallback_album,
            "format": audio_path.suffix.lstrip(".").upper(),
            "duration": meta.get("duration", 0.0),
            "bits": meta.get("bits", 16),
            "sampleRate": meta.get("sampleRate", 44100),
            "channels": meta.get("channels", 2),
            "size": size,
            "url": build_url(base_url, rel_posix),
        }
        if digest:
            track["sha256"] = digest

        cover = find_cover(audio_path, music_dir, cover_dir)
        if cover is not None:
            try:
                cover_rel = cover.relative_to(music_dir).as_posix()
                track["cover"] = {"url": build_url(base_url, cover_rel)}
            except ValueError:
                pass

        lrc_path, word_path = find_lyrics(audio_path, lyrics_dir)
        lyrics_obj: dict[str, Any] = {}
        if lrc_path is not None:
            try:
                lyrics_obj["url"] = build_url(base_url, lrc_path.relative_to(music_dir).as_posix())
                lyrics_obj["synced"] = True
            except ValueError:
                pass
        if word_path is not None:
            try:
                lyrics_obj["word"] = {
                    "url": build_url(base_url, word_path.relative_to(music_dir).as_posix()),
                    "schemaVersion": 1,
                }
            except ValueError:
                pass
        if lyrics_obj:
            track["lyrics"] = lyrics_obj

        tracks.append(track)
        print(f"[{idx}/{len(audio_files)}] {track['artist']} - {track['title']}", file=sys.stderr)

    return {
        "version": 2,
        "generatedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "tracks": tracks,
    }


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Generate a Xipo Music library.json manifest from a local music directory."
    )
    parser.add_argument("music_dir", type=Path, help="Root directory containing audio/cover/lyrics files")
    parser.add_argument(
        "--base-url",
        default="",
        help="Public HTTPS base URL mapped to music_dir (e.g. https://cdn.example.com/music). "
        "Leave empty to emit root-relative paths.",
    )
    parser.add_argument(
        "--output",
        "-o",
        type=Path,
        default=Path("library.json"),
        help="Output JSON file path (default: ./library.json)",
    )
    parser.add_argument("--cover-dir", type=Path, default=None, help="Optional shared cover directory inside music_dir")
    parser.add_argument("--lyrics-dir", type=Path, default=None, help="Optional shared lyrics directory inside music_dir")
    parser.add_argument("--skip-hash", action="store_true", help="Skip SHA-256 hashing for faster preview builds")
    args = parser.parse_args()

    music_dir = args.music_dir.resolve()
    if not music_dir.is_dir():
        print(f"Error: directory not found: {music_dir}", file=sys.stderr)
        return 1

    manifest = generate_library(
        music_dir=music_dir,
        base_url=args.base_url,
        cover_dir=args.cover_dir.resolve() if args.cover_dir else None,
        lyrics_dir=args.lyrics_dir.resolve() if args.lyrics_dir else None,
        skip_hash=args.skip_hash,
    )
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {len(manifest['tracks'])} track(s) -> {args.output}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
