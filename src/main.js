const IS_TAURI = Boolean(window.__TAURI__?.core?.invoke);
const invoke = IS_TAURI ? window.__TAURI__.core.invoke : mockInvoke;
const dialogOpen = IS_TAURI ? window.__TAURI__.dialog.open : null;

const LEVELS = {
  light: "画质优先：高码率，分辨率基本不变",
  standard: "均衡画质与体积，日常推荐",
  strong: "体积优先：长边限 1280、更低码率",
};

const KIND_LABEL = {
  video: "视频",
  image: "图片",
  audio: "音频",
  pptx: "PPT",
  unsupported: "不支持",
};

const EXT_GROUPS = {
  video: [
    "mp4", "mov", "mkv", "avi", "webm", "flv", "wmv", "m4v", "ts", "mpg",
    "mpeg", "mts", "m2ts", "vob", "3gp", "3g2", "rm", "rmvb", "ogv", "asf",
    "f4v", "divx", "mxf", "dv", "m2v", "mpv", "mpe",
  ],
  image: [
    "jpg", "jpeg", "png", "webp", "bmp", "tif", "tiff", "jfif", "avif", "ico",
    "apng", "psd", "gif",
  ],
  audio: [
    "mp3", "wav", "flac", "m4a", "aac", "ogg", "opus", "wma", "aiff", "aif",
    "amr", "ape", "wv", "mka", "caf", "alac", "m4b", "m4r", "oga",
  ],
  pptx: ["pptx", "pptm"],
};
const SUPPORTED_EXTS = Object.values(EXT_GROUPS).flat();

const state = {
  items: [],
  level: "standard",
  running: false,
  envOk: null,
};

let nextId = 1;
let toastTimer = 0;

const els = {
  dropzone: document.getElementById("dropzone"),
  list: document.getElementById("list"),
  empty: document.getElementById("empty"),
  queueCount: document.getElementById("queue-count"),
  summaryMain: document.getElementById("summary-main"),
  summarySave: document.getElementById("summary-save"),
  runBtn: document.getElementById("run-btn"),
  clearBtn: document.getElementById("clear-btn"),
  envChip: document.getElementById("env-chip"),
  envText: document.getElementById("env-text"),
  levelDesc: document.getElementById("level-desc"),
  segmented: document.querySelector(".segmented"),
  toast: document.getElementById("toast"),
};

/* ---------- helpers ---------- */
function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text !== undefined) node.textContent = text;
  return node;
}

function icon(name) {
  const tpl = document.getElementById(`icon-${name}`) || document.getElementById("icon-unsupported");
  return tpl.content.firstElementChild.cloneNode(true);
}

function formatSize(n) {
  if (!Number.isFinite(n) || n <= 0) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let i = 0;
  while (n >= 1024 && i < units.length - 1) {
    n /= 1024;
    i += 1;
  }
  const digits = i === 0 || n >= 100 ? 0 : n >= 10 ? 1 : 2;
  return `${n.toFixed(digits)} ${units[i]}`;
}

function baseName(p) {
  const parts = String(p).split(/[\\/]/);
  return parts[parts.length - 1] || p;
}

function extOf(name) {
  const m = /\.([^.]+)$/.exec(String(name));
  return m ? m[1].toLowerCase() : "";
}

function toast(msg) {
  els.toast.textContent = msg;
  els.toast.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => {
    els.toast.hidden = true;
  }, 2600);
}

function setDragging(on) {
  els.dropzone.classList.toggle("dragging", on);
}

/* ---------- adding files ---------- */
async function addPaths(paths) {
  const clean = [...new Set(paths.filter((p) => typeof p === "string" && p))];
  if (!clean.length) return;
  const existing = new Set(state.items.map((i) => i.path));
  const fresh = clean.filter((p) => !existing.has(p));
  if (!fresh.length) {
    toast("文件已在队列中");
    return;
  }

  let metas;
  try {
    metas = await invoke("inspect_files", { paths: fresh });
  } catch (err) {
    toast(`读取文件失败：${err}`);
    return;
  }

  for (const meta of metas) {
    const invalid = meta.kind === "unsupported" || Boolean(meta.message);
    state.items.push({
      id: nextId++,
      path: meta.path,
      name: meta.name,
      size: meta.size,
      kind: meta.kind,
      status: invalid ? "invalid" : "pending",
      before: meta.size,
      after: 0,
      output: "",
      message: meta.message || "",
      error: "",
    });
  }
  render();
}

async function pickFiles() {
  if (state.running) return;
  if (!dialogOpen) {
    if (new URLSearchParams(location.search).has("demo")) {
      await addPaths(demoPaths());
    } else {
      toast("请在桌面应用内选择文件");
    }
    return;
  }
  try {
    const res = await dialogOpen({
      multiple: true,
      title: "选择要压缩的文件",
      filters: [
        {
          name: "支持的媒体文件",
          extensions: SUPPORTED_EXTS,
        },
        { name: "所有文件", extensions: ["*"] },
      ],
    });
    if (!res) return;
    const list = Array.isArray(res) ? res : [res];
    await addPaths(list);
  } catch (err) {
    toast(`打开文件选择框失败：${err}`);
  }
}

/* ---------- compression ---------- */
function runnableItems() {
  return state.items.filter((i) => i.status === "pending" || i.status === "error");
}

async function runAll() {
  if (state.running) return;
  const queue = runnableItems();
  if (!queue.length) return;
  if (state.envOk === false) {
    toast("未找到 ffmpeg，无法开始压缩");
    return;
  }

  state.running = true;
  for (const item of queue) {
    item.status = "pending";
    item.error = "";
  }
  render();

  let cursor = 0;
  const workers = Array.from({ length: Math.min(2, queue.length) }, async () => {
    while (cursor < queue.length) {
      const item = queue[cursor++];
      item.status = "working";
      render();
      try {
        const res = await invoke("compress_file", {
          input: item.path,
          level: state.level,
        });
        item.before = res.before;
        item.after = res.after;
        item.output = res.output || "";
        item.message = res.message || "";
        item.status = "done";
      } catch (err) {
        item.status = "error";
        item.error = String(err);
      }
      render();
    }
  });
  await Promise.all(workers);

  state.running = false;
  render();

  const failed = state.items.filter((i) => i.status === "error").length;
  if (failed) {
    toast(`${failed} 个文件处理失败`);
  }
}

function revealItem(item) {
  const target = item.output || item.path;
  invoke("reveal", { path: target }).catch((err) => toast(`打开文件夹失败：${err}`));
}

function removeItem(id) {
  if (state.running) return;
  state.items = state.items.filter((i) => i.id !== id);
  render();
}

function clearAll() {
  if (state.running) return;
  state.items = [];
  render();
}

/* ---------- rendering ---------- */
function buildMeta(item, isDone, isWorking, isError, isInvalid) {
  const meta = el("div", "row-meta");
  if (isDone) {
    const savedPct = item.before > 0 ? Math.round((1 - item.after / item.before) * 100) : 0;
    const saved = item.before - item.after;
    meta.append(
      el("span", "orig-size", formatSize(item.before)),
      el("span", "arrow", "→"),
      el("span", "new-size", formatSize(item.after))
    );
    if (saved > 0) meta.append(el("span", "save-badge", `省 ${savedPct}%`));
    if (item.message) {
      const msg = el("span", "row-msg", item.message);
      msg.title = item.message;
      meta.append(msg);
    }
  } else if (isWorking) {
    meta.append(el("span", "", "正在压缩…"));
  } else if (isError || isInvalid) {
    const text = isError ? item.error : item.message;
    const msg = el("span", "row-msg", text);
    msg.title = text;
    meta.append(msg);
  } else {
    meta.append(
      el("span", "orig-size", formatSize(item.size)),
      el("span", "arrow", "·"),
      el("span", "", "等待压缩")
    );
  }
  return meta;
}

function buildActionButton(action, id, label, iconName, extraClass) {
  const btn = el("button", `icon-btn${extraClass ? ` ${extraClass}` : ""}`);
  btn.type = "button";
  btn.dataset.action = action;
  btn.dataset.id = String(id);
  btn.setAttribute("aria-label", label);
  btn.title = label;
  btn.append(icon(iconName));
  return btn;
}

function buildRow(item) {
  const isWorking = item.status === "working";
  const isDone = item.status === "done";
  const isError = item.status === "error";
  const isInvalid = item.status === "invalid";

  const li = el("li", `row ${item.status}`);
  li.dataset.id = String(item.id);

  const kindIcon = el("div", "kind-icon");
  kindIcon.dataset.kind = item.kind;
  kindIcon.setAttribute("aria-hidden", "true");
  kindIcon.append(icon(item.kind));

  const main = el("div", "row-main");
  const title = el("div", "row-title");
  const name = el("span", "file-name", item.name);
  name.title = item.path;
  title.append(name, el("span", "kind-label", KIND_LABEL[item.kind] || "文件"));

  const statusLabel = isWorking ? "处理中" : isDone ? "已完成" : isError ? "失败" : isInvalid ? "已跳过" : "";
  if (statusLabel) title.append(el("span", "status-text", `· ${statusLabel}`));
  main.append(title, buildMeta(item, isDone, isWorking, isError, isInvalid));

  const actions = el("div", "row-actions");
  if (isDone && item.output) {
    actions.append(buildActionButton("reveal", item.id, "打开所在文件夹", "reveal", ""));
  }
  if (!isWorking) {
    actions.append(buildActionButton("remove", item.id, "移除", "remove", "danger"));
  }

  li.append(kindIcon, main, actions);
  if (isWorking) {
    const progress = el("div", "progress");
    progress.append(el("span"));
    li.append(progress);
  }
  return li;
}

function render() {
  const { items, running } = state;

  // list
  els.empty.hidden = items.length > 0;
  els.list.replaceChildren(...items.map(buildRow));
  els.queueCount.textContent = `${items.length} 个文件`;

  // dropzone compact state
  els.dropzone.classList.toggle("compact", items.length > 0);

  // level segmented
  for (const btn of els.segmented.querySelectorAll("button")) {
    const active = btn.dataset.level === state.level;
    btn.classList.toggle("active", active);
    btn.setAttribute("aria-checked", String(active));
    btn.disabled = running;
  }
  els.levelDesc.textContent = LEVELS[state.level];

  // footer summary
  const totalSize = items.reduce((sum, i) => sum + (i.size || 0), 0);
  const done = items.filter((i) => i.status === "done");
  const savedBytes = done.reduce((sum, i) => sum + Math.max(0, i.before - i.after), 0);
  const savedBase = done.reduce((sum, i) => sum + i.before, 0);
  const pct = savedBase > 0 ? Math.round((savedBytes / savedBase) * 100) : 0;

  if (!items.length) {
    els.summaryMain.textContent = "等待添加文件";
  } else if (running) {
    const remaining = items.filter((i) => i.status === "working" || i.status === "pending").length;
    els.summaryMain.textContent = `正在压缩 · 剩余 ${remaining} 个`;
  } else {
    els.summaryMain.textContent = `共 ${items.length} 个文件 · 总大小 ${formatSize(totalSize)}`;
  }

  if (savedBytes > 0) {
    els.summarySave.hidden = false;
    els.summarySave.textContent = `已节省 ${formatSize(savedBytes)} (${pct}%)`;
  } else {
    els.summarySave.hidden = true;
  }

  const runnable = runnableItems().length;
  els.runBtn.disabled = running || runnable === 0;
  els.runBtn.textContent = running
    ? "压缩中…"
    : runnable > 0
      ? `开始压缩（${runnable}）`
      : "开始压缩";
  els.clearBtn.disabled = running || items.length === 0;
}

/* ---------- env ---------- */
async function loadEnv() {
  try {
    const env = await invoke("check_env");
    state.envOk = Boolean(env.ffmpeg);
    els.envChip.classList.toggle("ok", Boolean(env.ffmpeg));
    els.envChip.classList.toggle("warn", !env.ffmpeg);
    els.envText.textContent = env.ffmpeg
      ? `ffmpeg 已就绪${env.version ? ` · ${env.version.replace(/^ffmpeg version\s*/i, "").split(" ")[0]}` : ""}`
      : "未找到 ffmpeg";
    if (!env.ffmpeg) {
      toast("未检测到 ffmpeg：请安装 ffmpeg，或把可执行文件放到应用同目录 / PATH");
    }
  } catch (err) {
    state.envOk = false;
    els.envChip.classList.add("warn");
    els.envText.textContent = `环境检查失败：${err}`;
  }
  render();
}

/* ---------- events ---------- */
function bindEvents() {
  els.dropzone.addEventListener("click", pickFiles);
  els.dropzone.addEventListener("keydown", (e) => {
    if (e.key === "Enter" || e.key === " ") {
      e.preventDefault();
      pickFiles();
    }
  });

  els.segmented.addEventListener("click", (e) => {
    const btn = e.target.closest("button[data-level]");
    if (!btn || state.running) return;
    state.level = btn.dataset.level;
    render();
  });

  els.list.addEventListener("click", (e) => {
    const btn = e.target.closest("button[data-action]");
    if (!btn) return;
    const id = Number(btn.dataset.id);
    const item = state.items.find((i) => i.id === id);
    if (!item) return;
    if (btn.dataset.action === "reveal") revealItem(item);
    if (btn.dataset.action === "remove") removeItem(id);
  });

  els.runBtn.addEventListener("click", runAll);
  els.clearBtn.addEventListener("click", clearAll);

  if (IS_TAURI) {
    const listen = window.__TAURI__.event.listen;
    listen("tauri://drag-enter", () => {
      if (!state.running) setDragging(true);
    });
    listen("tauri://drag-over", () => {
      if (!state.running) setDragging(true);
    });
    listen("tauri://drag-leave", () => setDragging(false));
    listen("tauri://drag-drop", (event) => {
      setDragging(false);
      if (state.running) return;
      const paths = event.payload?.paths || [];
      addPaths(paths);
    });
  } else {
    // 浏览器预览兜底
    els.dropzone.addEventListener("dragover", (e) => {
      e.preventDefault();
      setDragging(true);
    });
    els.dropzone.addEventListener("dragleave", () => setDragging(false));
    els.dropzone.addEventListener("drop", (e) => {
      e.preventDefault();
      setDragging(false);
    });
  }
}

/* ---------- browser preview mock (only without Tauri) ---------- */
function demoPaths() {
  return [
    "/demo/毕业答辩录像.mp4",
    "/demo/小组汇报终稿.pptx",
    "/demo/产品发布海报.png",
    "/demo/播客录音第12期.mp3",
    "/demo/会议纪要.doc",
  ];
}

function mockKind(name) {
  const ext = extOf(name);
  for (const [kind, exts] of Object.entries(EXT_GROUPS)) {
    if (exts.includes(ext)) return kind;
  }
  return "unsupported";
}

async function mockInvoke(cmd, args) {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  if (cmd === "check_env") {
    return { ffmpeg: true, ffmpeg_path: "/usr/bin/ffmpeg", version: "ffmpeg version 9.0.3" };
  }
  if (cmd === "inspect_files") {
    return args.paths.map((p, idx) => {
      const kind = mockKind(p);
      const name = baseName(p);
      return {
        path: p,
        name,
        size: kind === "video" ? 186_000_000 - idx * 1000 : kind === "pptx" ? 24_500_000 : kind === "image" ? 3_400_000 : kind === "audio" ? 12_800_000 : 48_000,
        kind,
        message: kind === "unsupported" ? (extOf(name) === "doc" ? "暂不支持的文件类型：.doc" : "无法识别文件类型") : "",
      };
    });
  }
  if (cmd === "compress_file") {
    const name = baseName(args.input);
    const kind = mockKind(name);
    const before = kind === "video" ? 186_000_000 : kind === "pptx" ? 24_500_000 : kind === "image" ? 3_400_000 : 12_800_000;
    await sleep(kind === "video" ? 2200 : 900);
    const ratio = state.level === "light" ? 0.72 : state.level === "strong" ? 0.34 : 0.53;
    const after = Math.round(before * ratio);
    const ext = kind === "pptx" ? "pptx" : kind === "video" ? "mp4" : kind === "image" ? (extOf(name) === "png" ? "png" : "jpg") : (extOf(name) === "mp3" ? "mp3" : "m4a");
    return {
      path: args.input,
      output: args.input.replace(/\.[^.]+$/, `_compressed.${ext}`),
      before,
      after,
      ok: true,
      message:
        kind === "pptx" ? "PPT 内嵌媒体已压缩（3/5 项变小）" : kind === "video" ? "视频已压缩为 MP4" : kind === "audio" ? "音频已压缩" : "图片已压缩",
    };
  }
  if (cmd === "reveal") return null;
  throw new Error(`unknown command: ${cmd}`);
}

/* ---------- boot ---------- */
bindEvents();
render();
loadEnv();
if (!IS_TAURI && new URLSearchParams(location.search).has("demo")) {
  addPaths(demoPaths());
}
