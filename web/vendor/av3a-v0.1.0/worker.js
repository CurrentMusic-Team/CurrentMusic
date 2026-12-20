import { loadMoovBox, parseClassicMp4Track } from './mp4-stbl.js';
import { loadAv3aWasm } from './wasm-bindings.js';

const MAX_RANGE = 4 * 1024 * 1024;
const SEEK_PREROLL_FRAMES = 4;

let url, runtime, decoder, track, totalBytes, timescale, duration;
let pcmRate = 44100;
let inputChannels = 0;
let currentSample = 0;
let targetTrackPts = 0;
let warmupRemaining = 0;
let controller, batch, pending;
let generation = 0;
let task = Promise.resolve();

async function readRange(start, end, signal) {
  if (end < start || end - start + 1 > MAX_RANGE) throw new Error('Invalid AV3A range');
  const response = await fetch(url, {
    headers: { Range: `bytes=${start}-${end}` },
    credentials: 'omit', redirect: 'error', referrerPolicy: 'no-referrer', signal,
  });
  try {
    const span = /^bytes (\d+)-(\d+)\/(\d+)$/.exec(response.headers.get('Content-Range') || '');
    const size = Number(span?.[3]);
    if (response.status !== 206 || !span || size > 256 * 1024 * 1024 ||
        Number(span[1]) !== start || Number(span[2]) !== Math.min(end, size - 1) ||
        (totalBytes && size !== totalBytes)) throw new Error('Invalid AV3A range response');
    const bytes = new Uint8Array(await response.arrayBuffer());
    if (bytes.length !== Number(span[2]) - start + 1) throw new Error('Incomplete AV3A range');
    totalBytes = size;
    return bytes;
  } finally {
    if (!response.bodyUsed) await response.body?.cancel();
  }
}

async function open(data, signal) {
  url = data.url;
  const wasmPromise = loadAv3aWasm(new URL('wasm/av3a_wasm.wasm?v=2', import.meta.url), {
    apiBase: data.apiBase,
    assetManifest: data.assetManifest,
    signal,
  });
  const headerBytes = await readRange(0, 65535, signal);
  const moov = await loadMoovBox(headerBytes, totalBytes, (s, e) => readRange(s, e, signal));
  track = parseClassicMp4Track(moov, 'av3a');
  if (track.samples.at(-1).offset + track.samples.at(-1).size > totalBytes) {
    throw new Error('AV3A sample exceeds file bounds');
  }
  timescale = track.timescale;
  duration = track.totalDurationSamples;
  runtime = await wasmPromise;
  decoder = runtime.createDecoder(data.renderMode === 'stereo' ? 'stereo' : 'binaural');
}

function fetchBatch(at, signal) {
  const samples = track.samples;
  const first = samples[at];
  if (!first) return null;
  let last = at;
  const span = 8 * timescale;
  while (last + 1 < samples.length &&
         samples[last + 1].offset === samples[last].offset + samples[last].size &&
         samples[last].ptsSamples + samples[last].durationSamples - first.ptsSamples < span &&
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
  targetTrackPts = Math.min(Math.max(0, duration - 1), Math.max(0, Math.round(seconds * timescale)));
  let hit = track.samples.findIndex(s => s.ptsSamples + s.durationSamples > targetTrackPts);
  if (hit < 0) hit = 0;
  const start = Math.max(0, hit - SEEK_PREROLL_FRAMES);
  currentSample = start;
  warmupRemaining = start > 0 ? 1 : 0;
  targetTrackPts = track.samples[hit].ptsSamples;
  batch = null;
  pending = fetchBatch(currentSample, signal);
}

async function decodeNext(signal) {
  const chunks = [];
  let frames = 0;
  const samples = track.samples;
  while (frames < pcmRate / 2 && !signal.aborted) {
    if (currentSample >= samples.length) break;
    if (!batch || currentSample > batch.last) {
      batch = await pending;
      if (batch.error) throw batch.error;
      pending = fetchBatch(batch.last + 1, signal);
    }
    const sample = samples[currentSample++];
    const frameBytes = batch.bytes.subarray(sample.offset - batch.start, sample.offset + sample.size - batch.start);
    const decoded = decoder.decodeFrame(frameBytes);
    if (decoded.sampleRate > 0) pcmRate = decoded.sampleRate;
    if (decoded.inputChannels > 0) inputChannels = decoded.inputChannels;
    if (warmupRemaining > 0) {
      warmupRemaining--;
      continue;
    }
    if (sample.ptsSamples + sample.durationSamples <= targetTrackPts) continue;
    chunks.push(decoded.samples);
    frames += decoded.samples.length / 2;
  }
  return { chunks, eof: currentSample >= samples.length };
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
    if (data.type === 'open') await open(data, signal);
    else if (data.type === 'mode' && runtime) {
      decoder?.destroy?.();
      decoder = runtime.createDecoder(data.renderMode === 'stereo' ? 'stereo' : 'binaural');
    }
    if (data.type !== 'next') seek(data.position, signal);
    const { chunks, eof } = await decodeNext(signal);
    if (signal.aborted) return;
    self.postMessage({
      generation: data.generation,
      chunks,
      eof,
      sampleRate: pcmRate,
      inputChannels,
      duration: duration / timescale,
      position: targetTrackPts / timescale,
    }, chunks.map(chunk => chunk.buffer));
  }).catch(() => {
    if (!signal.aborted) self.postMessage({ generation, error: true });
  });
};
