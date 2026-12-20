// Web-only playback of spatial audio streams (OpenJOC / AV3A) via Worker + AudioWorklet.
const DEFAULT_RATE = 48000;
const PREROLL_SEC = 4;
const LOOKAHEAD_SEC = 10;
const OPENJOC_ASSETS = 'openjoc-v0.2.1/';
// Minimal WASM module using i32x4.splat to probe browser SIMD128 support.
const WASM_SIMD_PROBE = new Uint8Array([
  0, 97, 115, 109, 1, 0, 0, 0, 1, 4, 1, 96, 0, 0, 3, 2, 1, 0, 10, 9, 1, 7, 0, 65, 0, 253, 17, 26, 11,
]);

let sharedContext = null;
let simdCache = null;
const loadedWorklets = new WeakMap();

export function supportsBinauralAudio() {
  return typeof window !== 'undefined' && !window.NativeApi && window.isSecureContext &&
    !!window.WebAssembly && !!window.Worker && !!window.AudioWorkletNode &&
    !!window.AudioContext && 'audioWorklet' in AudioContext.prototype;
}

export function supportsWasmSimd() {
  if (simdCache !== null) return simdCache;
  try {
    simdCache = typeof WebAssembly !== 'undefined' && typeof WebAssembly.validate === 'function' &&
      WebAssembly.validate(WASM_SIMD_PROBE);
  } catch {
    simdCache = false;
  }
  return simdCache;
}

function getSharedContext() {
  if (!sharedContext || sharedContext.state === 'closed') {
    sharedContext = new AudioContext({ latencyHint: 'playback' });
  }
  return sharedContext;
}

export function unlockSpatialAudio() {
  if (!supportsBinauralAudio()) return;
  try {
    const context = getSharedContext();
    if (context.state === 'suspended' || context.state === 'interrupted') {
      const pending = context.resume();
      if (pending?.catch) pending.catch(() => {});
    }
  } catch { /* Resume will be retried when play() runs. */ }
}

async function ensureWorkletModule(context, workletUrl) {
  let set = loadedWorklets.get(context);
  if (!set) {
    set = new Set();
    loadedWorklets.set(context, set);
  }
  const key = String(workletUrl);
  if (set.has(key)) return;
  await context.audioWorklet.addModule(workletUrl);
  set.add(key);
}

export class SpatialWorkletAudio extends EventTarget {
  paused = true;
  ended = false;
  seeking = false;
  readyState = 0;
  duration = NaN;
  defaultPlaybackRate = 1;
  error = null;
  generation = 0;
  origin = 0;
  played = 0;
  received = 0;
  eof = false;
  busy = false;
  rendering = false;
  disposed = false;
  _volume = 1;
  _muted = false;
  _rate = 1;
  playRequest = 0;

  constructor({
    assets = OPENJOC_ASSETS,
    workletFile = 'worklet.js',
    workerFile = 'worker.js',
    processorName = 'cm-binaural-output',
    sampleRate = DEFAULT_RATE,
    timeoutMs = 35000,
    openPayload = {},
  } = {}) {
    super();
    this.assets = assets;
    this.workletFile = workletFile;
    this.workerFile = workerFile;
    this.processorName = processorName;
    this.pcmRate = sampleRate;
    this.timeoutMs = timeoutMs;
    this.openPayload = openPayload;
    const context = this.context = getSharedContext();
    this.gain = context.createGain();
    try {
      this.sideAnalyser = context.createAnalyser();
      this.sideAnalyser.fftSize = 2048;
      this.sideAnalyser.minDecibels = -110;
      this.sideAnalyser.maxDecibels = -10;
      this.sideAnalyser.smoothingTimeConstant = 0.35;
      this.sideAnalyser.channelCount = 1;
      this.sideAnalyser.channelCountMode = 'explicit';
      this.sideInput = context.createGain();
      this.sideInput.channelCount = 2;
      this.sideInput.channelCountMode = 'explicit';
      this.sideInput.channelInterpretation = 'speakers';
      this.sideSplitter = context.createChannelSplitter(2);
      this.sideGainL = context.createGain();
      this.sideGainL.gain.value = 0.5;
      this.sideGainR = context.createGain();
      this.sideGainR.gain.value = -0.5;
      this.sideSink = context.createGain();
      this.sideSink.gain.value = 0;
      this.sideInput.connect(this.sideSplitter);
      this.sideSplitter.connect(this.sideGainL, 0);
      this.sideSplitter.connect(this.sideGainR, 1);
      this.sideGainL.connect(this.sideAnalyser);
      this.sideGainR.connect(this.sideAnalyser);
      this.sideAnalyser.connect(this.sideSink);
      this.sideSink.connect(context.destination);
    } catch {
      this.sideAnalyser = this.sideInput = this.sideSplitter = this.sideGainL = this.sideGainR = this.sideSink = null;
    }
    this.analyser = context.createAnalyser();
    this.analyser.fftSize = 2048;
    this.analyser.minDecibels = -110;
    this.analyser.maxDecibels = -10;
    this.analyser.smoothingTimeConstant = 0.35;
    this.analyser.connect(this.gain);
    this.gain.connect(context.destination);
    // Reused context may already be running; resume inside the click stack if suspended.
    this.unlocked = context.state === 'running' ? Promise.resolve() : context.resume();
    this.unlocked.catch(() => {});
    this.prepared = new Promise(resolve => { this.finishPrepare = resolve; });
  }

  get prerollFrames() { return PREROLL_SEC * this.pcmRate; }
  get lookaheadFrames() { return LOOKAHEAD_SEC * this.pcmRate; }

  prepare(url, position = 0) {
    this.src = url;
    this.currentSrc = url;
    this.timer = setTimeout(() => this.fail(), this.timeoutMs);
    this.loadDecoder(position).catch(() => this.fail());
    return this.prepared;
  }

  async loadDecoder(position) {
    const folder = new URL(this.assets, document.baseURI);
    await ensureWorkletModule(this.context, new URL(this.workletFile, folder));
    if (this.disposed || this.error) return;
    this.output = new AudioWorkletNode(this.context, this.processorName, {
      numberOfInputs: 0, outputChannelCount: [2],
    });
    this.output.connect(this.analyser);
    if (this.sideInput) {
      try { this.output.connect(this.sideInput); } catch { /* Optional side analysis */ }
    }
    this.output.port.onmessage = ({ data }) => this.onOutput(data);
    this.output.onprocessorerror = () => this.fail();
    this.worker = new Worker(new URL(this.workerFile, folder), { type: 'module' });
    this.worker.onmessage = ({ data }) => this.onDecode(data);
    this.worker.onerror = () => this.fail();
    this.reset(position, 'open');
  }

  reset(position, type) {
    this.origin = position;
    this.played = this.received = 0;
    this.eof = this.ended = this.rendering = false;
    this.busy = true;
    this.generation++;
    this.send({ type: 'reset', generation: this.generation, sampleRate: this.pcmRate });
    this.worker.postMessage({
      ...this.openPayload,
      type,
      url: this.src,
      position,
      generation: this.generation,
    });
    if (!this.paused) this.notify('waiting');
  }

  onDecode(data) {
    if (data.generation !== this.generation || this.error || this.disposed) return;
    if (data.error) { this.fail(); return; }
    this.busy = false;
    if (Number.isFinite(data.sampleRate) && data.sampleRate > 0 && data.sampleRate !== this.pcmRate) {
      this.pcmRate = data.sampleRate;
      this.send({ type: 'format', sampleRate: this.pcmRate });
    }
    this.origin = data.position;
    this.duration = data.duration;
    this.eof = data.eof;
    const chunks = data.chunks;
    this.received += chunks.reduce((sum, chunk) => sum + chunk.length / 2, 0);
    this.output.port.postMessage({ type: 'queue', chunks, eof: this.eof }, chunks.map(chunk => chunk.buffer));
    if (this.eof && this.received === 0) { this.fail(); return; }
    if (this.eof && this.received === this.played && !this.rendering && !this.paused) {
      this.finishPlayback();
      return;
    }
    if (this.received - this.played >= this.prerollFrames || this.eof) {
      if (!this.readyState) {
        this.readyState = 4;
        this.unlocked.then(() => {
          clearTimeout(this.timer);
          this.finishPrepare(true);
        }, () => this.fail());
      }
      if (this.seeking) {
        this.seeking = false;
        this.notify('seeked');
        this.notify('timeupdate');
      }
      this.runOutput();
    }
    this.notify('progress');
    this.pump();
  }

  onOutput(data) {
    if (data.generation !== this.generation || this.error || this.disposed) return;
    if (data.played > this.played) {
      this.played = data.played;
      this.notify('timeupdate');
    }
    if (data.empty && data.played >= this.received) {
      this.rendering = false;
      if (data.eof) {
        this.finishPlayback();
        return;
      }
      if (!this.paused) this.notify('waiting');
    } else if (data.empty) {
      // More PCM was already posted while the worklet reported an empty queue.
      this.rendering = false;
      this.runOutput();
    }
    this.pump();
  }

  finishPlayback() {
    this.ended = this.paused = true;
    this.notify('ended');
  }

  pump() {
    if (this.eof || this.busy || this.error || this.disposed ||
        this.received - this.played >= this.lookaheadFrames) return;
    this.busy = true;
    this.worker.postMessage({ type: 'next', generation: this.generation });
  }

  runOutput() {
    if (this.paused || this.rendering || this.seeking || this.error || this.disposed) return;
    const available = this.received - this.played;
    if (available < this.prerollFrames && !(this.eof && available > 0)) return;
    this.rendering = true;
    this.send({ type: 'run', value: true });
    this.notify('playing');
  }

  send(message) { this.output?.port.postMessage(message); }
  notify(type) { this.dispatchEvent(new Event(type)); }

  get currentTime() { return Math.min(this.duration || Infinity, this.origin + this.played / this.pcmRate); }
  set currentTime(seconds) {
    if (!this.worker || this.error || !Number.isFinite(seconds)) return;
    this.notify('seeking');
    this.seeking = true;
    this.reset(Math.max(0, Math.min(seconds, this.duration)), 'seek');
  }

  // Align the prepared stream to the position reached during seamless quality swap.
  align(seconds) {
    const frames = Math.round((seconds - this.origin) * this.pcmRate);
    if (frames >= 0 && frames < this.received && (this.eof || this.received - frames >= this.pcmRate / 2)) {
      this.played = frames;
      this.send({ type: 'skip', frames });
      this.pump();
    } else {
      this.currentTime = seconds;
    }
  }

  get buffered() {
    const start = this.origin;
    const end = Math.min(this.duration, start + this.received / this.pcmRate);
    return { length: end > start ? 1 : 0, start: () => start, end: () => end };
  }

  get volume() { return this._volume; }
  set volume(value) { this._volume = value; this.gain.gain.value = this.muted ? 0 : value; }
  get muted() { return this._muted; }
  set muted(value) { this._muted = value; this.volume = this._volume; }
  get playbackRate() { return this._rate; }
  set playbackRate(value) {
    this._rate = value;
    this.send({ type: 'rate', value });
    this.notify('ratechange');
  }

  async play() {
    if (this.error || this.disposed) throw new Error('Spatial WASM playback unavailable');
    const request = ++this.playRequest;
    await this.context.resume();
    if (!this.paused || this.disposed || this.error || request !== this.playRequest) return;
    if (this.ended) this.currentTime = 0;
    this.paused = false;
    this.notify('play');
    this.runOutput();
    if (!this.rendering) this.notify('waiting');
  }

  pause() {
    this.playRequest++;
    if (this.paused) return;
    this.paused = true;
    this.rendering = false;
    this.send({ type: 'run', value: false });
    this.notify('pause');
  }

  fail() {
    if (this.error || this.disposed) return;
    clearTimeout(this.timer);
    this.error = { code: 3 };
    this.finishPrepare(false);
    this.worker?.terminate();
    this.send({ type: 'run', value: false });
    this.notify('error');
  }

  dispose() {
    this.disposed = true;
    clearTimeout(this.timer);
    this.finishPrepare(false);
    this.worker?.terminate();
    this.output?.port.close();
    this.output?.disconnect();
    this.gain?.disconnect();
    this.analyser?.disconnect();
    for (const node of [this.sideInput, this.sideSplitter, this.sideGainL, this.sideGainR, this.sideAnalyser, this.sideSink]) {
      try { node?.disconnect(); } catch { /* ignore */ }
    }
    this.sideAnalyser = this.sideInput = this.sideSplitter = this.sideGainL = this.sideGainR = this.sideSink = null;
  }
}

export class BinauralAudio extends SpatialWorkletAudio {
  constructor() {
    super({ assets: OPENJOC_ASSETS, processorName: 'cm-binaural-output', sampleRate: DEFAULT_RATE });
  }
}
