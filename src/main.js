const IS_TAURI = Boolean(window.__TAURI__?.core?.invoke);
const invoke = IS_TAURI ? window.__TAURI__.core.invoke : mockInvoke;
const dialogOpen = IS_TAURI ? window.__TAURI__.dialog.open : null;
const t = (key, params) => window.I18N.t(key, params);
const isEnglish = () => window.I18N.isEnglish;

function kindText(kind) {
  const key = `kind.${kind}`;
  const label = t(key);
  return label === key ? t("kind.file") : label;
}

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
const CONVERT_FALLBACK = {
  video: ["mp4", "mkv", "webm", "gif", "mp3"],
  image: ["jpg", "png", "webp", "gif"],
  audio: ["mp3", "m4a", "flac", "wav", "ogg"],
};
const UPDATE_AUTO_KEY = "ffforge.auto-update";

function isConvertible(kind) {
  return kind === "video" || kind === "image" || kind === "audio";
}

const state = {
  items: [],
  level: "standard",
  running: false,
  envOk: null,
  envVersion: "",
  envError: "",
  mode: "compress",
  convertTargets: { ...CONVERT_FALLBACK },
  update: {
    phase: "idle",
    version: "",
    notes: "",
    downloaded: 0,
    total: null,
    error: "",
    dismissed: false,
    cancelRequested: false,
  },
};

let nextId = 1;
let toastTimer = 0;
let mockDownloadCancelled = false;
let updateHoverOpen = false;
let updateHoverTimer = 0;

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
  langBtn: document.getElementById("lang-btn"),
  themeBtn: document.getElementById("theme-btn"),
  levelDesc: document.getElementById("level-desc"),
  levelEyebrow: document.getElementById("level-eyebrow"),
  levelSwitch: document.getElementById("level-switch"),
  modeTabs: document.querySelector(".mode-tabs"),
  segmented: document.querySelector(".segmented[role=radiogroup]"),
  updateBtn: document.getElementById("update-btn"),
  updateBtnFill: document.getElementById("update-btn-fill"),
  updateBtnText: document.getElementById("update-btn-text"),
  updateCard: document.getElementById("update-card"),
  updateTitle: document.getElementById("update-title"),
  updateNotes: document.getElementById("update-notes"),
  updateClose: document.getElementById("update-close"),
  updateProgressWrap: document.getElementById("update-progress-wrap"),
  updateProgressText: document.getElementById("update-progress-text"),
  updateProgressPct: document.getElementById("update-progress-pct"),
  updateBarFill: document.getElementById("update-bar-fill"),
  updateStatus: document.getElementById("update-status"),
  updateActions: document.getElementById("update-actions"),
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
    toast(t("toast.alreadyQueued"));
    return;
  }

  let metas;
  try {
    metas = await invoke("inspect_files", { paths: fresh });
  } catch (err) {
    toast(t("toast.inspectFailed", { err }));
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
      target: isConvertible(meta.kind) ? state.convertTargets[meta.kind][0] || "" : "",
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
      toast(t("toast.pickInApp"));
    }
    return;
  }
  try {
    const res = await dialogOpen({
      multiple: true,
      title: t(state.mode === "convert" ? "dialog.convertTitle" : "dialog.compressTitle"),
      filters: [
        {
          name: t("dialog.supported"),
          extensions: SUPPORTED_EXTS,
        },
        { name: t("dialog.all"), extensions: ["*"] },
      ],
    });
    if (!res) return;
    const list = Array.isArray(res) ? res : [res];
    await addPaths(list);
  } catch (err) {
    toast(t("toast.openDialogFailed", { err }));
  }
}

/* ---------- compression ---------- */
function runnableItems() {
  return state.items.filter((i) => {
    if (i.status !== "pending" && i.status !== "error") return false;
    if (state.mode === "convert" && !isConvertible(i.kind)) return false;
    return true;
  });
}

function setMode(mode) {
  if (state.running || state.mode === mode) return;
  state.mode = mode;
  for (const item of state.items) {
    if (item.status === "invalid") continue;
    item.status = "pending";
    item.output = "";
    item.message = "";
    item.error = "";
    item.after = 0;
    item.before = item.size;
  }
  render();
}

function setTargetForKind(kind, target) {
  if (state.running) return;
  for (const item of state.items) {
    if (item.kind !== kind || !isConvertible(item.kind)) continue;
    item.target = target;
    if (item.status === "done" || item.status === "error") {
      item.status = "pending";
      item.output = "";
      item.message = "";
      item.error = "";
      item.after = 0;
    }
  }
  render();
}

async function runAll() {
  if (state.running) return;
  const queue = runnableItems();
  if (!queue.length) return;
  if (state.envOk === false) {
    toast(t("toast.ffmpegMissingStart"));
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
        if (state.mode === "convert") {
          const res = await invoke("convert_file", {
            input: item.path,
            target: item.target,
          });
          item.before = res.before;
          item.after = res.after;
          item.output = res.output || "";
          item.message = res.message || "";
          item.status = "done";
        } else {
          const res = await invoke("compress_file", {
            input: item.path,
            level: state.level,
          });
          item.before = res.before;
          item.after = res.after;
          item.output = res.output || "";
          item.message = res.message || "";
          item.status = "done";
        }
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
    toast(t("toast.failedCount", { count: failed }));
  }
}

function revealItem(item) {
  const target = item.output || item.path;
  invoke("reveal", { path: target }).catch((err) => toast(t("toast.revealFailed", { err })));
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
function buildMeta(item, isDone, isWorking, isError, isInvalid, blocked) {
  const convertMode = state.mode === "convert";
  const meta = el("div", "row-meta");
  if (isDone) {
    const savedPct = item.before > 0 ? Math.round((1 - item.after / item.before) * 100) : 0;
    const saved = item.before - item.after;
    meta.append(
      el("span", "orig-size", formatSize(item.before)),
      el("span", "arrow", "→"),
      el("span", "new-size", formatSize(item.after))
    );
    if (!convertMode && saved > 0) meta.append(el("span", "save-badge", t("meta.savedPct", { pct: savedPct })));
    if (item.message) {
      const msg = el("span", "row-msg", item.message);
      msg.title = item.message;
      meta.append(msg);
    }
  } else if (isWorking) {
    meta.append(el("span", "", t(convertMode ? "meta.converting" : "meta.compressing")));
  } else if (blocked) {
    const text = isError ? item.error : isInvalid ? item.message : t("meta.pptNoConvert");
    const msg = el("span", "row-msg", text);
    msg.title = text;
    meta.append(msg);
  } else {
    meta.append(
      el("span", "orig-size", formatSize(item.size)),
      el("span", "arrow", "·"),
      el("span", "", t(convertMode ? "meta.waitConvert" : "meta.waitCompress"))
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
  const convertMode = state.mode === "convert";
  const isWorking = item.status === "working";
  const isDone = item.status === "done";
  const isError = item.status === "error";
  const isInvalid = item.status === "invalid";
  const blocked = isInvalid || (convertMode && !isConvertible(item.kind));

  const li = el("li", `row ${blocked ? "invalid" : item.status}`);
  li.dataset.id = String(item.id);

  const kindIcon = el("div", "kind-icon");
  kindIcon.dataset.kind = item.kind;
  kindIcon.setAttribute("aria-hidden", "true");
  kindIcon.append(icon(item.kind));

  const main = el("div", "row-main");
  const title = el("div", "row-title");
  const name = el("span", "file-name", item.name);
  name.title = item.path;
  title.append(name, el("span", "kind-label", kindText(item.kind)));

  const statusLabel = isWorking
    ? t(convertMode ? "status.converting" : "status.processing")
    : isDone ? t(convertMode ? "status.converted" : "status.done")
    : isError ? t("status.failed")
    : blocked ? t("status.skipped")
    : "";
  if (statusLabel) title.append(el("span", "status-text", `· ${statusLabel}`));
  main.append(title, buildMeta(item, isDone, isWorking, isError, isInvalid, blocked));

  const actions = el("div", "row-actions");
  if (convertMode && isConvertible(item.kind)) {
    const select = el("select", "target-select");
    select.dataset.targetKind = item.kind;
    select.dataset.id = String(item.id);
    select.setAttribute("aria-label", t("field.target"));
    select.title = t("field.target");
    select.disabled = state.running;
    const targets = state.convertTargets[item.kind] || [];
    for (const t of targets) {
      const opt = el("option", "", t.toUpperCase());
      opt.value = t;
      if (t === item.target) opt.selected = true;
      select.append(opt);
    }
    actions.append(select);
  }
  if (isDone && item.output) {
    actions.append(buildActionButton("reveal", item.id, t("action.reveal"), "reveal", ""));
  }
  if (!isWorking) {
    actions.append(buildActionButton("remove", item.id, t("action.remove"), "remove", "danger"));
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
  els.queueCount.textContent =
    items.length === 1 && isEnglish()
      ? t("queue.countOne")
      : t("queue.count", { count: items.length });

  // dropzone compact state
  els.dropzone.classList.toggle("compact", items.length > 0);

  // segmented
  for (const btn of els.segmented.querySelectorAll("button")) {
    const active = btn.dataset.level === state.level;
    btn.classList.toggle("active", active);
    btn.setAttribute("aria-checked", String(active));
    btn.disabled = running || state.mode === "convert";
  }

  // mode tabs
  for (const btn of els.modeTabs.querySelectorAll("button")) {
    const active = btn.dataset.mode === state.mode;
    btn.classList.toggle("active", active);
    btn.setAttribute("aria-selected", String(active));
    btn.disabled = running;
  }
  const convertMode = state.mode === "convert";
  if (els.dropzone) {
    els.dropzone.setAttribute(
      "aria-label",
      t(convertMode ? "dz.ariaConvert" : "dz.ariaCompress")
    );
  }
  els.levelEyebrow.textContent = t(convertMode ? "mode.convertEyebrow" : "level.eyebrow");
  els.levelDesc.textContent = convertMode
    ? t("mode.convertHint")
    : t(`level.${state.level}.desc`);
  els.levelSwitch.hidden = convertMode;

  // footer summary
  const totalSize = items.reduce((sum, i) => sum + (i.size || 0), 0);
  const done = items.filter((i) => i.status === "done");
  const savedBytes = done.reduce((sum, i) => sum + Math.max(0, i.before - i.after), 0);
  const savedBase = done.reduce((sum, i) => sum + i.before, 0);
  const pct = savedBase > 0 ? Math.round((savedBytes / savedBase) * 100) : 0;

  if (!items.length) {
    els.summaryMain.textContent = t("summary.waiting");
  } else if (running) {
    const remaining = items.filter((i) => i.status === "working" || i.status === "pending").length;
    els.summaryMain.textContent = t(
      convertMode ? "summary.runningConvert" : "summary.runningCompress",
      { remaining }
    );
  } else {
    const size = formatSize(totalSize);
    els.summaryMain.textContent =
      items.length === 1 && isEnglish()
        ? t("summary.totalOne", { size })
        : t("summary.total", { count: items.length, size });
  }

  if (!convertMode && savedBytes > 0) {
    els.summarySave.hidden = false;
    els.summarySave.textContent = t("summary.saved", {
      size: formatSize(savedBytes),
      pct,
    });
  } else {
    els.summarySave.hidden = true;
  }

  const runnable = runnableItems().length;
  els.runBtn.disabled = running || runnable === 0;
  els.runBtn.textContent = running
    ? t(convertMode ? "action.converting" : "action.compressing")
    : runnable > 0
      ? t(convertMode ? "action.startConvertCount" : "action.startCompressCount", {
          count: runnable,
        })
      : t(convertMode ? "action.startConvert" : "action.startCompress");
  els.clearBtn.disabled = running || items.length === 0;
}

/* ---------- env ---------- */
function renderEnv() {
  if (state.envOk === null) return;
  els.envChip.classList.toggle("ok", state.envOk);
  els.envChip.classList.toggle("warn", !state.envOk);
  if (state.envOk) {
    els.envText.textContent = state.envVersion
      ? t("env.readyVersion", { version: state.envVersion })
      : t("env.ready");
  } else {
    els.envText.textContent = state.envError
      ? t("env.checkFailed", { err: state.envError })
      : t("env.missing");
  }
}

async function loadEnv() {
  try {
    const env = await invoke("check_env");
    state.envOk = Boolean(env.ffmpeg);
    state.envError = "";
    state.envVersion = env.ffmpeg
      ? String(env.version || "")
          .replace(/^ffmpeg version\s*/i, "")
          .trim()
          .split(/\s+/)[0]
      : "";
    renderEnv();
    if (!env.ffmpeg) {
      toast(t("toast.ffmpegMissing"));
    }
  } catch (err) {
    state.envOk = false;
    state.envVersion = "";
    state.envError = String(err);
    renderEnv();
  }
  render();
}

/* ---------- update ---------- */
function autoUpdateEnabled() {
  try {
    return localStorage.getItem(UPDATE_AUTO_KEY) !== "off";
  } catch {
    return true;
  }
}

function disableAutoUpdate() {
  try {
    localStorage.setItem(UPDATE_AUTO_KEY, "off");
  } catch {
    // ignore storage errors
  }
}

function updatePercent() {
  const u = state.update;
  if (u.total && u.total > 0) {
    return Math.max(0, Math.min(100, Math.floor((u.downloaded / u.total) * 100)));
  }
  return null;
}

function updateProgressLabel() {
  const u = state.update;
  if (u.phase === "downloaded") return t("update.downloadedComplete");
  if (u.total) {
    return t("update.downloadingProgress", {
      downloaded: formatSize(u.downloaded),
      total: formatSize(u.total),
    });
  }
  return t("update.downloadedSize", { downloaded: formatSize(u.downloaded) });
}

function localizedUpdateNotes(notes) {
  const text = String(notes || "").trim();
  if (!text) return "";
  const sections = [];
  let current = null;
  for (const line of text.split("\n")) {
    const heading = line.match(/^【([^】]+)】\s*$/);
    if (heading) {
      current = { zh: /[\u3400-\u9fff]/.test(heading[1]), lines: [line] };
      sections.push(current);
    } else if (current) {
      current.lines.push(line);
    }
  }
  if (!sections.length) return text;
  const wantZh = !isEnglish();
  const picked = sections
    .filter((section) => section.zh === wantZh)
    .map((section) => section.lines.join("\n").trim())
    .filter(Boolean);
  return picked.length ? picked.join("\n\n") : text;
}

function makeUpdateButton(kind, label, onClick) {
  const btn = el("button", `btn ${kind}`, label);
  btn.type = "button";
  btn.addEventListener("click", onClick);
  return btn;
}

function renderUpdate() {
  const u = state.update;
  const pct = updatePercent();
  const active = ["available", "downloading", "downloaded", "installing"];
  const failed = u.phase === "check_error" || u.phase === "error";
  els.updateBtn.classList.toggle("has-update", active.includes(u.phase));
  els.updateBtn.classList.toggle("has-error", failed);
  els.updateBtn.disabled = u.phase === "checking" || u.phase === "installing";
  const btnFill = u.phase === "downloaded" ? 100 : u.phase === "downloading" && pct !== null ? pct : 0;
  els.updateBtnFill.style.width = `${btnFill}%`;
  let label = t("update.check");
  if (u.phase === "checking") label = t("update.checking");
  else if (u.phase === "latest") label = t("update.latest");
  else if (u.phase === "available") label = t("update.available", { version: u.version });
  else if (u.phase === "downloading") {
    label = pct === null ? t("update.downloading") : t("update.downloadingPct", { pct });
  } else if (u.phase === "downloaded") label = t("update.ready");
  else if (u.phase === "installing") label = t("update.installingShort");
  else if (u.phase === "check_error") label = t("update.checkFailed");
  else if (u.phase === "error") label = t("update.failedTitle");
  els.updateBtnText.textContent = label;
  let hint = t("update.check");
  if (u.phase === "available") hint = t("update.updateNow");
  else if (u.phase === "downloading") hint = t("update.downloading");
  else if (u.phase === "downloaded") hint = t("update.installNow");
  else if (u.phase === "installing") hint = t("update.installingShort");
  else if (u.phase === "check_error") hint = t("toast.checkUpdateFailed", { err: u.error });
  else if (u.phase === "error") hint = t("update.failedDetail", { err: u.error });
  els.updateBtn.title = hint;

  const showCard = active.includes(u.phase) || u.phase === "error";
  els.updateCard.hidden = !showCard || !updateHoverOpen || u.dismissed;
  if (els.updateCard.hidden) return;

  if (u.phase === "available") els.updateTitle.textContent = t("update.foundTitle", { version: u.version });
  if (u.phase === "downloading") els.updateTitle.textContent = t("update.downloadingTitle", { version: u.version });
  if (u.phase === "downloaded") els.updateTitle.textContent = t("update.downloadedTitle", { version: u.version });
  if (u.phase === "installing") els.updateTitle.textContent = t("update.installingTitle");
  if (u.phase === "error") els.updateTitle.textContent = t("update.failedTitle");

  const notes = u.phase === "available" ? localizedUpdateNotes(u.notes) : "";
  els.updateNotes.hidden = !notes;
  els.updateNotes.textContent = notes;

  const showProgress = u.phase === "downloading" || u.phase === "downloaded";
  els.updateProgressWrap.hidden = !showProgress;
  if (showProgress) {
    const fill = u.phase === "downloaded" ? 100 : pct === null ? 0 : pct;
    els.updateBarFill.style.width = `${fill}%`;
    els.updateProgressText.textContent = updateProgressLabel();
    let pctText = "";
    if (u.phase === "downloaded") pctText = "100%";
    else if (pct !== null) pctText = `${pct}%`;
    els.updateProgressPct.textContent = pctText;
  }

  els.updateStatus.hidden = !(u.phase === "error" || u.phase === "installing");
  if (u.phase === "error") els.updateStatus.textContent = String(u.error);
  else if (u.phase === "installing") els.updateStatus.textContent = t("update.installingStatus");
  else els.updateStatus.textContent = "";

  const actions = [];
  if (u.phase === "downloading") {
    actions.push(makeUpdateButton("ghost", t("update.cancelDownload"), () => { cancelDownload(); }));
  } else if (u.phase === "downloaded") {
    actions.push(makeUpdateButton("ghost", t("update.disableAuto"), () => { closeAutoUpdate(); }));
  }
  els.updateActions.hidden = actions.length === 0;
  els.updateActions.replaceChildren(...actions);
}

function setUpdateHover(open) {
  clearTimeout(updateHoverTimer);
  updateHoverTimer = 0;
  if (open) {
    if (!updateHoverOpen || state.update.dismissed) {
      updateHoverOpen = true;
      state.update.dismissed = false;
      renderUpdate();
    }
    return;
  }
  if (!updateHoverOpen) return;
  updateHoverTimer = setTimeout(() => {
    updateHoverTimer = 0;
    updateHoverOpen = false;
    state.update.dismissed = false;
    renderUpdate();
  }, 180);
}

function dismissUpdateCard() {
  state.update.dismissed = true;
  renderUpdate();
}

function onUpdateProgress(payload) {
  if (state.update.phase !== "downloading") return;
  state.update.downloaded = Number(payload?.downloaded) || 0;
  state.update.total = payload?.total ?? null;
  renderUpdate();
}

async function startDownload() {
  const u = state.update;
  if (u.phase === "downloading" || u.phase === "installing") return;
  u.phase = "downloading";
  u.downloaded = 0;
  u.total = null;
  u.error = "";
  u.dismissed = false;
  u.cancelRequested = false;
  renderUpdate();
  try {
    const res = await invoke("download_update");
    if (u.cancelRequested) {
      u.cancelRequested = false;
      try {
        await invoke("discard_update");
      } catch {
        // ignore
      }
      resetUpdateState();
      renderUpdate();
      return;
    }
    u.version = res?.version || u.version;
    u.downloaded = u.total || u.downloaded;
    u.phase = "downloaded";
  } catch (err) {
    if (u.cancelRequested) {
      resetUpdateState();
    } else {
      u.phase = "error";
      u.error = String(err);
    }
  }
  renderUpdate();
}

async function cancelDownload() {
  const u = state.update;
  if (u.phase !== "downloading" || u.cancelRequested) return;
  u.cancelRequested = true;
  try {
    await invoke("cancel_update");
  } catch {
    // ignore; the pending download settles the UI
  }
}

async function installUpdate() {
  const u = state.update;
  u.phase = "installing";
  u.error = "";
  renderUpdate();
  try {
    await invoke("install_update");
    if (!IS_TAURI) {
      toast(t("toast.updatePreviewDone"));
      resetUpdateState();
    }
  } catch (err) {
    u.phase = "error";
    u.error = String(err);
  }
  renderUpdate();
}

async function closeAutoUpdate() {
  disableAutoUpdate();
  try {
    await invoke("discard_update");
  } catch {
    // ignore
  }
  resetUpdateState();
  renderUpdate();
  toast(t("toast.autoUpdateDisabled"));
}

function resetUpdateState() {
  state.update = {
    phase: "idle",
    version: "",
    notes: "",
    downloaded: 0,
    total: null,
    error: "",
    dismissed: false,
    cancelRequested: false,
  };
}

async function checkUpdateInternal(manual) {
  const u = state.update;
  if (["checking", "downloading", "installing"].includes(u.phase)) return;
  u.phase = "checking";
  u.error = "";
  renderUpdate();
  try {
    const res = await invoke("check_update");
    if (res?.available) {
      u.version = res.version || "";
      u.notes = res.notes || "";
      u.phase = "available";
      u.dismissed = false;
      renderUpdate();
      if (manual) await startDownload();
    } else {
      resetUpdateState();
      if (manual) state.update.phase = "latest";
      renderUpdate();
    }
  } catch (err) {
    const error = String(err);
    if (manual) {
      resetUpdateState();
      state.update.phase = "check_error";
      state.update.error = error;
      renderUpdate();
    } else {
      resetUpdateState();
      renderUpdate();
    }
  }
}

async function onUpdateButtonClick() {
  const u = state.update;
  if (u.phase === "available") {
    await startDownload();
    return;
  }
  if (u.phase === "downloaded") {
    await installUpdate();
    return;
  }
  if (u.phase === "downloading" || u.phase === "checking" || u.phase === "installing") return;
  await checkUpdateInternal(true);
}

/* ---------- language ---------- */
function renderLangButton() {
  els.langBtn.textContent = isEnglish() ? "中文" : "EN";
  els.langBtn.title = t("lang.switch");
  els.langBtn.setAttribute("aria-label", t("lang.switch"));
}

function toggleLanguage() {
  window.I18N.setLang(isEnglish() ? "zh" : "en");
  renderLangButton();
  renderThemeButton();
  render();
  renderEnv();
  renderUpdate();
}

/* ---------- appearance ---------- */
function renderThemeButton() {
  const pref = window.Theme?.pref || "auto";
  const label = t(`theme.${pref}`);
  els.themeBtn.textContent = label;
  els.themeBtn.title = t("theme.switch", { mode: label });
  els.themeBtn.setAttribute("aria-label", `${t("theme.aria")}: ${label}`);
}

function toggleTheme() {
  window.Theme?.cycle();
  renderThemeButton();
}

/* ---------- events ---------- */
function bindEvents() {
  els.langBtn.addEventListener("click", toggleLanguage);
  els.themeBtn.addEventListener("click", toggleTheme);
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

  els.modeTabs.addEventListener("click", (e) => {
    const btn = e.target.closest("button[data-mode]");
    if (!btn || state.running) return;
    setMode(btn.dataset.mode);
  });

  els.list.addEventListener("change", (e) => {
    const select = e.target.closest("select[data-target-kind]");
    if (!select) return;
    setTargetForKind(select.dataset.targetKind, select.value);
  });

  els.updateBtn.addEventListener("click", onUpdateButtonClick);
  els.updateBtn.addEventListener("mouseenter", () => setUpdateHover(true));
  els.updateBtn.addEventListener("mouseleave", () => setUpdateHover(false));
  els.updateCard.addEventListener("mouseenter", () => setUpdateHover(true));
  els.updateCard.addEventListener("mouseleave", () => setUpdateHover(false));
  els.updateCard.addEventListener("wheel", (e) => {
    const notes = els.updateNotes;
    if (notes.hidden || notes.scrollHeight <= notes.clientHeight) return;
    if (e.target === notes || notes.contains(e.target)) return;
    e.preventDefault();
    notes.scrollTop += e.deltaMode === 1 ? e.deltaY * 16 : e.deltaY;
  }, { passive: false });
  els.updateClose.addEventListener("click", dismissUpdateCard);
  els.updateClose.append(icon("remove"));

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
    listen("update-progress", (event) => onUpdateProgress(event.payload));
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
    t("demo.video"),
    t("demo.pptx"),
    t("demo.image"),
    t("demo.audio"),
    t("demo.unsupported"),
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
        message: kind === "unsupported" ? (extOf(name) === "doc" ? t("mock.unsupportedDoc") : t("mock.unrecognized")) : "",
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
        kind === "pptx"
          ? t("mock.pptCompressed")
          : kind === "video"
            ? t("mock.videoCompressed")
            : kind === "audio"
              ? t("mock.audioCompressed")
              : t("mock.imageCompressed"),
    };
  }
  if (cmd === "reveal") return null;
  if (cmd === "convert_targets") return { ...CONVERT_FALLBACK };
  if (cmd === "convert_file") {
    const name = baseName(args.input);
    const kind = mockKind(name);
    const before = kind === "video" ? 186_000_000 : kind === "image" ? 3_400_000 : 12_800_000;
    await sleep(kind === "video" ? 1600 : 700);
    const same = extOf(name) === args.target;
    const after = Math.round(before * (same ? 0.68 : 0.86));
    return {
      path: args.input,
      output: args.input.replace(/\.[^.]+$/, `_converted.${args.target}`),
      before,
      after,
      ok: true,
      message: t("mock.converted", { target: String(args.target).toUpperCase() }),
    };
  }
  if (cmd === "check_update") {
    await sleep(250);
    return {
      available: true,
      current: "1.3.12",
      version: "1.3.13",
      notes: "【Added】\n\n- Cancel download button while an update is downloading; cancelling stops the transfer and returns to the initial state\n\n【Fixed】\n\n- Update notes now follow the interface language instead of always showing the English section first\n\n【新增】\n\n- 更新下载过程中新增「取消下载」按钮；取消后立即中止下载并回到初始状态\n\n【修复】\n\n- 更新简介现在跟随界面语言显示，不再总是先显示英文段落",
      date: "",
    };
  }
  if (cmd === "download_update") {
    mockDownloadCancelled = false;
    const total = 24 * 1024 * 1024;
    for (let i = 1; i <= 24; i += 1) {
      await sleep(80);
      if (mockDownloadCancelled) throw new Error("下载已取消");
      onUpdateProgress({ downloaded: Math.round((total * i) / 24), total });
    }
    return {
      available: true,
      current: "1.3.12",
      version: "1.3.13",
      notes: "",
      date: "",
    };
  }
  if (cmd === "cancel_update") {
    mockDownloadCancelled = true;
    return null;
  }
  if (cmd === "install_update") {
    await sleep(500);
    return null;
  }
  if (cmd === "discard_update") return null;
  throw new Error(`unknown command: ${cmd}`);
}

/* ---------- boot ---------- */
async function loadConvertTargets() {
  try {
    const res = await invoke("convert_targets");
    if (res?.video && res?.image && res?.audio) {
      state.convertTargets = { video: res.video, image: res.image, audio: res.audio };
    }
  } catch {
    // keep fallback targets
  }
  for (const item of state.items) {
    if (isConvertible(item.kind) && !item.target) {
      item.target = state.convertTargets[item.kind][0] || "";
    }
  }
}

async function init() {
  window.I18N.applyStatic();
  renderLangButton();
  renderThemeButton();
  await loadConvertTargets();
  bindEvents();
  render();
  revealWindow();
  loadEnv();
  if (!IS_TAURI && new URLSearchParams(location.search).has("demo")) {
    await addPaths(demoPaths());
  }
  if (autoUpdateEnabled()) {
    checkUpdateInternal(false);
  }
}
init();

function revealWindow() {
  if (!IS_TAURI) return;
  try {
    window.__TAURI__.window.getCurrentWindow().show().catch(() => {});
  } catch {}
}
