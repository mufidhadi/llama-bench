#!/usr/bin/env python3
"""Summarize research/results/bgres-*.json into markdown tables."""
import glob
import json
import os
import sys


def norm(d):
    src = d.get("src", "?")
    model = d.get("model", "?")
    if src == "control":
        cfg = "control (no LLM)"
    elif src == "llama":
        cfg = {"qwen": "llama.rn + Qwen3.5 0.8B", "lfm": "llama.rn + LFM2.5-VL 450M"}.get(model, model)
    elif src == "cactus":
        cfg = {"needle": "Cactus Needle 3", "mirage": "Cactus Mirage"}.get(model, model)
    else:
        cfg = f"{src}/{model}"
    return cfg


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else "research/results"
    rows = []
    for f in sorted(glob.glob(os.path.join(folder, "bgres-*.json"))):
        d = json.load(open(f))
        dev = d.get("device", {}).get("model", "?")
        cond = d.get("cond", "?")
        fgs = d.get("fgs")
        suffix = ""
        if d.get("suffix") or "nofgs" in f:
            suffix = " (no-FGS)"
        err = d.get("error")
        tg = d.get("tgAvg")
        pp = d.get("ppAvg")
        wall = d.get("wallMsAvg")
        pss = d.get("peakPssKb")
        cpu = d.get("cpuPctOfCore")
        host = d.get("host", {})
        hcpu = host.get("cpu_pct_avg_of_core")
        hrss = host.get("rss_peak_kb")
        mb = d.get("modelBytes") or 0
        st = d.get("storageAfterLoad") or d.get("storage") or {}
        apk = st.get("apkBytes") or 0
        data = (st.get("filesDirBytes") or 0) + (st.get("cacheDirBytes") or 0)
        rows.append(
            {
                "file": os.path.basename(f),
                "dev": dev,
                "cfg": norm(d),
                "cond": cond + suffix,
                "tg": tg,
                "pp": pp,
                "wall": wall,
                "pss_mb": round(pss / 1024.0, 1) if pss else None,
                "cpu": round(cpu, 1) if cpu is not None else None,
                "host_cpu": round(hcpu, 1) if hcpu is not None else None,
                "host_rss_mb": round(hrss / 1024.0, 1) if hrss else None,
                "model_mb": round(mb / 1e6, 1) if mb else None,
                "apk_mb": round(apk / 1e6, 1) if apk else None,
                "data_mb": round(data / 1e6, 1) if data else None,
                "err": err,
            }
        )

    print("| Device | Config | Cond | TG t/s | PP t/s | wall ms | RAM PSS MB | CPU % core | Model MB | APK MB | data MB |")
    print("|---|---|---|---|---|---|---|---|---|---|---|")
    for r in rows:
        tg = f"{r['tg']:.2f}" if isinstance(r["tg"], (int, float)) else ("n/a" if not r["err"] else "-")
        pp = f"{r['pp']:.1f}" if isinstance(r["pp"], (int, float)) else "-"
        wall = f"{r['wall']:.0f}" if isinstance(r["wall"], (int, float)) else "-"
        print(
            f"| {r['dev']} | {r['cfg']} | {r['cond']} | {tg} | {pp} | {wall} | "
            f"{r['pss_mb'] if r['pss_mb'] is not None else '-'} | "
            f"{r['cpu'] if r['cpu'] is not None else '-'} | "
            f"{r['model_mb'] if r['model_mb'] is not None else '-'} | "
            f"{r['apk_mb'] if r['apk_mb'] is not None else '-'} | "
            f"{r['data_mb'] if r['data_mb'] is not None else '-'} |"
        )
    print()
    print("Files:", len(rows))
    for r in rows:
        if r["err"]:
            print("ERR", r["file"], r["err"])


if __name__ == "__main__":
    main()
