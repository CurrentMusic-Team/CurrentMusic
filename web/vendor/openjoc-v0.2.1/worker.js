import { parseCmafInitSegment, parseCmafSegmentIndex, parseCmafFragment } from './cmaf-transport.js';
import { loadMoovBox, parseClassicMp4Track } from './mp4-stbl.js';
import { loadOpenJocWasm } from './wasm-bindings.js';

const RATE = 48000;
const MAX_RANGE = 4 * 1024 * 1024;
let url, decoder, mode, init, index, mp4Track, totalBytes, duration, timescale;
let fragment, target, firstPacket, verified;
let controller, batch, pending;
let packets = [], packet = 0;
let mp4Sample = 0;
let generation = 0;
let task = Promise.resolve();

async function readRange(start, end, signal) {
  if (end < start || end - start + 1 > MAX_RANGE) throw new Error('Invalid CMAF range');
  const response = await fetch(url, {
    headers: { Range: `bytes=${start}-${end}` },
    credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer', signal,
  });
  try {
    const span = /^bytes (\d+)-(\d+)\/(\d+)$/.exec(response.headers.get('Content-Range') || '');
    const size = Number(span?.[3]);
    if (response.status !== 206 || !span || size > 128 * 1024 * 1024 ||
        Number(span[1]) !== start || Number(span[2]) !== Math.min(end, size - 1) ||
        (totalBytes && size !== totalBytes)) throw new Error('Invalid CMAF range response');
    const bytes = new Uint8Array(await response.arrayBuffer());
    if (bytes.length !== Number(span[2]) - start + 1) throw new Error('Incomplete CMAF range');
    totalBytes = size;
    return bytes;
  } finally {
    if (!response.bodyUsed) await response.body?.cancel();
  }
}

async function open(source, signal) {
  url = source;
  const bytes = await readRange(0, 65535, signal);
  let cmafOk = false;
  try {
    init = parseCmafInitSegment(bytes);
    index = parseCmafSegmentIndex(bytes);
    if (!init.isEncrypted && init.sampleEntry === 'ec-3' && init.hasDecoderConfig &&
        init.timescale === RATE && index.timescale === RATE &&
        index.references.length && index.references.at(-1).byteRangeEnd < totalBytes) {
      cmafOk = true;
    }
  } catch { /* Fall back to classic MP4 moov/stbl ec-3 parsing. */ }

  if (cmafOk) {
    mode = 'cmaf';
    timescale = RATE;
    const last = index.references.at(-1);
    duration = last.ptsSamples + last.durationSamples - index.earliestPresentationTime;
  } else {
    const moov = await loadMoovBox(bytes, totalBytes, (s, e) => readRange(s, e, signal));
    mp4Track = parseClassicMp4Track(moov, 'ec-3');
    if (mp4Track.samples.at(-1).offset + mp4Track.samples.at(-1).size > totalBytes) {
      throw new Error('MP4 sample exceeds file bounds');
    }
    mode = 'mp4';
    timescale = mp4Track.timescale;
    duration = mp4Track.totalDurationSamples;
  }

  decoder = await loadOpenJocWasm(new URL('wasm/openjoc_wasm.wasm', import.meta.url), {
    renderer: 'binaural',
  }, { signal });
}

function fetchBatch(at, signal) {
  if (mode === 'cmaf') {
    const references = index.references;
    const first = references[at];
    if (!first) return null;
    let last = at;
    // Adjacent CMAF fragments share a Range request to amortize CDN latency.
    while (last + 1 < references.length &&
           references[last].ptsSamples + references[last].durationSamples - first.ptsSamples < 8 * RATE &&
           references[last + 1].byteRangeEnd - first.byteRangeStart < MAX_RANGE) {
      last++;
    }
    const start = first.byteRangeStart;
    return readRange(start, references[last].byteRangeEnd, signal)
      .then(bytes => ({ start, last, bytes }), error => ({ error }));
  }

  const samples = mp4Track.samples;
  const first = samples[at];
  if (!first) return null;
  let last = at;
  const minTimeSpan = 8 * timescale;
  while (last + 1 < samples.length &&
         samples[last + 1].offset === samples[last].offset + samples[last].size &&
         samples[last].ptsSamples + samples[last].durationSamples - first.ptsSamples < minTimeSpan &&
         samples[last + 1].offset + samples[last + 1].size - first.offset <= MAX_RANGE) {
    last++;
  }
  const start = first.offset;
  const end = samples[last].offset + samples[last].size - 1;
  return readRange(start, end, signal)
    .then(bytes => ({ start, last, bytes }), error => ({ error }));
}

function seek(seconds, signal) {
  decoder.reset();
  if (mode === 'cmaf') {
    const origin = index.earliestPresentationTime;
    target = origin + Math.min(duration - 1, Math.max(0, Math.round(seconds * RATE)));
    // Decode the frames before the seek point to rebuild the renderer's state.
    const before = target - Math.round(.16 * RATE);
    fragment = index.references.findIndex(ref => ref.ptsSamples + ref.durationSamples > before);
    if (fragment < 0) fragment = 0;
    firstPacket = true;
    batch = null;
    packets = [];
    packet = 0;
    pending = fetchBatch(fragment, signal);
    return;
  }

  const total48k = Math.round(duration * (RATE / timescale));
  target = Math.min(Math.max(0, total48k - 1), Math.max(0, Math.round(seconds * RATE)));
  const targetTrackPts = Math.round(seconds * timescale);
  const beforeTrackPts = Math.max(0, targetTrackPts - Math.round(.16 * timescale));
  mp4Sample = mp4Track.samples.findIndex(s => s.ptsSamples + s.durationSamples > beforeTrackPts);
  if (mp4Sample < 0) mp4Sample = 0;
  firstPacket = true;
  batch = null;
  pending = fetchBatch(mp4Sample, signal);
}

async function decodeNext(signal) {
  const chunks = [];
  let frames = 0;
  function collect(status) {
    if (status === -1) throw new Error(decoder.errorDetail() || 'OpenJOC decode failed');
    for (let output; (output = decoder.receivePcm());) {
      if (!verified) {
        const info = decoder.status();
        if (!info.objectCount || info.sampleRate !== RATE || info.outputChannels !== 2 ||
            info.renderer !== 'binaural') throw new Error('No supported JOC objects');
        verified = info.objectCount;
      }
      if (output.ptsSamples === null) throw new Error('Media output has no timestamp');
      const skip = Math.max(0, target - output.ptsSamples);
      if (skip * 2 < output.samples.length) {
        const samples = output.samples.subarray(skip * 2);
        chunks.push(samples);
        frames += samples.length / 2;
      }
    }
  }

  if (mode === 'cmaf') {
    while (frames < RATE / 2 && !signal.aborted) {
      if (packet >= packets.length) {
        if (fragment >= index.references.length) break;
        if (!batch || fragment > batch.last) {
          batch = await pending;
          if (batch.error) throw batch.error;
          pending = fetchBatch(batch.last + 1, signal);
        }
        const ref = index.references[fragment++];
        const bytes = batch.bytes.subarray(ref.byteRangeStart - batch.start, ref.byteRangeEnd + 1 - batch.start);
        packets = parseCmafFragment(bytes, init.trackId, init);
        packet = 0;
      }
      const sample = packets[packet++];
      if (sample.ptsSamples + sample.durationSamples <= target - .16 * RATE) continue;
      collect(decoder.pushPacket(sample.bytes, {
        ptsSamples: sample.ptsSamples, discontinuity: firstPacket, preroll: false,
      }));
      firstPacket = false;
    }
    const eof = fragment === index.references.length && packet >= packets.length;
    if (eof) {
      let status;
      do {
        status = decoder.flush();
        collect(status);
      } while (status !== 3);
    }
    return { chunks, eof };
  }

  const samples = mp4Track.samples;
  while (frames < RATE / 2 && !signal.aborted) {
    if (mp4Sample >= samples.length) break;
    if (!batch || mp4Sample > batch.last) {
      batch = await pending;
      if (batch.error) throw batch.error;
      pending = fetchBatch(batch.last + 1, signal);
    }
    const s = samples[mp4Sample++];
    const ptsSamples = Math.round(s.ptsSamples * (RATE / timescale));
    const bytes = batch.bytes.subarray(s.offset - batch.start, s.offset + s.size - batch.start);
    collect(decoder.pushPacket(bytes, {
      ptsSamples, discontinuity: firstPacket, preroll: false,
    }));
    firstPacket = false;
  }
  const eof = mp4Sample >= samples.length;
  if (eof) {
    let status;
    do {
      status = decoder.flush();
      collect(status);
    } while (status !== 3);
  }
  return { chunks, eof };
}

self.onmessage = ({ data }) => {
  if (data.type !== 'next') {
    generation = data.generation;
    controller?.abort();
    controller = new AbortController();
  }
  const signal = controller.signal;
  task = task.then(async () => {
    if (signal.aborted) return;
    if (data.type === 'open') await open(data.url, signal);
    if (data.type !== 'next') seek(data.position, signal);
    const { chunks, eof } = await decodeNext(signal);
    if (signal.aborted) return;
    const earliest = mode === 'cmaf' ? index.earliestPresentationTime : 0;
    const startSec = mode === 'cmaf' ? (target - earliest) / RATE : target / RATE;
    const totalSec = mode === 'cmaf' ? duration / RATE : duration / timescale;
    self.postMessage({
      generation: data.generation, chunks, eof, objects: verified,
      sampleRate: RATE, duration: totalSec, position: startSec,
    }, chunks.map(chunk => chunk.buffer));
  }).catch(() => {
    if (!signal.aborted) self.postMessage({ generation, error: true });
  });
};
