#!/usr/bin/env python3
"""Inspect a native 625-byte Fujifilm RAW profile and compare controlled captures."""

import argparse
from pathlib import Path
import struct


def read_profile(path):
    data = path.read_bytes()
    if len(data) != 625:
        raise ValueError(f"{path}: expected 625 bytes, got {len(data)}")
    count = struct.unpack_from("<H", data)[0]
    if count not in (28, 29):
        raise ValueError(f"{path}: unsupported word count {count}")
    start = len(data) - count * 4
    identifier_end = 3 + 2 * data[2]
    if identifier_end > start:
        raise ValueError(f"{path}: invalid identifier length")
    identifier = data[3:identifier_end].decode("utf-16-le").rstrip("\0")
    return data[:start], identifier, struct.unpack_from(f"<{count}i", data, start)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=Path)
    parser.add_argument("captures", type=Path, nargs="*")
    parser.add_argument(
        "--bytes", action="store_true",
        help="compare equal-sized payloads without assuming a native profile layout",
    )
    args = parser.parse_args()

    if args.bytes and not args.captures:
        parser.error("--bytes requires at least one comparison capture")

    try:
        if args.bytes:
            baseline = args.baseline.read_bytes()
            for path in args.captures:
                capture = path.read_bytes()
                if len(capture) != len(baseline):
                    raise ValueError(f"{path}: expected {len(baseline)} bytes, got {len(capture)}")
                print(f"{path}:")
                if capture == baseline:
                    print("  identical")
                for offset, (before, after) in enumerate(zip(baseline, capture)):
                    if before != after:
                        print(f"  byte 0x{offset:03x}: {before:02x} -> {after:02x}")
            return

        header, identifier, words = read_profile(args.baseline)
        print(f"{args.baseline}: {identifier!r}, {len(words)} words at 0x{len(header):03x}")
        if not args.captures:
            for index, value in enumerate(words):
                print(f"  word {index:02d} at 0x{len(header) + index * 4:03x}: {value}")

        for path in args.captures:
            other_header, other_identifier, other_words = read_profile(path)
            if len(other_header) != len(header) or other_identifier != identifier:
                raise ValueError(f"{path}: layout or identifier differs from baseline")

            print(f"{path}:")
            if header == other_header and words == other_words:
                print("  identical")
            for offset, (before, after) in enumerate(zip(header, other_header)):
                if before != after:
                    print(f"  header byte 0x{offset:03x}: {before:02x} -> {after:02x}")
            for index, (before, after) in enumerate(zip(words, other_words)):
                if before != after:
                    print(f"  word {index:02d} at 0x{len(header) + index * 4:03x}: {before} -> {after}")
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
