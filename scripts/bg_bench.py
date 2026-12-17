#!/usr/bin/env python3
"""Host-side orchestrator + resource sampler for the BG Research app.

Usage:
  python3 scripts/bg_bench.py <serial> <src> <model> <cond> [--fgs 1|0] [--iters 3] [--run ID]

src:   llama | cactus | control
model: qwen | lfm | needle | mirage | none
cond:  fg | bg

Flow:
  1. force-stop app, clear old marker files
  2. `am start -a VIEW -d 'bgresearch://run?...'`
  3. wait for `.ready` marker in shared dir (model loaded)
  4. if cond == bg: press HOME
  5. create `.trigger` file
  6. sample /proc/<pid>/stat (CPU jiffies) and /proc/<pid>/status (VmRSS) until `.done`
  7. pull result JSON + merge host samples into host results dir
"""
import argparse
import json
import os
import subprocess
import sys
import time

PKG = "com.llamabench.bgresearch"
SHARED = "/sdcard/Download/llama-bench-models"


def adb(serial, *args, timeout=30, check=False):
    cmd = ["adb", "-s", serial, *args]
    try:
        r = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
        if check and r.returncode != 0:
            raise RuntimeError(f"adb failed: {' '.join(args)}\n{r.stderr}")
        return r.stdout.strip(), r.returncode
    except subprocess.TimeoutExpired:
        return "", 124


def shell(serial, cmd, timeout=30):
    out, _ = adb(serial, "shell", cmd, timeout=timeout)
    return out


def file_exists(serial, path):
    out = shell(serial, f"[ -f '{path}' ] && echo 1 || echo 0")
    return out.strip().endswith("1")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("serial")
    ap.add_argument("src", choices=["llama", "cactus", "control"])
    ap.add_argument("model")
    ap.add_argument("cond", choices=["fg", "bg"])
    ap.add_argument("--fgs", default="1", choices=["1", "0"])
    ap.add_argument("--iters", default="3")
    ap.add_argument("--run", default="")
    ap.add_argument("--outdir", default="research/results")
    ap.add_argument("--warmup", default="2", help="seconds to wait before sampling after trigger")
    ap.add_argument("--timeout", default="600", help="max seconds to wait for .done")
    ap.add_argument("--suffix", default="", help="suffix for output filename (e.g. nofgs)")
    ap.add_argument("--pre-delay", type=float, default=2.0, help="seconds between HOME and trigger")
    args = ap.parse_args()

    serial = args.serial
    run = args.run or f"{int(time.time())}"
    ready = f"{SHARED}/bgres-{run}.ready"
    trig = f"{SHARED}/bgres-{run}.trigger"
    done = f"{SHARED}/bgres-{run}.done"
    resf = f"{SHARED}/bgres-{run}.json"

    for p in (ready, trig, done, resf):
        shell(serial, f"rm -f '{p}'")
    shell(serial, f"am force-stop {PKG}")
    time.sleep(1)

    url = (
        f"bgresearch://run?src={args.src}&model={args.model}&cond={args.cond}"
        f"&fgs={args.fgs}&run={run}&iters={args.iters}"
    )
    out = shell(serial, f"am start -a android.intent.action.VIEW -d '{url}' {PKG}/.MainActivity")
    print("start:", out.splitlines()[-1] if out else "")

    # wait ready
    t0 = time.time()
    while time.time() - t0 < 120:
        if file_exists(serial, ready):
            break
        time.sleep(0.5)
    else:
        print("TIMEOUT waiting ready; logcat tail:")
        print(shell(serial, "logcat -d -t 80 | grep -E 'BGR|Cactus|ReactNativeJS' | tail -20"))
        sys.exit(2)
    print(f"READY after {time.time()-t0:.1f}s")
    ready_txt = shell(serial, f"cat '{ready}'")
    print("ready:", ready_txt[:300])

    pid = shell(serial, f"pidof {PKG}").strip().split()[-1] if shell(serial, f"pidof {PKG}").strip() else ""
    print("pid:", pid)

    if args.cond == "bg":
        shell(serial, "input keyevent KEYCODE_HOME")
        time.sleep(args.pre_delay)
        # confirm app is not the top resumed activity
        top = shell(serial, "dumpsys activity activities | grep -m1 'topResumedActivity' || true")
        print("top after HOME:", top[:120])

    # CPU clock ticks per second (usually 100)
    try:
        clk = int(shell(serial, "getconf CLK_TCK 2>/dev/null || echo 100").strip() or "100")
    except ValueError:
        clk = 100

    def read_proc():
        if not pid:
            return None
        raw = shell(serial, f"cat /proc/{pid}/stat 2>/dev/null; echo '---'; cat /proc/{pid}/status 2>/dev/null | grep -E 'VmRSS|VmHWM'")
        if "---" not in raw:
            return None
        stat, rest = raw.split("---", 1)
        try:
            rp = stat.rfind(")")
            fields = stat[rp + 2:].split()
            utime = int(fields[11])
            stime = int(fields[12])
            rss_kb = None
            hwm_kb = None
            for line in rest.splitlines():
                if line.startswith("VmRSS:"):
                    rss_kb = int(line.split()[1])
                if line.startswith("VmHWM:"):
                    hwm_kb = int(line.split()[1])
            return {"utime": utime, "stime": stime, "rss_kb": rss_kb, "hwm_kb": hwm_kb, "t": time.time()}
        except Exception as e:
            return None

    # create trigger
    shell(serial, f"echo go > '{trig}'")
    print("triggered")

    samples = []
    t_start = time.time()
    deadline = t_start + float(args.timeout)
    done_seen = False
    while time.time() < deadline:
        s = read_proc()
        if s:
            samples.append(s)
        if file_exists(serial, done):
            done_seen = True
            break
        time.sleep(0.5)
    # take a few more post samples
    time.sleep(1)

    elapsed = time.time() - t_start
    raw = shell(serial, f"cat '{resf}'")
    os.makedirs(args.outdir, exist_ok=True)
    hostname = shell(serial, "getprop ro.product.model").strip().replace(" ", "_")
    sfx = f"-{args.suffix}" if args.suffix else ""
    outpath = os.path.join(args.outdir, f"bgres-{hostname}-{args.src}-{args.model}-{args.cond}{sfx}.json")

    if not raw or not raw.startswith("{"):
        print("no result json; done:", done_seen, "elapsed", round(elapsed, 1))
        print(shell(serial, "logcat -d -t 100 | grep -E 'BGR|Cactus' | tail -30"))
        # still save host-side evidence (stall detection for no-FGS background test)
        os.makedirs(args.outdir, exist_ok=True)
        evidence = {
            "app": "bg-research",
            "src": args.src,
            "model": args.model,
            "cond": args.cond,
            "fgs": args.fgs == "1",
            "run": run,
            "error": "no result json within timeout",
            "host": {
                "serial": serial,
                "elapsed_s": round(elapsed, 1),
                "sample_count": len(samples),
                "samples": samples[:10] + ([] if len(samples) <= 20 else samples[-5:]),
            },
        }
        with open(outpath, "w") as f:
            json.dump(evidence, f, indent=2)
        print("saved stall evidence:", outpath)
        sys.exit(3)

    # host-side cpu/rss deltas
    cpu_pct = None
    rss_peak = None
    if len(samples) >= 2:
        du = samples[-1]["utime"] - samples[0]["utime"]
        ds = samples[-1]["stime"] - samples[0]["stime"]
        dt = samples[-1]["t"] - samples[0]["t"]
        if dt > 0:
            cpu_pct = (du + ds) / clk / dt * 100.0
    rss_vals = [s["rss_kb"] for s in samples if s.get("rss_kb")]
    hwm_vals = [s["hwm_kb"] for s in samples if s.get("hwm_kb")]
    if rss_vals:
        rss_peak = max(rss_vals)

    result = json.loads(raw)
    result["host"] = {
        "serial": serial,
        "elapsed_s": round(elapsed, 1),
        "sample_count": len(samples),
        "cpu_pct_avg_of_core": cpu_pct,
        "rss_peak_kb": rss_peak,
        "vmhwm_max_kb": max(hwm_vals) if hwm_vals else None,
        "samples": samples[:40] + ([] if len(samples) <= 80 else samples[-10:]),
    }
    with open(outpath, "w") as f:
        json.dump(result, f, indent=2)
    print("saved:", outpath)
    print(
        "tgAvg=", result.get("tgAvg"),
        "ppAvg=", result.get("ppAvg"),
        "peakPssKb=", result.get("peakPssKb"),
        "cpuPctOfCore=", round(result.get("cpuPctOfCore") or 0, 1),
        "hostCpu%=", None if cpu_pct is None else round(cpu_pct, 1),
        "hostRssPeakKb=", rss_peak,
    )


if __name__ == "__main__":
    main()
