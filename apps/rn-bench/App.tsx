import React, {useState} from 'react';
import {Button, SafeAreaView, ScrollView, Text, TextInput, View} from 'react-native';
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

  async function load() {
    try {
      setStatus('loading…');
      const context = await initLlama({
        model: `${SHARED_DIR}/${model.file}`,
        n_ctx: 2048,
        n_batch: 512,
        n_ubatch: 512,
        n_threads: 4,
        n_gpu_layers: 0,
        use_mmap: true,
      });
      setCtx(context);
      setStatus(`ready: ${modelId} (cpu, ctx 2048)`);
    } catch (e: any) {
      setStatus(`load failed: ${e?.message}`);
    }
  }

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
