import React, {useEffect, useRef, useState} from 'react';
import {
  Linking,
  NativeModules,
  SafeAreaView,
  ScrollView,
  Text,
  View,
} from 'react-native';
import {initLlama, LlamaContext} from 'llama.rn';

const SHARED = '/sdcard/Download/llama-bench-models';
const PROMPT = 'Explain photosynthesis in one paragraph.';
const IMAGE = `${SHARED}/mirage-overview.png`;

// One tool schema so Needle actually decodes a tool call (with tools=[] it returns
// an empty call with decode_tps=0).
const NEEDLE_TOOLS = JSON.stringify([
  {
    name: 'answer',
    description: 'Answer the user question in one paragraph',
    parameters: {
      type: 'object',
      properties: {
        text: {type: 'string', description: 'the answer text'},
      },
      required: ['text'],
    },
  },
]);

const MODELS: Record<string, {file: string; kind: string}> = {
  qwen: {file: 'qwen3.5-0.8b-q4_0.gguf', kind: 'llama'},
  lfm: {file: 'lfm2.5-vl-450m-q4_0.gguf', kind: 'llama'},
  needle: {file: 'needle3.cact', kind: 'cactus'},
  mirage: {file: 'mirage.cact', kind: 'cactus'},
};

const sleep = (ms: number) => new Promise(r => setTimeout(r, ms));

function parseQuery(url: string): Record<string, string> {
  const q: Record<string, string> = {};
  const i = url.indexOf('?');
  if (i < 0) return q;
  url
    .slice(i + 1)
    .split('&')
    .forEach(part => {
      const kv = part.split('=');
      if (kv[0]) q[decodeURIComponent(kv[0])] = decodeURIComponent(kv[1] ?? '');
    });
  return q;
}

// Benchmark orchestration driven by deeplink:
//   bgresearch://run?src=llama|cactus|control&model=qwen|lfm|needle|mirage|none&cond=fg|bg&fgs=1|0&run=<id>&iters=3
async function runSequence(cfg: Record<string, string>, say: (s: string) => void) {
  const io = NativeModules.BenchIo;
  const bg = NativeModules.BgService;
  const cactus = NativeModules.CactusNativeBridge;

  const runId = cfg.run || `r${Date.now()}`;
  const src = cfg.src || 'control';
  const model = cfg.model || 'none';
  const cond = cfg.cond || 'fg';
  const fgs = cfg.fgs === '1';
  const iters = parseInt(cfg.iters || '3', 10);

  const readyFile = `${SHARED}/bgres-${runId}.ready`;
  const trigFile = `${SHARED}/bgres-${runId}.trigger`;
  const doneFile = `${SHARED}/bgres-${runId}.done`;
  const resFile = `${SHARED}/bgres-${runId}.json`;

  await io.delete(readyFile);
  await io.delete(trigFile);
  await io.delete(doneFile);

  const out: any = {
    app: 'bg-research',
    run: runId,
    src,
    model,
    cond,
    fgs,
    iters,
    startedAt: Date.now(),
  };
  out.device = JSON.parse(await io.deviceInfo());
  out.storage = JSON.parse(await io.storageInfo());

  if (fgs) {
    await bg.start();
    out.fgsStarted = true;
    say('FGS started');
  }

  // ---- load model ----
  let llamaCtx: LlamaContext | null = null;
  let modelPath: string | null = null;
  const tLoad0 = Date.now();
  try {
    if (src === 'llama') {
      modelPath = `${SHARED}/${MODELS[model].file}`;
      llamaCtx = await initLlama({
        model: modelPath,
        n_ctx: 2048,
        n_batch: 512,
        n_ubatch: 512,
        n_threads: 4,
        n_gpu_layers: 0,
        use_mmap: true,
      });
      out.llamaLoaded = true;
    } else if (src === 'cactus') {
      modelPath = `${SHARED}/${MODELS[model].file}`;
      out.cactusLoadRc = await cactus.loadModel(modelPath);
      out.cactusModels = await cactus.models();
      if (model === 'needle') {
        out.cactusInitRc = await cactus.init('You are a helpful assistant.', NEEDLE_TOOLS, '');
      }
    }
  } catch (e: any) {
    out.loadError = String(e?.message ?? e);
    say('load error: ' + out.loadError);
  }
  out.loadMs = Date.now() - tLoad0;

  out.modelBytes = modelPath ? await io.fileSize(modelPath) : 0;
  out.storageAfterLoad = JSON.parse(await io.storageInfo());
  out.pssAfterLoadKb = JSON.parse(await io.memInfo()).totalPssKb;

  // ---- READY marker (host can now press HOME etc.) ----
  out.timeline = {readyAt: Date.now()};
  await io.writeText(
    readyFile,
    JSON.stringify({
      run: runId,
      src,
      model,
      cond,
      fgs,
      readyAt: Date.now(),
      state: 'ready',
    }),
  );
  say('READY ' + runId);
  console.log(
    'BGR_READY ' + JSON.stringify({run: runId, src, model, cond, fgs}),
  );

  // ---- wait trigger ----
  const got = await io.waitForFile(trigFile, 600000);
  if (!got) {
    out.error = 'trigger timeout';
    await io.writeText(resFile, JSON.stringify(out, null, 2));
    await io.writeText(doneFile, 'done');
    say('trigger timeout');
    return;
  }
  out.timeline.triggerAt = Date.now();

  const runs: any[] = [];
  for (let i = 0; i < iters; i++) {
    const memBefore = JSON.parse(await io.memInfo());
    const cpu0 = await io.cpuTimeMs();
    const t0 = Date.now();
    let rec: any = {
      run: i,
      pssBeforeKb: memBefore.totalPssKb,
    };
    try {
      if (src === 'llama' && llamaCtx) {
        const res = await llamaCtx.completion({
          prompt: PROMPT,
          n_predict: 128,
          temperature: 0,
        });
        const wall = Date.now() - t0;
        const cpu1 = await io.cpuTimeMs();
        const memAfter = JSON.parse(await io.memInfo());
        rec = {
          ...rec,
          wallMs: wall,
          cpuMs: cpu1 - cpu0,
          pssAfterKb: memAfter.totalPssKb,
          promptN: res.timings?.prompt_n,
          promptMs: res.timings?.prompt_ms,
          promptPerSec: res.timings?.prompt_per_second,
          predN: res.timings?.predicted_n,
          predMs: res.timings?.predicted_ms,
          predPerSec: res.timings?.predicted_per_second,
          textPreview: (res.text || '').slice(0, 160),
        };
      } else if (src === 'cactus' && model === 'needle') {
        await cactus.reset();
        const outStr = await cactus.complete(PROMPT, 128);
        const wall = Date.now() - t0;
        const cpu1 = await io.cpuTimeMs();
        const memAfter = JSON.parse(await io.memInfo());
        let parsed: any = null;
        try {
          parsed = JSON.parse(outStr);
        } catch (e) {}
        rec = {
          ...rec,
          wallMs: wall,
          cpuMs: cpu1 - cpu0,
          pssAfterKb: memAfter.totalPssKb,
          decodeTps: parsed?.decode_tps,
          prefillTps: parsed?.prefill_tps,
          type: parsed?.type,
          success: parsed?.success,
          confidence: parsed?.confidence,
          responsePreview: parsed
            ? JSON.stringify(parsed).slice(0, 300)
            : String(outStr).slice(0, 300),
        };
      } else if (src === 'cactus' && model === 'mirage') {
        const outStr = await cactus.describe(
          IMAGE,
          256,
          '{"sections":["objects","text"]}',
          'en',
        );
        const wall = Date.now() - t0;
        const cpu1 = await io.cpuTimeMs();
        const memAfter = JSON.parse(await io.memInfo());
        let parsed: any = null;
        try {
          parsed = JSON.parse(outStr);
        } catch (e) {}
        rec = {
          ...rec,
          wallMs: wall,
          cpuMs: cpu1 - cpu0,
          pssAfterKb: memAfter.totalPssKb,
          decodeTps: parsed?.decode_tps,
          prefillTps: parsed?.prefill_tps,
          responsePreview: parsed
            ? JSON.stringify(parsed).slice(0, 400)
            : String(outStr).slice(0, 400),
        };
      } else {
        // control: idle window, no LLM.
        // NOTE: JS setTimeout is paused by RN's JavaTimerManager while the host activity is
        // paused (background), so wait on the native side instead.
        await io.waitForFile(`${SHARED}/__never__-${runId}-${i}`, 5000);
        const wall = Date.now() - t0;
        const cpu1 = await io.cpuTimeMs();
        const memAfter = JSON.parse(await io.memInfo());
        rec = {
          ...rec,
          wallMs: wall,
          cpuMs: cpu1 - cpu0,
          pssAfterKb: memAfter.totalPssKb,
        };
      }
    } catch (e: any) {
      rec.error = String(e?.message ?? e);
      rec.wallMs = Date.now() - t0;
    }
    runs.push(rec);
    say(`iter ${i + 1}/${iters} done`);
  }
  out.runs = runs;
  out.timeline.doneAt = Date.now();

  // aggregate
  const tgs = runs
    .map(r => r.predPerSec ?? r.decodeTps)
    .filter((x: any) => typeof x === 'number' && x > 0);
  const pps = runs
    .map(r => r.promptPerSec ?? r.prefillTps)
    .filter((x: any) => typeof x === 'number' && x > 0);
  const wallSum = runs.reduce((a, r) => a + (r.wallMs || 0), 0);
  const cpuSum = runs.reduce((a, r) => a + (r.cpuMs || 0), 0);
  out.tgAvg = tgs.length ? tgs.reduce((a: number, b: number) => a + b, 0) / tgs.length : null;
  out.ppAvg = pps.length ? pps.reduce((a: number, b: number) => a + b, 0) / pps.length : null;
  out.wallMsAvg = runs.length ? wallSum / runs.length : 0;
  out.cpuPctOfCore = wallSum > 0 ? (cpuSum / wallSum) * 100 : 0;
  out.peakPssKb = Math.max(
    out.pssAfterLoadKb || 0,
    ...runs.map(r => r.pssAfterKb || 0),
  );

  await io.writeText(resFile, JSON.stringify(out, null, 2));
  await io.writeText(doneFile, 'done');
  console.log(
    'BGR_DONE ' +
      JSON.stringify({
        run: runId,
        src,
        model,
        cond,
        fgs,
        tgAvg: out.tgAvg,
        ppAvg: out.ppAvg,
        peakPssKb: out.peakPssKb,
        cpuPctOfCore: out.cpuPctOfCore,
      }),
  );
  say(`DONE tg=${out.tgAvg}`);
}

export default function App() {
  const [status, setStatus] = useState('idle');
  const [lines, setLines] = useState<string[]>([]);
  const started = useRef(false);
  const say = (s: string) => {
    setStatus(s);
    setLines(l => [...l, `${new Date().toISOString().slice(11, 19)} ${s}`]);
    console.log('BGR ' + s);
  };

  useEffect(() => {
    (async () => {
      const url = await Linking.getInitialURL();
      console.log('BGR initialURL=' + url);
      if (!url || url.indexOf('bgresearch://run') !== 0 || started.current) return;
      started.current = true;
      const cfg = parseQuery(url);
      say(`start src=${cfg.src} model=${cfg.model} cond=${cfg.cond} fgs=${cfg.fgs}`);
      try {
        await runSequence(cfg, say);
      } catch (e: any) {
        say('FATAL ' + String(e?.message ?? e));
      }
    })();
  }, []);

  return (
    <SafeAreaView style={{flex: 1, padding: 12}}>
      <Text style={{fontWeight: 'bold'}}>BG Research (llama.rn + Cactus)</Text>
      <Text style={{marginVertical: 8}}>{status}</Text>
      <ScrollView>
        {lines.map((l, i) => (
          <Text key={i} style={{fontSize: 11}}>
            {l}
          </Text>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}
