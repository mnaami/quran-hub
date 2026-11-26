/**
 * Quran Hub's bridge to the Tilawa engine (@tilawa/core, MIT, https://github.com/yazinsai/tilawa).
 *
 * The app runs the listener (fbank, ONNX model, greedy CTC decode) natively and pushes its phoneme evidence here;
 * the tracker and checker run unchanged from the published SDK. Events go back through `AndroidBridge`.
 */
import { createEngine, loadReferenceIndex } from "@tilawa/core";
import type { Engine, EngineEvent, ModelManifest, PhonemeEvidence, ReferenceAsset, TilawaSession } from "@tilawa/core";
import phrases from "@tilawa/core/assets/phrases-v1.json";

declare const AndroidBridge: {
  onReady(capabilities: string): void;
  onError(message: string): void;
  onEvent(event: string): void;
  onEnded(mistakes: string): void;
};

let engine: Engine | null = null;
let session: TilawaSession | null = null;

const fail = (e: unknown) => AndroidBridge.onError(e instanceof Error ? `${e.name}: ${e.message}` : String(e));

async function init(manifest: ModelManifest, referenceUrl: string) {
  try {
    const res = await fetch(referenceUrl);
    if (!res.ok) throw new Error(`reference: HTTP ${res.status}`);
    const reference = loadReferenceIndex((await res.json()) as ReferenceAsset);
    engine = createEngine({
      reference,
      phrases: phrases as never,
      // The model runs in the app; the engine only sees evidence (pushEvidence), never audio.
      model: {
        manifest,
        supported: ["wrong_word", "omitted_word", "added_word", "skipped_passage"],
        backend: { name: "onnxruntime-android", run: () => Promise.reject(new Error("native listener")), release: async () => {} },
      },
      info: { backend: "onnxruntime-android", modelSha256: manifest.sha256 },
    });
    AndroidBridge.onReady(JSON.stringify(engine.capabilities));
  } catch (e) {
    fail(e);
  }
}

function start(mode: "memorization" | "free", surah: number, fromAyah: number, toAyah: number, confirmAfterNextWord: boolean) {
  try {
    if (!engine) throw new Error("engine not ready");
    session?.dispose?.();
    const policy = confirmAfterNextWord ? { confirm: { after: "next-word" as const } } : {};
    const s = mode === "memorization" ? engine.startMemorization({ surah, fromAyah, toAyah }, policy) : engine.startFreeRecitation(policy);
    s.subscribe((e: EngineEvent) => AndroidBridge.onEvent(JSON.stringify(e)));
    session = s;
    return JSON.stringify(s.passage);
  } catch (e) {
    fail(e);
    return "null";
  }
}

function push(evidence: string) {
  try {
    session?.pushEvidence(JSON.parse(evidence) as PhonemeEvidence);
  } catch (e) {
    fail(e);
  }
}

function end() {
  const s = session;
  if (!s) return;
  try {
    s.endEvidence();
    AndroidBridge.onEnded(JSON.stringify(s.mistakes()));
  } catch (e) {
    fail(e);
  }
}

(globalThis as Record<string, unknown>).TilawaBridge = { init, start, push, end };
