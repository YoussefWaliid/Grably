#!/usr/bin/env python3
"""
Generate a bit-for-bit exact VLP1 binary delta patch between two signed APKs.
Preserves zipalign, exact deflate payloads, and v2/v3/v4 APK Signing Blocks.

Format (VLP1):
  Header (52 bytes):
    - 4B magic: b"VLP1"
    - 4B from_version_code (big-endian int32)
    - 4B to_version_code (big-endian int32)
    - 8B expected_new_size (big-endian int64)
    - 32B expected_new_sha256 (raw digest)
  Body:
    - gzip stream of opcodes:
        0x00 END
        0x01 COPY: int64 src_offset + int32 length
        0x02 ADD : int32 length + raw literal bytes
"""

import gzip
import hashlib
import io
import json
import os
import struct
import sys
import zipfile

MAGIC = b"VLP1"
OP_END = 0x00
OP_COPY = 0x01
OP_ADD = 0x02
CHUNK_SIZE = 16384  # 16 KB rolling block index for changed entries


def sha256_file(path: str) -> bytes:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.digest()


def extract_zip_entry_slices(path: str) -> list[tuple[str, int, int]]:
    """
    Returns ordered list of (filename, start_offset, end_offset) covering each
    ZIP local file header + compressed payload (+ optional data descriptor).
    """
    file_size = os.path.getsize(path)
    entries = []
    with zipfile.ZipFile(path, "r") as zf:
        infos = sorted(zf.infolist(), key=lambda i: i.header_offset)
        cd_offset = zf.start_dir
        for idx, info in enumerate(infos):
            start = info.header_offset
            if idx + 1 < len(infos):
                end = infos[idx + 1].header_offset
            else:
                end = cd_offset
            if start < end <= file_size:
                entries.append((info.filename, start, end))
    return entries


def emit_copy_chunked(out: io.BufferedWriter, src_offset: int, length: int) -> None:
    while length > 0:
        part = min(length, 0x3FFFFFFF)
        out.write(struct.pack(">Bqi", OP_COPY, src_offset, part))
        src_offset += part
        length -= part


def emit_add_merged(pending_add: bytearray, out: io.BufferedWriter) -> None:
    if not pending_add:
        return
    pos = 0
    total = len(pending_add)
    with memoryview(pending_add) as mv:
        while pos < total:
            part = min(total - pos, 0x1000000)  # 16 MB max literal chunk
            out.write(struct.pack(">Bi", OP_ADD, part))
            out.write(mv[pos : pos + part])
            pos += part
    pending_add.clear()


def build_patch(old_apk: str, new_apk: str, out_patch: str, from_vc: int, to_vc: int) -> dict:
    old_size = os.path.getsize(old_apk)
    new_size = os.path.getsize(new_apk)
    new_sha = sha256_file(new_apk)

    with open(old_apk, "rb") as f_old:
        old_data = f_old.read()
    with open(new_apk, "rb") as f_new:
        new_data = f_new.read()

    # Phase 1: Index exact raw ZIP entry slices from old APK
    old_entries = extract_zip_entry_slices(old_apk)
    entry_hash_to_offset: dict[bytes, tuple[int, int]] = {}
    for _name, start, end in old_entries:
        digest = hashlib.sha256(old_data[start:end]).digest()
        entry_hash_to_offset.setdefault(digest, (start, end - start))

    # Phase 2: Index non-overlapping 16KB blocks from old APK for sub-entry reuse
    chunk_index: dict[bytes, int] = {}
    for off in range(0, len(old_data) - CHUNK_SIZE + 1, CHUNK_SIZE):
        h = hashlib.blake2b(old_data[off : off + CHUNK_SIZE], digest_size=12).digest()
        chunk_index.setdefault(h, off)

    new_entries = extract_zip_entry_slices(new_apk)
    ops_buf = io.BytesIO()
    pending_add = bytearray()
    copied_bytes = 0

    def emit_region_with_chunk_match(start: int, end: int) -> None:
        nonlocal copied_bytes
        pos = start
        while pos < end:
            remaining = end - pos
            if remaining >= CHUNK_SIZE:
                h = hashlib.blake2b(new_data[pos : pos + CHUNK_SIZE], digest_size=12).digest()
                match_off = chunk_index.get(h)
                if match_off is not None and old_data[match_off : match_off + CHUNK_SIZE] == new_data[pos : pos + CHUNK_SIZE]:
                    # Extend match forward greedily in 4KB steps up to end
                    m_len = CHUNK_SIZE
                    while pos + m_len < end and match_off + m_len < old_size:
                        step = min(4096, end - (pos + m_len), old_size - (match_off + m_len))
                        if old_data[match_off + m_len : match_off + m_len + step] == new_data[pos + m_len : pos + m_len + step]:
                            m_len += step
                        else:
                            break
                    emit_add_merged(pending_add, ops_buf)
                    emit_copy_chunked(ops_buf, match_off, m_len)
                    copied_bytes += m_len
                    pos += m_len
                    continue
            pending_add.append(new_data[pos])
            pos += 1

    cursor = 0
    for _name, start, end in new_entries:
        if cursor < start:
            emit_region_with_chunk_match(cursor, start)
        slice_digest = hashlib.sha256(new_data[start:end]).digest()
        match = entry_hash_to_offset.get(slice_digest)
        if match is not None and old_data[match[0] : match[0] + match[1]] == new_data[start:end]:
            emit_add_merged(pending_add, ops_buf)
            emit_copy_chunked(ops_buf, match[0], match[1])
            copied_bytes += match[1]
        else:
            emit_region_with_chunk_match(start, end)
        cursor = end

    # Tail (APK Signing Block + Central Directory + EOCD)
    if cursor < new_size:
        emit_region_with_chunk_match(cursor, new_size)

    emit_add_merged(pending_add, ops_buf)
    ops_buf.write(struct.pack(">B", OP_END))

    compressed = gzip.compress(ops_buf.getvalue(), compresslevel=6)
    with open(out_patch, "wb") as fp:
        fp.write(MAGIC)
        fp.write(struct.pack(">iiq", from_vc, to_vc, new_size))
        fp.write(new_sha)
        fp.write(compressed)

    patch_size = os.path.getsize(out_patch)

    # Self-verify exact bit-for-bit reconstruction!
    verify_patch(old_apk, out_patch, new_sha, new_size, from_vc, to_vc)

    ratio = (1.0 - (patch_size / max(1, new_size))) * 100.0
    print(
        f"Delta patch verified OK: {patch_size / (1024*1024):.2f} MB "
        f"(vs {new_size / (1024*1024):.2f} MB full APK, {ratio:.1f}% smaller, "
        f"reused {copied_bytes / max(1, new_size) * 100:.1f}% raw bytes)"
    )

    return {
        "fromVersionCode": from_vc,
        "toVersionCode": to_vc,
        "patchName": os.path.basename(out_patch),
        "patchSize": patch_size,
        "fullApkSize": new_size,
        "expectedSha256": new_sha.hex(),
        "abi": os.environ.get("TARGET_ABI", "arm64-v8a"),
    }


def verify_patch(old_apk: str, patch_path: str, expected_sha: bytes, expected_size: int, from_vc: int, to_vc: int) -> None:
    with open(old_apk, "rb") as f_old:
        old_data = f_old.read()
    with open(patch_path, "rb") as fp:
        magic = fp.read(4)
        assert magic == MAGIC, f"Bad magic: {magic!r}"
        f_vc, t_vc, size_hdr = struct.unpack(">iiq", fp.read(16))
        sha_hdr = fp.read(32)
        assert f_vc == from_vc and t_vc == to_vc
        assert size_hdr == expected_size
        assert sha_hdr == expected_sha
        stream = io.BytesIO(gzip.decompress(fp.read()))

    h = hashlib.sha256()
    written = 0
    while True:
        op_b = stream.read(1)
        assert op_b, "Unexpected EOF in patch stream"
        op = op_b[0]
        if op == OP_END:
            break
        elif op == OP_COPY:
            src_off, length = struct.unpack(">qi", stream.read(12))
            chunk = old_data[src_off : src_off + length]
            assert len(chunk) == length, "COPY out of bounds"
            h.update(chunk)
            written += length
        elif op == OP_ADD:
            (length,) = struct.unpack(">i", stream.read(4))
            chunk = stream.read(length)
            assert len(chunk) == length, "ADD truncated"
            h.update(chunk)
            written += length
        else:
            raise AssertionError(f"Unknown opcode: {op}")

    assert written == expected_size, f"Size mismatch: {written} != {expected_size}"
    assert h.digest() == expected_sha, "SHA-256 mismatch after patch reconstruction!"


def main() -> int:
    if len(sys.argv) != 7:
        print(
            "Usage: make_delta_patch.py <old_apk> <new_apk> <out_patch> <out_meta_json> <from_vc> <to_vc>",
            file=sys.stderr,
        )
        return 1
    old_apk, new_apk, out_patch, out_meta, from_vc_s, to_vc_s = sys.argv[1:7]
    meta = build_patch(old_apk, new_apk, out_patch, int(from_vc_s), int(to_vc_s))
    with open(out_meta, "w", encoding="utf-8") as mf:
        json.dump(meta, mf, indent=2)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
