import React, {useEffect, useRef, useState} from 'react';
import {Button, Linking, SafeAreaView, ScrollView, Text, TextInput, View} from 'react-native';
import {initLlama, LlamaContext} from 'llama.rn';

const SHARED_DIR = '/sdcard/Download/llama-bench-models';
const PROMPT = 'Explain photosynthesis in one paragraph.';
const MODELS = [
  {
    id: 'qwen3.5-0.8b-q4_0',
    label: 'Qwen3.5 0.8B',
    file: 'qwen3.5-0.8b-q4_0.gguf',
    thinking: true,
    vision: true,
  },
  {
    id: 'lfm2.5-vl-450m-q4_0',
    label: 'LFM2.5-VL 450M',
    file: 'lfm2.5-vl-450m-q4_0.gguf',
    thinking: false,
    vision: true,
  },
];

export default function App() {
  const [modelId, setModelId] = useState(MODELS[0].id);
  const [status, setStatus] = useState('idle');
  const [log, setLog] = useState<string[]>([]);
  const [input, setInput] = useState('');
  const [thinking, setThinking] = useState(true);
  const [ctx, setCtx] = useState<LlamaContext | null>(null);

  const model = MODELS.find(m => m.id === modelId)!;
  const ctxRef = useRef<LlamaContext | null>(null);
  const autoDone = useRef(false);

  async function loadById(id: string) {
    const m = MODELS.find(x => x.id === id)!;
    setStatus('loading…');
    const candidates = [
      `${SHARED_DIR}/${m.file}`,
      `/data/user/0/com.llamabench.rn/files/${m.file}`,
    ];
    let lastErr: any = null;
    for (const p of candidates) {
      try {
        const context = await initLlama({
          model: p,
          n_ctx: 2048,
          n_batch: 512,
          n_ubatch: 512,
          n_threads: 4,
          n_gpu_layers: 0,
          use_mmap: true,
        });
        ctxRef.current = context;
        setCtx(context);
        setStatus(`ready: ${id} (cpu, ctx 2048)`);
        return context;
      } catch (e) {
        lastErr = e;
      }
    }
    throw lastErr;
  }

  async function load() {
    try {
      await loadById(modelId);
    } catch (e: any) {
      setStatus(`load failed: ${e?.message}`);
    }
  }

  // Headless autobench via: am start -d "llamabench://bench?model=<id>"
  useEffect(() => {
    (async () => {
      const url = await Linking.getInitialURL();
      console.log('LlamaBench initialURL=' + url);
      if (!url || url.indexOf('llamabench://bench') !== 0 || autoDone.current) return;
      autoDone.current = true;
      const m = /[?&]model=([^&]+)/.exec(url);
      const id = (m && decodeURIComponent(m[1])) || MODELS[0].id;
      setModelId(id);
      try {
        setStatus(`autobench loading ${id}…`);
        const context = await loadById(id);
        setStatus('benchmarking…');
        const res = await context.completion({prompt: PROMPT, n_predict: 128, temperature: 0});
        const out = {
          app: 'rn-bench', model: id,
          promptTokens: res.timings?.prompt_n ?? 0,
          genTokens: res.timings?.predicted_n ?? 0,
          promptMs: res.timings?.prompt_ms ?? 0,
          predictedMs: res.timings?.predicted_ms ?? 0,
          pp: res.timings?.prompt_per_second ?? 0,
          tg: res.timings?.predicted_per_second ?? 0,
          backend: 'cpu', ctx: 2048, shared: true,
          modelPath: `${SHARED_DIR}/${MODELS.find(x => x.id === id)!.file}`,
        };
        console.log('LlamaBench ' + JSON.stringify(out));
        setStatus(`bench done PP=${Number(out.pp).toFixed(1)} TG=${Number(out.tg).toFixed(1)}`);
      } catch (e: any) {
        setStatus(`autobench failed: ${e?.message}`);
      }
    })();
  }, []);

  async function send() {
    if (!ctx || !input.trim()) return;
    const text = input;
    setInput('');
    setLog(l => [...l, `USER: ${text}`]);
    try {
      const res = await ctx.completion({
        messages: [
          {role: 'system', content: 'You are a helpful assistant.'},
          {role: 'user', content: text},
        ],
        n_predict: 256,
        temperature: 0.7,
        jinja: true,
        enable_thinking: model.thinking ? thinking : false,
      });
      setLog(l => [...l, `AI: ${res.text.trim()}`]);
    } catch (e: any) {
      setLog(l => [...l, `ERR: ${e?.message}`]);
    }
  }

  async function benchmark() {
    if (!ctx) return;
    try {
      setStatus('benchmarking…');
      const t0 = Date.now();
      const res = await ctx.completion({
        prompt: PROMPT,
        n_predict: 128,
        temperature: 0,
      });
      const totalMs = Date.now() - t0;
      const pp = res.timings?.prompt_per_second ?? 0;
      const tg = res.timings?.predicted_per_second ?? 0;
      setStatus(`bench done PP=${pp.toFixed(1)} TG=${tg.toFixed(1)} total=${totalMs}ms`);
    } catch (e: any) {
      setStatus(`bench failed: ${e?.message}`);
    }
  }

  return (
    <SafeAreaView style={{flex: 1, padding: 12}}>
      <Text style={{fontWeight: 'bold'}}>LlamaBench RN (llama.rn)</Text>
      <Text>{status}</Text>
      <Text>Shared: {SHARED_DIR} (download model via adb/DLS luar dulu)</Text>
      <View style={{flexDirection: 'row', marginVertical: 8}}>
        {MODELS.map(m => (
          <Button
            key={m.id}
            title={m.label}
            onPress={() => setModelId(m.id)}
          />
        ))}
      </View>
      <View style={{flexDirection: 'row'}}>
        <Button title="Load" onPress={load} />
        <Button title="Benchmark" onPress={benchmark} />
      </View>
      {model.thinking && (
        <Button
          title={thinking ? 'thinking: ON' : 'thinking: OFF'}
          onPress={() => setThinking(v => !v)}
        />
      )}
      {model.vision && <Text>Image: gunakan picker native (todo wiring mmproj)</Text>}
      <TextInput
        value={input}
        onChangeText={setInput}
        placeholder="chat…"
        style={{borderWidth: 1, marginVertical: 8, padding: 8}}
      />
      <Button title="Send" onPress={send} />
      <ScrollView style={{marginTop: 8}}>
        {log.map((l, i) => (
          <Text key={i}>{l}</Text>
        ))}
      </ScrollView>
    </SafeAreaView>
  );
}
