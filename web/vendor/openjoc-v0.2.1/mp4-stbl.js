// Classic ISO-BMFF (moov/stbl) track parser for non-fragmented MP4/M4A audio.
const MAX_STBL_SAMPLES = 250_000;
const MAX_MOOV_BYTES = 16 * 1024 * 1024;
const CONTAINER_BOXES = new Set(['moov', 'trak', 'mdia', 'minf', 'stbl']);

function u16(b, o) {
  if (o < 0 || o + 2 > b.length) throw new Error('Truncated uint16');
  return (b[o] << 8) | b[o + 1];
}

function u32(b, o) {
  if (o < 0 || o + 4 > b.length) throw new Error('Truncated uint32');
  return (b[o] * 0x1000000) + (b[o + 1] << 16) + (b[o + 2] << 8) + b[o + 3];
}

function u64(b, o) {
  if (o < 0 || o + 8 > b.length) throw new Error('Truncated uint64');
  const hi = u32(b, o);
  const lo = u32(b, o + 4);
  const v = hi * 0x100000000 + lo;
  if (!Number.isSafeInteger(v)) throw new Error('MP4 integer exceeds safe bounds');
  return v;
}

function fourcc(b, o) {
  if (o < 0 || o + 4 > b.length) throw new Error('Truncated fourcc');
  return String.fromCharCode(b[o], b[o + 1], b[o + 2], b[o + 3]);
}

function parseBoxHeader(bytes, offset, endLimit) {
  if (offset + 8 > bytes.length) return null;
  const raw = u32(bytes, offset);
  let size = raw;
  let headerSize = 8;
  if (raw === 1) {
    if (offset + 16 > bytes.length) return null;
    size = u64(bytes, offset + 8);
    headerSize = 16;
  } else if (raw === 0) {
    size = endLimit - offset;
  }
  if (size < headerSize) throw new Error('Invalid ISO-BMFF box size');
  return {
    type: fourcc(bytes, offset + 4),
    start: offset,
    end: offset + size,
    headerSize,
    payloadStart: offset + headerSize,
  };
}

function parseBoxes(bytes, start, end) {
  const list = [];
  let cursor = start;
  while (cursor + 8 <= end) {
    const box = parseBoxHeader(bytes, cursor, end);
    if (!box || box.end > end) break;
    list.push(box);
    cursor = box.end;
  }
  return list;
}

function childBoxes(bytes, parent, type) {
  return parseBoxes(bytes, parent.payloadStart, parent.end).filter(box => box.type === type);
}

function findChild(bytes, parent, type) {
  return parseBoxes(bytes, parent.payloadStart, parent.end).find(box => box.type === type) || null;
}

function hasDescendant(bytes, start, end, type) {
  for (const child of parseBoxes(bytes, start, end)) {
    if (child.type === type) return true;
    if (CONTAINER_BOXES.has(child.type) && hasDescendant(bytes, child.payloadStart, child.end, type)) return true;
  }
  return false;
}

export async function loadMoovBox(prefixBytes, totalBytes, readRange) {
  let cursor = 0;
  while (cursor + 8 <= prefixBytes.length) {
    const box = parseBoxHeader(prefixBytes, cursor, totalBytes);
    if (!box) break;
    if (box.type === 'moov') {
      if (box.end - box.start > MAX_MOOV_BYTES) throw new Error('MP4 moov box exceeds limit');
      if (box.end <= prefixBytes.length) return prefixBytes.subarray(box.start, box.end);
      return readRange(box.start, box.end - 1);
    }
    if (box.end > totalBytes) break;
    if (box.end > prefixBytes.length) {
      cursor = box.end;
      break;
    }
    cursor = box.end;
  }
  // Walk top-level box headers across the remainder of the file if moov trails mdat.
  let steps = 0;
  while (cursor + 16 <= totalBytes && steps++ < 64) {
    const hdr = await readRange(cursor, Math.min(totalBytes - 1, cursor + 15));
    const box = parseBoxHeader(hdr, 0, totalBytes - cursor);
    if (!box) break;
    const size = box.end;
    if (box.type === 'moov') {
      if (size > MAX_MOOV_BYTES || cursor + size > totalBytes) throw new Error('MP4 moov box invalid');
      return readRange(cursor, cursor + size - 1);
    }
    cursor += size;
  }
  throw new Error('MP4 file does not contain moov box');
}

export function parseClassicMp4Track(moovBytes, expectedEntry) {
  const top = parseBoxes(moovBytes, 0, moovBytes.length);
  const moov = top.find(b => b.type === 'moov');
  if (!moov) throw new Error('Missing moov box');

  for (const trak of childBoxes(moovBytes, moov, 'trak')) {
    const tkhd = findChild(moovBytes, trak, 'tkhd');
    const mdia = findChild(moovBytes, trak, 'mdia');
    if (!tkhd || !mdia) continue;
    const hdlr = findChild(moovBytes, mdia, 'hdlr');
    const mdhd = findChild(moovBytes, mdia, 'mdhd');
    const minf = findChild(moovBytes, mdia, 'minf');
    const stbl = minf ? findChild(moovBytes, minf, 'stbl') : null;
    if (!hdlr || !mdhd || !stbl) continue;
    if (fourcc(moovBytes, hdlr.payloadStart + 8) !== 'soun') continue;

    const stsd = findChild(moovBytes, stbl, 'stsd');
    if (!stsd || stsd.payloadStart + 16 > stsd.end) continue;
    const entryCount = u32(moovBytes, stsd.payloadStart + 4);
    if (entryCount < 1) continue;
    const entries = parseBoxes(moovBytes, stsd.payloadStart + 8, stsd.end);
    const entry = entries[0];
    if (!entry || entry.type !== expectedEntry) continue;
    if (entry.type === 'enca' || hasDescendant(moovBytes, entry.start + 36, entry.end, 'sinf') ||
        hasDescendant(moovBytes, entry.start + 36, entry.end, 'schm')) {
      throw new Error('Encrypted MP4 audio track is not supported');
    }

    const mdhdVer = u32(moovBytes, mdhd.payloadStart) >>> 24;
    const mdhdOff = mdhd.payloadStart + (mdhdVer === 0 ? 12 : 20);
    const timescale = u32(moovBytes, mdhdOff);
    const mdhdDur = mdhdVer === 0 ? u32(moovBytes, mdhdOff + 4) : u64(moovBytes, mdhdOff + 4);
    if (!timescale) throw new Error('MP4 track timescale must be positive');

    const tkhdVer = u32(moovBytes, tkhd.payloadStart) >>> 24;
    const trackId = u32(moovBytes, tkhd.payloadStart + (tkhdVer === 0 ? 12 : 20));

    const stts = findChild(moovBytes, stbl, 'stts');
    const stsc = findChild(moovBytes, stbl, 'stsc');
    const stsz = findChild(moovBytes, stbl, 'stsz');
    const stco = findChild(moovBytes, stbl, 'stco');
    const co64 = findChild(moovBytes, stbl, 'co64');
    if (!stts || !stsc || !stsz || (!stco && !co64)) {
      throw new Error('Incomplete MP4 sample table');
    }

    const uniformSize = u32(moovBytes, stsz.payloadStart + 4);
    const sampleCount = u32(moovBytes, stsz.payloadStart + 8);
    if (!sampleCount || sampleCount > MAX_STBL_SAMPLES) {
      throw new Error(`MP4 sample count invalid or exceeds ${MAX_STBL_SAMPLES}`);
    }

    const stcoBox = co64 || stco;
    const isCo64 = Boolean(co64);
    const chunkCount = u32(moovBytes, stcoBox.payloadStart + 4);
    const chunkOffsets = new Array(chunkCount);
    let coCursor = stcoBox.payloadStart + 8;
    for (let i = 0; i < chunkCount; i++) {
      chunkOffsets[i] = isCo64 ? u64(moovBytes, coCursor) : u32(moovBytes, coCursor);
      coCursor += isCo64 ? 8 : 4;
    }

    const stscCount = u32(moovBytes, stsc.payloadStart + 4);
    const stscRuns = new Array(stscCount);
    let scCursor = stsc.payloadStart + 8;
    for (let i = 0; i < stscCount; i++) {
      stscRuns[i] = {
        firstChunk: u32(moovBytes, scCursor),
        samplesPerChunk: u32(moovBytes, scCursor + 4),
      };
      scCursor += 12;
    }

    const sttsCount = u32(moovBytes, stts.payloadStart + 4);
    const sttsRuns = new Array(sttsCount);
    let tsCursor = stts.payloadStart + 8;
    for (let i = 0; i < sttsCount; i++) {
      sttsRuns[i] = {
        count: u32(moovBytes, tsCursor),
        delta: u32(moovBytes, tsCursor + 4),
      };
      tsCursor += 8;
    }

    // Expand sample byte offsets from stsc + stco + stsz, and timestamps from stts.
    const samples = new Array(sampleCount);
    let sampleIdx = 0;
    let szCursor = stsz.payloadStart + 12;
    for (let r = 0; r < stscRuns.length && sampleIdx < sampleCount; r++) {
      const startChunk = stscRuns[r].firstChunk - 1;
      const nextChunk = r + 1 < stscRuns.length ? stscRuns[r + 1].firstChunk - 1 : chunkCount;
      const spc = stscRuns[r].samplesPerChunk;
      for (let c = startChunk; c < nextChunk && sampleIdx < sampleCount; c++) {
        let byteOff = chunkOffsets[c];
        if (!Number.isFinite(byteOff)) throw new Error('MP4 chunk offset out of range');
        for (let k = 0; k < spc && sampleIdx < sampleCount; k++) {
          const size = uniformSize || u32(moovBytes, szCursor + sampleIdx * 4);
          if (!size) throw new Error('MP4 sample size is zero');
          samples[sampleIdx++] = { offset: byteOff, size, ptsSamples: 0, durationSamples: 0 };
          byteOff += size;
        }
      }
    }
    if (sampleIdx !== sampleCount) throw new Error('MP4 chunk table does not cover all samples');

    let pts = 0;
    let tIdx = 0;
    for (const run of sttsRuns) {
      for (let k = 0; k < run.count && tIdx < sampleCount; k++) {
        samples[tIdx].ptsSamples = pts;
        samples[tIdx].durationSamples = run.delta;
        pts += run.delta;
        tIdx++;
      }
    }
    if (tIdx !== sampleCount) throw new Error('MP4 stts does not cover all samples');

    return {
      trackId,
      timescale,
      totalDurationSamples: pts || mdhdDur,
      sampleEntry: expectedEntry,
      samples,
    };
  }
  throw new Error(`No ${expectedEntry} audio track found in MP4`);
}
