const Theme = (() => {
  const STORAGE_KEY = "ffforge.theme";
  const MODES = ["auto", "light", "dark"];
  const media = window.matchMedia("(prefers-color-scheme: dark)");

  function load() {
    try {
      const saved = localStorage.getItem(STORAGE_KEY);
      return MODES.includes(saved) ? saved : "auto";
    } catch {
      return "auto";
    }
  }

  let pref = load();

  function resolved() {
    if (pref === "light" || pref === "dark") return pref;
    return media.matches ? "dark" : "light";
  }

  function apply() {
    const theme = resolved();
    document.documentElement.dataset.theme = theme;
    document.documentElement.dataset.themePref = pref;
    document.documentElement.style.colorScheme = theme;
  }

  function set(next) {
    pref = MODES.includes(next) ? next : "auto";
    try {
      localStorage.setItem(STORAGE_KEY, pref);
    } catch {
      // localStorage may be unavailable in restricted webviews; keep in-memory choice.
    }
    apply();
  }

  function onChangeMedia() {
    if (pref === "auto") apply();
  }

  if (typeof media.addEventListener === "function") {
    media.addEventListener("change", onChangeMedia);
  } else if (typeof media.addListener === "function") {
    media.addListener(onChangeMedia);
  }

  apply();

  return {
    modes: MODES,
    get pref() {
      return pref;
    },
    get resolved() {
      return resolved();
    },
    set,
    cycle() {
      set(MODES[(MODES.indexOf(pref) + 1) % MODES.length]);
    },
  };
})();

window.Theme = Theme;
