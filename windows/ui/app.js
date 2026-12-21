const state = {
  vpn: { status: "DISCONNECTED", socksPort: 10808, httpPort: 10809 },
  accounts: [],
  activeAccountId: "",
  codespaces: [],
  selectedCodespace: "",
  usage: { usedCoreHours: 0, limitCoreHours: 120, source: "local_estimate", activeCores: 0 },
  relays: [],
  activeRelayId: "",
  settings: {
    relayEnabled: false,
    autoStopOnDisconnect: true,
    graceStopMinutes: 5,
    balancerMode: "SINGLE",
    balancerSelectedKeys: [],
    xhttpMode: "auto",
    allowLan: true,
    systemProxyEnabled: true,
    tunMode: false,
  },
  lanIps: [],
  regions: [],
  isAdmin: false,
  ipInfo: null,
  lastStatus: "",
  pollTimer: null,
};

const $ = (id) => document.getElementById(id);

function showToast(msg) {
  const el = $("toast");
  el.textContent = msg;
  el.classList.remove("hidden");
  clearTimeout(showToast._t);
  showToast._t = setTimeout(() => el.classList.add("hidden"), 2800);
}

async function api(path, opts = {}) {
  const res = await fetch(path, {
    headers: { "Content-Type": "application/json" },
    ...opts,
    body: opts.body ? JSON.stringify(opts.body) : undefined,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    throw new Error(data.error || `HTTP ${res.status}`);
  }
  return data;
}

function formatBytesSpeed(bps) {
  if (!bps || bps <= 0) return "0 B/s";
  const units = ["B/s", "KB/s", "MB/s", "GB/s"];
  let i = 0;
  let v = bps;
  while (v >= 1024 && i < units.length - 1) { v /= 1024; i++; }
  return `${v.toFixed(i === 0 ? 0 : 1)} ${units[i]}`;
}

function formatDuration(sec) {
  const s = Math.max(0, Math.floor(sec));
  const m = Math.floor(s / 60);
  const r = s % 60;
  return `${String(m).padStart(2, "0")}:${String(r).padStart(2, "0")}`;
}

function activeAccount() {
  return state.accounts.find((a) => a.id === state.activeAccountId) || state.accounts[0] || null;
}

function activeCodespace() {
  return state.codespaces.find((c) => c.name === state.selectedCodespace) || state.codespaces[0] || null;
}

function activeRelay() {
  return state.relays.find((r) => r.id === state.activeRelayId) || state.relays[0] || null;
}

// Starfield animation
function initStarfield() {
  const canvas = $("starfield");
  const ctx = canvas.getContext("2d");
  const stars = Array.from({ length: 70 }, () => ({
    x: Math.random(),
    y: Math.random(),
    r: 0.6 + Math.random() * 1.4,
    phase: Math.random() * Math.PI * 2,
    speed: 0.4 + Math.random() * 1.2,
  }));
  function resize() {
    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;
  }
  window.addEventListener("resize", resize);
  resize();
  function draw(t) {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    const connected = state.vpn.status === "CONNECTED";
    stars.forEach((s) => {
      const alpha = 0.18 + 0.55 * (0.5 + 0.5 * Math.sin(t * 0.001 * s.speed + s.phase));
      ctx.fillStyle = connected
        ? `rgba(255, 232, 194, ${alpha})`
        : `rgba(210, 220, 255, ${alpha})`;
      ctx.beginPath();
      ctx.arc(s.x * canvas.width, s.y * canvas.height, s.r, 0, Math.PI * 2);
      ctx.fill();
    });
    requestAnimationFrame(draw);
  }
  requestAnimationFrame(draw);
}

function applyThemeAndStatus() {
  const st = state.vpn.status;
  document.body.classList.remove("state-disconnected", "state-connecting", "state-connected");
  if (st === "CONNECTED") {
    document.body.classList.add("state-connected");
  } else if (st === "STARTING_CODESPACE" || st === "CONNECTING" || st === "STOPPING") {
    document.body.classList.add("state-connecting");
  } else {
    document.body.classList.add("state-disconnected");
  }

  const titleEl = $("statusTitle");
  const subEl = $("statusSubtitle");
  subEl.classList.remove("err");

  if (st === "CONNECTED") {
    titleEl.textContent = "محافظت‌شده";
    subEl.textContent = state.vpn.statusMessage || "تونل Xray فعال است";
    $("connectedMeta").classList.remove("hidden");
    $("gracePill").classList.add("hidden");
    $("ipLabel").textContent = "آی‌پی VPN";
    if (state.vpn.isPinging) {
      $("btnPing").textContent = "در حال اندازه‌گیری تأخیر...";
    } else if (state.vpn.pingMs != null) {
      $("btnPing").textContent = `${state.vpn.pingMs} ms • لمس برای تست مجدد`;
    } else {
      $("btnPing").textContent = "لمس برای تست پینگ";
    }
    $("speedText").textContent = `↓ ${formatBytesSpeed(state.vpn.downlinkBytesPerSec)}  •  ↑ ${formatBytesSpeed(state.vpn.uplinkBytesPerSec)}`;
  } else if (st === "STARTING_CODESPACE" || st === "CONNECTING" || st === "STOPPING") {
    titleEl.textContent = st === "STOPPING" ? "در حال توقف" : "در حال اتصال";
    subEl.textContent = state.vpn.statusMessage || "لطفاً شکیبا باشید...";
    $("connectedMeta").classList.add("hidden");
    $("gracePill").classList.add("hidden");
    $("ipLabel").textContent = "آی‌پی شما";
  } else {
    titleEl.textContent = "";
    if (state.vpn.lastError) {
      subEl.textContent = state.vpn.lastError;
      subEl.classList.add("err");
    } else {
      subEl.textContent = "";
    }
    $("connectedMeta").classList.add("hidden");
    $("ipLabel").textContent = "آی‌پی شما";
    if (state.vpn.pendingStopAtMillis) {
      const rem = (state.vpn.pendingStopAtMillis - Date.now()) / 1000;
      if (rem > 0) {
        $("gracePill").classList.remove("hidden");
        $("graceCountdown").textContent = `توقف خودکار سرور تا ${formatDuration(rem)} دیگر`;
      } else {
        $("gracePill").classList.add("hidden");
      }
    } else {
      $("gracePill").classList.add("hidden");
    }
  }
}

function render() {
  const acc = activeAccount();
  if (!acc) {
    $("onboardingCard").classList.remove("hidden");
    $("mainContent").classList.add("hidden");
  } else {
    $("onboardingCard").classList.add("hidden");
    $("mainContent").classList.remove("hidden");
  }

  applyThemeAndStatus();

  // IP
  if (state.ipInfo && state.ipInfo.ip) {
    $("ipValue").textContent = `${state.ipInfo.countryFlag || "🌐"}  ${state.ipInfo.ip}`;
  } else if (state.ipInfo === "loading") {
    $("ipValue").textContent = "در حال شناسایی...";
  } else {
    $("ipValue").textContent = "نامشخص";
  }

  // Quota
  const used = state.usage.usedCoreHours || 0;
  const limit = state.usage.limitCoreHours || 120;
  const remHrs = Math.max(0, (limit - used) / 2);
  const pct = Math.max(0, Math.min(100, (remHrs / 60) * 100));
  $("quotaAccountName").textContent = acc ? (acc.label || `@${acc.username}`) : "@account";
  $("quotaRemainingText").textContent = `${remHrs.toFixed(1)} از ۶۰ ساعت باقی`;
  $("quotaFill").style.width = `${pct}%`;
  $("quotaSourceText").textContent = state.usage.source === "github_api" ? "منبع: گیت‌هاب API" : "منبع: تخمین محلی";
  $("quotaCoreText").textContent = `${used.toFixed(1)} / ${limit} core-hrs`;

  // Dock
  const cs = activeCodespace();
  if (cs) {
    const flag = cs.region ? `${cs.region.flag} ` : "";
    const loc = cs.region ? cs.region.labelFa : `${cs.cpus} هسته`;
    $("dockServerVal").textContent = `${flag}${cs.displayName}`;
    $("dockServerSub").textContent = `${cs.isAvailable ? "آماده" : "خاموش"} • ${loc}`;
  } else {
    $("dockServerVal").textContent = "ایجاد خودکار سرور خصوصی";
    $("dockServerSub").textContent = "لمس کنید";
  }

  const r = activeRelay();
  if (state.settings.relayEnabled && r) {
    $("dockRouteVal").textContent = `واسط • ${r.name}`;
    $("dockRouteSub").textContent = r.host;
  } else {
    $("dockRouteVal").textContent = "اتصال مستقیم";
    $("dockRouteSub").textContent = "خروج مستقیم از گیت‌هاب";
  }

  const bm = state.settings.balancerMode || "SINGLE";
  if (bm === "SMART_QUOTA") {
    $("dockBalancerVal").textContent = `توزیع هوشمند سهمیه (${state.accounts.length} حساب)`;
    $("setBalancerSub").textContent = "توزیع هوشمند سهمیه بین اکانت‌ها";
  } else if (bm === "MULTI_XRAY") {
    $("dockBalancerVal").textContent = `هم‌زمان Xray (${(state.settings.balancerSelectedKeys || []).length} سرور)`;
    $("setBalancerSub").textContent = "بالانسر هم‌زمان Xray (leastPing)";
  } else {
    $("dockBalancerVal").textContent = `تک‌سرور (${state.accounts.length} حساب)`;
    $("setBalancerSub").textContent = "تک‌سرور (عادی)";
  }

  // Admin badge
  $("adminBadge").classList.toggle("hidden", !state.isAdmin);

  // Settings sync
  $("setAccountTitle").textContent = acc ? (acc.label || `@${acc.username}`) : "حسابی ثبت نشده است";
  $("setAccountSub").textContent = acc ? `@${acc.username} • باقیمانده: ${remHrs.toFixed(1)} از ۶۰ ساعت` : "برای شروع یک حساب اضافه کنید";
  $("setUsageVal").textContent = `${used.toFixed(1)} core-hrs`;
  $("chkTunMode").checked = !!state.settings.tunMode;
  $("btnRelaunchAdmin").classList.toggle("hidden", !!state.isAdmin);
  $("chkSysProxy").checked = !!state.settings.systemProxyEnabled;
  $("chkAllowLan").checked = !!state.settings.allowLan;
  $("chkAutoStop").checked = !!state.settings.autoStopOnDisconnect;
  $("graceChoices").classList.toggle("hidden", !state.settings.autoStopOnDisconnect);
  $("lanBox").classList.toggle("hidden", !state.settings.allowLan);

  // Dock mode row
  if (state.settings.tunMode) {
    $("dockModeVal").textContent = state.isAdmin ? "TUN Mode (کل سیستم)" : "TUN Mode (نیازمند Admin)";
    $("dockModeSub").textContent = state.isAdmin
      ? "عبور تمام برنامه‌ها، ترمینال و UDP • لمس برای تغییر"
      : "برای فعال‌سازی با دسترسی مدیر لمس کنید";
  } else {
    $("dockModeVal").textContent = "پروکسی سیستم ویندوز";
    $("dockModeSub").textContent = "لمس برای جابه‌جایی به TUN Mode";
  }

  document.querySelectorAll("[data-grace]").forEach((btn) => {
    btn.classList.toggle("active", Number(btn.dataset.grace) === state.settings.graceStopMinutes);
  });
  document.querySelectorAll("[data-xhttp]").forEach((btn) => {
    btn.classList.toggle("active", btn.dataset.xhttp === state.settings.xhttpMode);
  });

  // LAN IP chips
  const lanContainer = $("lanChips");
  lanContainer.innerHTML = "";
  const primaryLan = state.lanIps[0] || "0.0.0.0";
  const socksAddr = `${primaryLan}:${state.vpn.socksPort || 10808}`;
  const httpAddr = `${primaryLan}:${state.vpn.httpPort || 10809}`;
  lanContainer.innerHTML = `
    <button class="proxy-chip" data-copy="${socksAddr}">
      <small>LAN SOCKS5</small>
      <span class="ltr">${socksAddr}</span>
    </button>
    <button class="proxy-chip" data-copy="${httpAddr}">
      <small>LAN HTTP</small>
      <span class="ltr">${httpAddr}</span>
    </button>
  `;
  lanContainer.querySelectorAll("[data-copy]").forEach((b) => {
    b.onclick = () => copyText(b.dataset.copy);
  });
}

function copyText(txt) {
  navigator.clipboard.writeText(txt).then(() => showToast(`کپی شد: ${txt}`));
}

async function refreshIp() {
  state.ipInfo = "loading";
  render();
  try {
    const res = await api("/api/ip");
    state.ipInfo = res.ip;
  } catch {
    state.ipInfo = null;
  }
  render();
}

async function refreshCodespaces() {
  if (!activeAccount()) {
    state.codespaces = [];
    render();
    return;
  }
  try {
    const res = await api("/api/codespaces");
    state.codespaces = res.codespaces || [];
    state.selectedCodespace = res.selectedCodespace || "";
    if (res.usage) state.usage = res.usage;
  } catch (e) {
    console.warn(e);
  }
  render();
}

async function pollState() {
  try {
    const res = await api("/api/state");
    const prevStatus = state.lastStatus;
    state.vpn = res.vpn;
    state.accounts = res.accounts || [];
    state.activeAccountId = res.activeAccountId || "";
    if (res.selectedCodespace) state.selectedCodespace = res.selectedCodespace;
    state.relays = res.relays || [];
    state.activeRelayId = res.activeRelayId || "";
    state.settings = res.settings || state.settings;
    state.lanIps = res.lanIps || [];
    state.regions = res.regions || [];
    state.isAdmin = !!res.isAdmin;
    state.lastStatus = res.vpn.status;

    render();
    if (prevStatus && prevStatus !== res.vpn.status && (res.vpn.status === "CONNECTED" || res.vpn.status === "DISCONNECTED")) {
      refreshCodespaces();
      refreshIp();
    }
  } catch (e) {
    console.warn("poll failed:", e);
  }
}

function openModal(html) {
  $("modalCard").innerHTML = html;
  $("modalBackdrop").classList.remove("hidden");
  const close = $("modalCard").querySelector("[data-close]");
  if (close) close.onclick = closeModal;
}
function closeModal() {
  $("modalBackdrop").classList.add("hidden");
}
$("modalBackdrop").addEventListener("click", (e) => {
  if (e.target === $("modalBackdrop")) closeModal();
});

// Modals
function openAddAccountModal() {
  openModal(`
    <div class="modal-header">
      <h2>افزودن حساب گیت‌هاب</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <p class="item-sub">روی دکمه زیر کلیک کنید تا صفحه صدور توکن گیت‌هاب با مجوزهای لازم (codespace, repo, user) باز شود.</p>
    <button id="mAuthBtn" class="btn-outline full mt-8">دریافت مجوز از گیت‌هاب</button>
    <label class="item-sub" style="display:block;margin-top:12px;">نام نمایشی (اختیاری)</label>
    <input id="mAccLabel" class="input" placeholder="مثلاً: اکانت اصلی" />
    <label class="item-sub" style="display:block;">توکن دسترسی گیت‌هاب (ghp_...)</label>
    <input id="mAccToken" class="input ltr" placeholder="ghp_xxxxxxxxxxxx" />
    <button id="mAccSave" class="btn-primary full">بررسی و ذخیره حساب</button>
  `);
  $("mAuthBtn").onclick = () => {
    api("/api/open-url", {
      method: "POST",
      body: { url: "https://github.com/settings/tokens/new?scopes=codespace,repo,user&description=G2Ray-Control" },
    });
  };
  $("mAccSave").onclick = async () => {
    const token = $("mAccToken").value.trim();
    const label = $("mAccLabel").value.trim();
    if (!token) return showToast("لطفاً توکن را وارد نمایید");
    $("mAccSave").textContent = "در حال بررسی...";
    try {
      await api("/api/accounts", { method: "POST", body: { label, token } });
      closeModal();
      showToast("حساب با موفقیت اضافه شد");
      await pollState();
      await refreshCodespaces();
    } catch (e) {
      showToast(e.message);
      $("mAccSave").textContent = "بررسی و ذخیره حساب";
    }
  };
}

function openAccountsModal() {
  const rows = state.accounts
    .map(
      (a) => `
      <div class="list-item ${a.id === state.activeAccountId ? "selected" : ""}">
        <div class="row-between">
          <div>
            <strong>${a.label || `@${a.username}`}</strong>
            <div class="item-sub ltr">@${a.username}</div>
          </div>
          <div style="display:flex;gap:6px;">
            <button class="btn-outline small" data-sel-acc="${a.id}">انتخاب</button>
            <button class="btn-danger" data-del-acc="${a.id}">حذف</button>
          </div>
        </div>
      </div>`
    )
    .join("");
  openModal(`
    <div class="modal-header">
      <h2>حساب‌های کاربری گیت‌هاب</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    ${rows || '<p class="item-sub">هنوز حسابی ثبت نشده است.</p>'}
    <button id="mNewAcc" class="btn-primary full mt-8">+ افزودن حساب جدید</button>
  `);
  $("mNewAcc").onclick = openAddAccountModal;
  $("modalCard").querySelectorAll("[data-sel-acc]").forEach((b) => {
    b.onclick = async () => {
      await api("/api/accounts/active", { method: "POST", body: { accountId: b.dataset.selAcc } });
      closeModal();
      await pollState();
      await refreshCodespaces();
    };
  });
  $("modalCard").querySelectorAll("[data-del-acc]").forEach((b) => {
    b.onclick = async () => {
      await api(`/api/accounts?id=${encodeURIComponent(b.dataset.delAcc)}`, { method: "DELETE" });
      await pollState();
      openAccountsModal();
    };
  });
}

function openProvisionModal(initialGeo = "EuropeWest") {
  const regionChips = state.regions
    .map(
      (r) => `<button class="chip ${r.geo === initialGeo ? "active" : ""}" data-geo="${r.geo}">${r.flag} ${r.labelFa}</button>`
    )
    .join("");
  openModal(`
    <div class="modal-header">
      <h2>ایجاد خودکار سرور خصوصی</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <p class="item-sub">یک مخزن خصوصی و Codespace با شناسه UUID یکتا به‌صورت خودکار روی حساب شما ساخته می‌شود.</p>
    <label class="item-sub" style="display:block;margin-top:10px;">نام مخزن خصوصی</label>
    <input id="mRepoName" class="input ltr" value="g2ray-private" />
    <div class="item-sub">منطقه جغرافیایی سرور:</div>
    <div id="mRegionRow" class="chip-row">${regionChips}</div>
    <button id="mDoProvision" class="btn-primary full mt-12">ساخت سرور خصوصی</button>
  `);
  let chosenGeo = initialGeo;
  $("mRegionRow").querySelectorAll("[data-geo]").forEach((b) => {
    b.onclick = () => {
      chosenGeo = b.dataset.geo;
      $("mRegionRow").querySelectorAll("[data-geo]").forEach((x) => x.classList.toggle("active", x === b));
    };
  });
  $("mDoProvision").onclick = async () => {
    $("mDoProvision").textContent = "در حال ساخت سرور (حدود ۱۰ ثانیه)...";
    $("mDoProvision").disabled = true;
    try {
      await api("/api/provision", {
        method: "POST",
        body: { repoName: $("mRepoName").value.trim() || "g2ray-private", geo: chosenGeo, idleMinutes: 30 },
      });
      closeModal();
      showToast("سرور خصوصی با موفقیت ایجاد شد");
      await refreshCodespaces();
    } catch (e) {
      showToast(e.message);
      $("mDoProvision").textContent = "ساخت سرور خصوصی";
      $("mDoProvision").disabled = false;
    }
  };
}

function openServersModal() {
  const regionBtns = state.regions
    .map((r) => `<button class="chip" data-switch-geo="${r.geo}">${r.flag} ${r.labelFa}</button>`)
    .join("");
  const csRows = state.codespaces
    .map(
      (cs) => `
      <div class="list-item ${cs.name === state.selectedCodespace ? "selected" : ""}">
        <div class="row-between">
          <div>
            <strong>${cs.region ? cs.region.flag + " " : ""}${cs.displayName}</strong>
            <div class="item-sub">${cs.region ? cs.region.labelFa : cs.location} • ${cs.cpus} هسته</div>
          </div>
          <span class="badge ${cs.isAvailable ? "" : "off"}">${cs.isAvailable ? "آماده" : "خاموش"}</span>
        </div>
        <div style="display:flex;gap:6px;margin-top:8px;flex-wrap:wrap;">
          <button class="btn-primary" style="padding:5px 10px;font-size:11px;" data-conn-cs="${cs.name}">انتخاب و اتصال</button>
          <button class="btn-outline small" data-power-cs="${cs.name}" data-act="${cs.isAvailable ? "stop" : "start"}">${cs.isAvailable ? "خاموش" : "روشن"}</button>
          <button class="btn-outline small" data-uuid-cs="${cs.name}" data-repo="${cs.repoFullName}">UUID</button>
          <button class="btn-danger" data-del-cs="${cs.name}">حذف</button>
        </div>
      </div>`
    )
    .join("");

  openModal(`
    <div class="modal-header">
      <h2>مدیریت سرورها و تغییر کشور</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <div class="item-sub">انتخاب سریع کشور (در صورت نبودن، خودکار ایجاد می‌شود):</div>
    <div class="chip-row" style="margin-bottom:12px;">${regionBtns}</div>
    ${csRows || '<p class="item-sub">سروری روی این حساب یافت نشد.</p>'}
    <button id="mProvNew" class="btn-primary full mt-8">+ ساخت سرور خصوصی جدید</button>
  `);

  $("mProvNew").onclick = () => openProvisionModal();
  $("modalCard").querySelectorAll("[data-switch-geo]").forEach((b) => {
    b.onclick = async () => {
      const geo = b.dataset.switchGeo;
      const existing = state.codespaces.find((c) => c.region && c.region.geo === geo);
      if (existing) {
        await api("/api/codespaces/select", { method: "POST", body: { codespaceName: existing.name } });
        closeModal();
        await refreshCodespaces();
        showToast("سرور منطقه انتخاب شد");
        return;
      }
      const repoCs = state.codespaces.find((c) => c.repoFullName);
      if (!repoCs) return openProvisionModal(geo);
      showToast("در حال ایجاد سرور در منطقه جدید...");
      try {
        await api("/api/region", { method: "POST", body: { geo, repoFullName: repoCs.repoFullName } });
        closeModal();
        await refreshCodespaces();
        showToast("سرور منطقه جدید ساخته و انتخاب شد");
      } catch (e) {
        showToast(e.message);
      }
    };
  });
  $("modalCard").querySelectorAll("[data-conn-cs]").forEach((b) => {
    b.onclick = async () => {
      closeModal();
      try {
        await api("/api/connect", { method: "POST", body: { codespaceName: b.dataset.connCs } });
        pollState();
      } catch (e) { showToast(e.message); }
    };
  });
  $("modalCard").querySelectorAll("[data-power-cs]").forEach((b) => {
    b.onclick = async () => {
      try {
        await api("/api/codespaces/power", { method: "POST", body: { name: b.dataset.powerCs, action: b.dataset.act } });
        showToast("درخواست ارسال شد");
        await refreshCodespaces();
        openServersModal();
      } catch (e) { showToast(e.message); }
    };
  });
  $("modalCard").querySelectorAll("[data-del-cs]").forEach((b) => {
    b.onclick = async () => {
      try {
        await api("/api/codespaces/power", { method: "POST", body: { name: b.dataset.delCs, action: "delete" } });
        showToast("سرور حذف شد");
        await refreshCodespaces();
        openServersModal();
      } catch (e) { showToast(e.message); }
    };
  });
  $("modalCard").querySelectorAll("[data-uuid-cs]").forEach((b) => {
    b.onclick = async () => {
      const name = b.dataset.uuidCs;
      const repo = b.dataset.repo;
      const cur = await api(`/api/codespaces/uuid?name=${encodeURIComponent(name)}`);
      openModal(`
        <div class="modal-header">
          <h2>شناسه UUID سرور</h2>
          <button class="icon-mini" data-close>✕</button>
        </div>
        <div class="item-sub ltr">${name}</div>
        <input id="mUuidInput" class="input ltr" value="${cur.uuid || ""}" placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx" />
        <button id="mUuidFetch" class="btn-outline full">خواندن خودکار از گیت‌هاب</button>
        <button id="mUuidSave" class="btn-primary full mt-8">ذخیره UUID</button>
      `);
      $("mUuidFetch").onclick = async () => {
        try {
          const r = await api("/api/codespaces/uuid", { method: "POST", body: { name, fetchFromGit: true, repoFullName: repo } });
          $("mUuidInput").value = r.uuid;
          showToast("UUID دریافت و ذخیره شد");
        } catch (e) { showToast(e.message); }
      };
      $("mUuidSave").onclick = async () => {
        await api("/api/codespaces/uuid", { method: "POST", body: { name, uuid: $("mUuidInput").value.trim() } });
        closeModal();
        showToast("UUID ذخیره شد");
      };
    };
  });
}

function openRelaysModal() {
  const rows = state.relays
    .map(
      (r) => `
      <div class="list-item ${state.settings.relayEnabled && r.id === state.activeRelayId ? "selected" : ""}">
        <div class="row-between">
          <div>
            <strong>${r.name}</strong>
            <div class="item-sub ltr">${r.host} • ${r.network}/${r.security}</div>
          </div>
          <div style="display:flex;gap:6px;">
            <button class="btn-outline small" data-sel-relay="${r.id}">فعال</button>
            <button class="btn-danger" data-del-relay="${r.id}">حذف</button>
          </div>
        </div>
      </div>`
    )
    .join("");
  openModal(`
    <div class="modal-header">
      <h2>مدیریت سرورهای واسط (Relay)</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <label class="switch-row" style="margin-bottom:10px;">
      <span>استفاده از سرور واسط فعال</span>
      <input type="checkbox" id="mRelayToggle" class="toggle" ${state.settings.relayEnabled ? "checked" : ""} />
    </label>
    ${rows || '<p class="item-sub">هنوز واسطی اضافه نشده است.</p>'}
    <div class="btn-row-3 mt-12">
      <button id="mImpFile" class="btn-outline small">فایل</button>
      <button id="mImpSub" class="btn-outline small">اشتراک</button>
      <button id="mImpLink" class="btn-outline small">لینک</button>
    </div>
  `);
  $("mRelayToggle").onchange = async (e) => {
    await api("/api/relays/active", { method: "POST", body: { enabled: e.target.checked } });
    pollState();
  };
  $("mImpFile").onclick = () => $("relayFileInput").click();
  $("mImpSub").onclick = openImportSubModal;
  $("mImpLink").onclick = openImportLinkModal;
  $("modalCard").querySelectorAll("[data-sel-relay]").forEach((b) => {
    b.onclick = async () => {
      await api("/api/relays/active", { method: "POST", body: { relayId: b.dataset.selRelay, enabled: true } });
      closeModal();
      pollState();
    };
  });
  $("modalCard").querySelectorAll("[data-del-relay]").forEach((b) => {
    b.onclick = async () => {
      await api(`/api/relays?id=${encodeURIComponent(b.dataset.delRelay)}`, { method: "DELETE" });
      await pollState();
      openRelaysModal();
    };
  });
}

function openImportLinkModal() {
  openModal(`
    <div class="modal-header">
      <h2>افزودن لینک VLESS</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <textarea id="mLinkText" class="input ltr" placeholder="vless://..."></textarea>
    <button id="mLinkSave" class="btn-primary full">افزودن و فعال‌سازی</button>
  `);
  $("mLinkSave").onclick = async () => {
    try {
      const r = await api("/api/relays", { method: "POST", body: { text: $("mLinkText").value } });
      closeModal();
      showToast(`${r.added} سرور واسط افزوده شد`);
      pollState();
    } catch (e) { showToast(e.message); }
  };
}

function openImportSubModal() {
  openModal(`
    <div class="modal-header">
      <h2>افزودن لینک اشتراک (Subscription)</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <input id="mSubUrl" class="input ltr" placeholder="https://..." />
    <button id="mSubSave" class="btn-primary full">دریافت و افزودن</button>
  `);
  $("mSubSave").onclick = async () => {
    $("mSubSave").textContent = "در حال دریافت...";
    try {
      const r = await api("/api/relays", { method: "POST", body: { subUrl: $("mSubUrl").value.trim() } });
      closeModal();
      showToast(`${r.added} سرور واسط افزوده شد`);
      pollState();
    } catch (e) {
      showToast(e.message);
      $("mSubSave").textContent = "دریافت و افزودن";
    }
  };
}

async function openBalancerModal() {
  openModal(`
    <div class="modal-header">
      <h2>بالانسر چند اکانت</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <p class="item-sub">در حال دریافت سرورهای تمام حساب‌ها...</p>
  `);
  const data = await api("/api/codespaces/all");
  const curMode = state.settings.balancerMode || "SINGLE";
  const selectedSet = new Set(state.settings.balancerSelectedKeys || []);

  const nodesHtml = (data.items || [])
    .map((item) => {
      const rem = Math.max(0, (120 - (item.usedHours || 0)) / 2).toFixed(1);
      const list = (item.codespaces || [])
        .map((cs) => {
          const key = `${item.account.id}::${cs.name}`;
          return `<label class="list-item" style="display:flex;justify-content:space-between;align-items:center;cursor:pointer;">
            <span>${cs.region ? cs.region.flag + " " : ""}${cs.displayName} <small class="item-sub">(@${item.account.username} • ${rem}h)</small></span>
            <input type="checkbox" data-bal-key="${key}" ${selectedSet.has(key) ? "checked" : ""} />
          </label>`;
        })
        .join("");
      return list;
    })
    .join("");

  openModal(`
    <div class="modal-header">
      <h2>بالانسر چند اکانت</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <div class="chip-row" style="margin-bottom:12px;">
      <button class="chip ${curMode === "SINGLE" ? "active" : ""}" data-bm="SINGLE">تک‌سرور</button>
      <button class="chip ${curMode === "SMART_QUOTA" ? "active" : ""}" data-bm="SMART_QUOTA">توزیع هوشمند سهمیه</button>
      <button class="chip ${curMode === "MULTI_XRAY" ? "active" : ""}" data-bm="MULTI_XRAY">هم‌زمان Xray (leastPing)</button>
    </div>
    <div class="item-sub mb-6">برای حالت هم‌زمان Xray، سرورهای مورد نظر را انتخاب کنید:</div>
    ${nodesHtml || '<p class="item-sub">سروری یافت نشد.</p>'}
    <button id="mBalDone" class="btn-primary full mt-8">ذخیره و بستن</button>
  `);
  $("modalCard").querySelectorAll("[data-bm]").forEach((b) => {
    b.onclick = async () => {
      await api("/api/settings", { method: "POST", body: { balancerMode: b.dataset.bm } });
      await pollState();
      $("modalCard").querySelectorAll("[data-bm]").forEach((x) => x.classList.toggle("active", x === b));
    };
  });
  $("mBalDone").onclick = async () => {
    const keys = [];
    $("modalCard").querySelectorAll("[data-bal-key]").forEach((chk) => {
      if (chk.checked) keys.push(chk.dataset.balKey);
    });
    await api("/api/settings", { method: "POST", body: { balancerSelectedKeys: keys } });
    closeModal();
    pollState();
  };
}

function openCalibrateModal() {
  openModal(`
    <div class="modal-header">
      <h2>تنظیم دستی مصرف ماهانه</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <p class="item-sub">مقدار مصرف فعلی را به واحد core-hours (از ۱۲۰) وارد نمایید:</p>
    <input id="mUsageInput" class="input ltr" type="number" step="0.1" value="${(state.usage.usedCoreHours || 0).toFixed(1)}" />
    <button id="mUsageSave" class="btn-primary full">ذخیره</button>
  `);
  $("mUsageSave").onclick = async () => {
    const val = Number($("mUsageInput").value || 0);
    await api("/api/usage", { method: "POST", body: { accountId: state.activeAccountId, hours: val } });
    state.usage.usedCoreHours = val;
    closeModal();
    render();
  };
}

// Wire Events
$("btnSettings").onclick = () => {
  $("homeView").classList.remove("active");
  $("settingsView").classList.add("active");
};
$("btnBackHome").onclick = () => {
  $("settingsView").classList.remove("active");
  $("homeView").classList.add("active");
};
$("btnQuit").onclick = async () => {
  await api("/api/shutdown", { method: "POST" }).catch(() => {});
  window.close();
};
$("btnOnboardingAdd").onclick = openAddAccountModal;
$("btnOpenAccounts").onclick = openAccountsModal;
$("btnQuickAccount").onclick = openAccountsModal;
$("btnQuickCalibrate").onclick = openCalibrateModal;
$("rowCalibrate").onclick = openCalibrateModal;
$("dockServer").onclick = openServersModal;
$("dockRoute").onclick = openRelaysModal;
$("dockBalancer").onclick = openBalancerModal;
$("rowOpenBalancer").onclick = openBalancerModal;
$("btnSettingsProvision").onclick = () => openProvisionModal();
$("btnManageRelays").onclick = openRelaysModal;
$("btnSetImportFile").onclick = () => $("relayFileInput").click();
$("btnSetImportSub").onclick = openImportSubModal;
$("btnSetAddLink").onclick = openImportLinkModal;
$("btnRefreshIp").onclick = refreshIp;
$("btnRefreshLan").onclick = async () => {
  const r = await api("/api/lan-ips");
  state.lanIps = r.lanIps || [];
  render();
  showToast(state.lanIps[0] ? `نشانی LAN: ${state.lanIps[0]}` : "شبکه محلی شناسایی نشد");
};
$("copyLocalSocks").onclick = () => copyText("127.0.0.1:10808");
$("copyLocalHttp").onclick = () => copyText("127.0.0.1:10809");
$("btnAllowFirewall").onclick = async () => {
  try {
    await api("/api/allow-lan-firewall", { method: "POST" });
    showToast("درخواست باز کردن پورت‌ها در فایروال ویندوز ارسال شد");
  } catch (e) {
    showToast(e.message);
  }
};

$("btnPing").onclick = async () => {
  try {
    state.vpn.isPinging = true;
    render();
    await api("/api/ping");
    pollState();
  } catch (e) {
    showToast(e.message);
    pollState();
  }
};

$("btnStopNow").onclick = async () => {
  await api("/api/stop-now", { method: "POST" });
  pollState();
};

$("powerOrb").onclick = async () => {
  if (state.vpn.status !== "DISCONNECTED") {
    await api("/api/disconnect", { method: "POST" });
    pollState();
  } else {
    try {
      await api("/api/connect", { method: "POST", body: {} });
      pollState();
    } catch (e) {
      if (e.message === "NO_CODESPACE") {
        openProvisionModal();
      } else {
        showToast(e.message);
      }
    }
  }
};

function openAdminPromptModal() {
  openModal(`
    <div class="modal-header">
      <h2>نیاز به دسترسی مدیر (Administrator)</h2>
      <button class="icon-mini" data-close>✕</button>
    </div>
    <p class="item-sub" style="line-height:1.8;">برای ایجاد کارت شبکه مجازی <strong>Wintun</strong> و فعال‌سازی <strong>TUN Mode</strong> (تونل کل سیستم و بازی‌ها)، برنامه باید با دسترسی Administrator اجرا شود.</p>
    <button id="mDoRelaunch" class="btn-primary full mt-12">راه‌اندازی مجدد با دسترسی مدیر</button>
    <button class="btn-outline full mt-8" data-close>انصراف</button>
  `);
  $("mDoRelaunch").onclick = async () => {
    $("mDoRelaunch").textContent = "در حال درخواست دسترسی...";
    $("mDoRelaunch").disabled = true;
    try {
      await api("/api/relaunch-admin", { method: "POST", body: { enableTun: true } });
    } catch (e) {
      showToast(e.message);
      $("mDoRelaunch").textContent = "راه‌اندازی مجدد با دسترسی مدیر";
      $("mDoRelaunch").disabled = false;
    }
  };
}

async function setTunModePreference(enabled) {
  if (enabled && !state.isAdmin) {
    $("chkTunMode").checked = false;
    openAdminPromptModal();
    return;
  }
  await api("/api/settings", { method: "POST", body: { tunMode: enabled } });
  await pollState();
  if (state.vpn.status === "CONNECTED") {
    showToast("برای اعمال تغییر حالت اتصال، VPN را قطع و دوباره وصل کنید");
  } else {
    showToast(enabled ? "حالت TUN Mode فعال شد" : "حالت پروکسی سیستم فعال شد");
  }
}

$("dockMode").onclick = () => setTunModePreference(!state.settings.tunMode);
$("chkTunMode").onchange = (e) => setTunModePreference(e.target.checked);
$("btnRelaunchAdmin").onclick = () => openAdminPromptModal();

$("chkSysProxy").onchange = async (e) => {
  await api("/api/settings", { method: "POST", body: { systemProxyEnabled: e.target.checked } });
  pollState();
};
$("chkAllowLan").onchange = async (e) => {
  await api("/api/settings", { method: "POST", body: { allowLan: e.target.checked } });
  pollState();
  if (state.vpn.status === "CONNECTED") showToast("برای اعمال تغییر LAN، اتصال را قطع و وصل کنید");
};
$("chkAutoStop").onchange = async (e) => {
  await api("/api/settings", { method: "POST", body: { autoStopOnDisconnect: e.target.checked } });
  pollState();
};
document.querySelectorAll("[data-grace]").forEach((b) => {
  b.onclick = async () => {
    await api("/api/settings", { method: "POST", body: { graceStopMinutes: Number(b.dataset.grace) } });
    pollState();
  };
});
document.querySelectorAll("[data-xhttp]").forEach((b) => {
  b.onclick = async () => {
    await api("/api/settings", { method: "POST", body: { xhttpMode: b.dataset.xhttp } });
    pollState();
  };
});

$("relayFileInput").onchange = async (e) => {
  const file = e.target.files?.[0];
  if (!file) return;
  const text = await file.text();
  e.target.value = "";
  try {
    const r = await api("/api/relays", { method: "POST", body: { text } });
    closeModal();
    showToast(`${r.added} سرور واسط افزوده شد`);
    pollState();
  } catch (err) { showToast(err.message); }
};

// Boot
initStarfield();
(async () => {
  await pollState();
  await refreshCodespaces();
  refreshIp();
  state.pollTimer = setInterval(pollState, 1000);
})();
