(() => {
  "use strict";

  const state = {
    cameras: [],
    alerts: [],
    health: null,
    token: sessionStorage.getItem("spectrix-token") || "",
    operator: JSON.parse(sessionStorage.getItem("spectrix-operator") || "null"),
    activeView: "overview",
    socket: null,
    pollTimer: null,
    lastSeen: null,
    detailAlert: null
  };
  const $ = (selector, root = document) => root.querySelector(selector);
  const $$ = (selector, root = document) => [...root.querySelectorAll(selector)];

  function backendBaseUrl() {
    const override = new URLSearchParams(location.search).get("backend")
      || localStorage.getItem("spectrix-backend-url");
    if (override) {
      try {
        const url = new URL(override);
        if (url.protocol === "http:" || url.protocol === "https:") return url.origin;
      } catch (error) {
        console.warn("Ignoring invalid Spectrix backend URL.", error);
      }
    }
    if (location.protocol === "file:") return "";
    if (["3000", "5173", "5500"].includes(location.port)) {
      return `${location.protocol}//${location.hostname}:8000`;
    }
    return "";
  }

  const backendBase = backendBaseUrl();

  function authHeaders(extra = {}) {
    return state.token ? { ...extra, Authorization: `Bearer ${state.token}` } : extra;
  }

  async function api(path, options = {}) {
    if (location.protocol === "file:") {
      throw new Error("Serve the dashboard over HTTP: run the backend and open http://localhost:8000/, or use VS Code Live Server on port 5500.");
    }
    let response;
    try {
      response = await fetch(`${backendBase}${path}`, {
        ...options,
        headers: authHeaders({ ...(options.body ? { "Content-Type": "application/json" } : {}), ...(options.headers || {}) })
      });
    } catch (error) {
      const target = backendBase || location.origin;
      throw new Error(`Cannot reach the backend at ${target}. Start the Spring Boot server or check its CORS settings. (${error.message})`);
    }
    const payload = await response.json().catch(() => null);
    if (!response.ok || payload?.success === false) {
      const message = payload?.error?.message || payload?.message || `Request failed (${response.status})`;
      if (response.status === 401) {
        state.token = "";
        state.operator = null;
        sessionStorage.removeItem("spectrix-token");
        sessionStorage.removeItem("spectrix-operator");
        $("#operator-name").textContent = "Operator";
        $("#operator-role").textContent = "Console access";
        $("#operator-avatar").textContent = "OP";
        showLogin();
      }
      throw new Error(message);
    }
    return payload?.data;
  }

  function escapeHtml(value) {
    return String(value ?? "").replace(/[&<>"']/g, (char) => ({
      "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
    })[char]);
  }

  function timeAgo(value) {
    if (!value) return "just now";
    const seconds = Math.max(0, Math.floor((Date.now() - new Date(value).getTime()) / 1000));
    if (seconds < 60) return `${seconds}s ago`;
    if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
    if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
    return `${Math.floor(seconds / 86400)}d ago`;
  }

  function formatTime(value) {
    if (!value) return "—";
    return new Intl.DateTimeFormat(undefined, { hour: "2-digit", minute: "2-digit", hour12: false }).format(new Date(value));
  }

  function setConnection(connected, label) {
    const pill = $(".live-pill .live-pulse");
    pill.classList.toggle("offline", !connected);
    $("#connection-label").textContent = label;
    $("#system-dot").classList.toggle("online", connected);
    $("#system-label").textContent = connected ? "Node operational" : "Node unreachable";
    $("#system-sub").textContent = connected
      ? `${state.health?.database || "Database"} · secure link active`
      : "Waiting for backend connection";
  }

  function showToast(message, type = "success") {
    const toast = document.createElement("div");
    toast.className = `toast${type === "error" ? " error" : ""}`;
    toast.textContent = message;
    $("#toast-region").append(toast);
    window.setTimeout(() => toast.remove(), 4200);
  }

  function setModal(title, description, body, eyebrow = "SPECTRIX / OPERATIONS") {
    $("#modal-title").textContent = title;
    $("#modal-description").textContent = description;
    $("#modal-eyebrow").textContent = eyebrow;
    $("#modal-content").innerHTML = body;
    $("#modal-backdrop").hidden = false;
  }

  function closeModal() {
    $("#modal-backdrop").hidden = true;
    $("#modal-content").innerHTML = "";
  }

  function showLogin() {
    if ($("#modal-backdrop").hidden === false && $("#modal-title").textContent === "Operator sign in") return;
    setModal("Operator sign in", "Your operations workspace requires an authenticated operator.", `
      <form id="login-form">
        <div class="form-field"><label for="login-username">USERNAME</label><input id="login-username" name="username" autocomplete="username" required></div>
        <div class="form-field"><label for="login-password">PASSWORD</label><input id="login-password" name="password" type="password" autocomplete="current-password" required></div>
        <p class="modal-error" id="form-error" hidden></p>
        <div class="form-actions"><button class="button button-quiet cancel-modal" type="button">Cancel</button><button class="button button-primary" type="submit">Sign in ↗</button></div>
      </form>`, "SPECTRIX / SECURE ACCESS");
    $("#login-form").addEventListener("submit", async (event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      try {
        const result = await api("/api/auth/login", { method: "POST", body: JSON.stringify({ username: form.get("username"), password: form.get("password") }) });
        state.token = result.access_token;
        state.operator = result.operator;
        sessionStorage.setItem("spectrix-token", state.token);
        sessionStorage.setItem("spectrix-operator", JSON.stringify(state.operator));
        closeModal();
        renderOperator();
        await refreshAll();
        showToast(`Welcome back, ${state.operator.full_name || state.operator.username}.`);
      } catch (error) {
        const message = $("#form-error");
        if (message) { message.textContent = error.message; message.hidden = false; }
      }
    });
    $(".cancel-modal").addEventListener("click", closeModal);
  }

  function renderOperator() {
    if (!state.operator) return;
    const name = state.operator.full_name || state.operator.username || "Operator";
    $("#operator-name").textContent = name;
    $("#operator-role").textContent = state.operator.role || "Console access";
    $("#operator-avatar").textContent = name.split(/\s+/).slice(0, 2).map((part) => part[0]).join("").toUpperCase();
  }

  function renderMetrics() {
    const online = state.cameras.filter((camera) => camera.status?.toLowerCase() === "active").length;
    const pending = state.alerts.filter((alert) => alert.status === "Potential Event" || alert.status === "Under Review").length;
    $("#metric-online").textContent = String(online).padStart(2, "0");
    $("#metric-total").textContent = String(state.cameras.length).padStart(2, "0");
    $("#metric-pending").textContent = String(pending).padStart(2, "0");
    $("#nav-camera-count").textContent = String(state.cameras.length).padStart(2, "0");
    $("#nav-alert-count").textContent = String(pending);
    $("#queue-count").textContent = String(state.alerts.length).padStart(2, "0");
    $("#metric-camera-caption").textContent = state.cameras.length
      ? `${state.cameras.length - online} offline · ${online} active`
      : "No cameras registered yet";
    const detector = state.health?.stack?.includes("YOLO") ? "YOLO / ONNX" : "VISIONN READY";
    $("#metric-engine").textContent = state.health ? detector : "CONNECTING";
    $("#metric-engine-caption").textContent = state.health?.human_in_the_loop_enforced
      ? "Rules active · human review enforced"
      : "Backend health check pending";
  }

  function renderCameras() {
    const list = $("#camera-list");
    if (!state.cameras.length) {
      list.innerHTML = `<div class="empty-state"><span class="empty-icon">◎</span><strong>Your perimeter starts here.</strong><span>Add a camera to bring a new point of view into the network.</span></div>`;
      return;
    }
    const cameras = state.activeView === "cameras" ? state.cameras : state.cameras.slice(0, 3);
    list.innerHTML = cameras.map((camera) => {
      const active = camera.status?.toLowerCase() === "active";
      return `<div class="camera-row" data-camera-id="${escapeHtml(camera.id)}">
        <div class="camera-thumbnail"><span></span></div>
        <div class="camera-row-copy"><strong>${escapeHtml(camera.name)}</strong><small>${escapeHtml(camera.location)}</small></div>
        <div class="camera-row-meta"><span class="camera-status${active ? "" : " offline"}">${escapeHtml(camera.status || "Unknown")}</span><span class="camera-id">${escapeHtml(camera.id)}</span></div>
      </div>`;
    }).join("");
    if (state.cameras.length > cameras.length) {
      list.insertAdjacentHTML("beforeend", `<button class="more-cameras" data-view="cameras">+ ${state.cameras.length - cameras.length} more cameras · view network ↗</button>`);
      $(".more-cameras", list).addEventListener("click", () => switchView("cameras"));
    }
  }

  function eventTitle(alert) {
    const eventType = (alert.event_type || "security_event").replace(/[_-]+/g, " ");
    return eventType
      .replace(/\bloitering\b/gi, "waiting")
      .replace(/\b\w/g, (letter) => letter.toUpperCase());
  }

  function displayRuleName(value) {
    return String(value || "Activity rule").replace(/\bloitering\b/gi, "waiting");
  }

  function renderAlerts() {
    const list = $("#activity-list");
    if (!state.alerts.length) {
      list.innerHTML = `<div class="empty-state"><span class="empty-icon">◌</span><strong>All quiet, for now.</strong><span>New activity that needs a closer look will appear here.</span></div>`;
      return;
    }
    const alerts = state.activeView === "alerts" ? state.alerts : state.alerts.slice(0, 3);
    list.innerHTML = alerts.map((alert) => {
      const reviewed = alert.status !== "Potential Event";
      const camera = state.cameras.find((item) => item.id === alert.camera_id);
      return `<div class="activity-row" tabindex="0" role="button" data-alert-id="${escapeHtml(alert.id)}">
        <span class="activity-icon">${alert.event_type?.includes("removal") ? "◇" : "⌁"}</span>
        <span class="activity-copy"><strong>${escapeHtml(eventTitle(alert))}</strong><small>${escapeHtml(camera?.name || alert.camera_id || "Camera")} · ${Math.round((alert.confidence_score || 0) * 100)}% confidence</small></span>
        <span class="activity-tail"><span class="activity-time">${escapeHtml(timeAgo(alert.timestamp))}</span><span class="event-status${reviewed ? " reviewed" : ""}">${escapeHtml(alert.status || "Potential Event")}</span></span>
      </div>`;
    }).join("");
    $$(".activity-row", list).forEach((row) => {
      row.addEventListener("click", () => openAlert(row.dataset.alertId));
      row.addEventListener("keydown", (event) => {
        if (event.key === "Enter" || event.key === " ") { event.preventDefault(); openAlert(row.dataset.alertId); }
      });
    });
    if (state.alerts.length > alerts.length) {
      list.insertAdjacentHTML("beforeend", `<button class="more-cameras" data-view="alerts">+ ${state.alerts.length - alerts.length} more events · view queue ↗</button>`);
      $(".more-cameras", list).addEventListener("click", () => switchView("alerts"));
    }
  }

  function renderAll() {
    renderMetrics();
    renderCameras();
    renderAlerts();
    $("#last-update-label").textContent = state.lastSeen ? `UPDATED ${formatTime(state.lastSeen)}` : "—";
  }

  async function refreshAll() {
    try {
      const [health, cameraData, alertData] = await Promise.all([
        api("/api/health"),
        api("/api/cameras?limit=100"),
        api("/api/alerts?limit=50")
      ]);
      state.health = health;
      state.cameras = cameraData.items || [];
      state.alerts = alertData.items || [];
      state.lastSeen = new Date();
      setConnection(true, state.socket?.readyState === WebSocket.OPEN ? "LIVE" : "ONLINE");
      renderAll();
      $("#metric-engine").title = health.detector_backend || health.stack || "";
      return true;
    } catch (error) {
      setConnection(false, "OFFLINE");
      $("#camera-list").innerHTML = `<div class="error-state">Unable to reach the Spectrix backend. ${escapeHtml(error.message)}</div>`;
      $("#activity-list").innerHTML = `<div class="error-state">Live activity is unavailable until the backend reconnects.</div>`;
      $("#metric-engine-caption").textContent = "Backend connection unavailable";
      showToast(error.message, "error");
      return false;
    }
  }

  function mergeAlert(alert) {
    if (!alert || alert.id == null) return;
    const index = state.alerts.findIndex((item) => String(item.id) === String(alert.id));
    if (index >= 0) state.alerts[index] = { ...state.alerts[index], ...alert };
    else state.alerts.unshift(alert);
    state.alerts.sort((a, b) => new Date(b.timestamp || b.created_at) - new Date(a.timestamp || a.created_at));
    state.alerts = state.alerts.slice(0, 50);
    state.lastSeen = new Date();
    renderAll();
  }

  function connectSocket() {
    if (!("WebSocket" in window)) return startPolling();
    const backendUrl = new URL(backendBase || location.origin);
    const protocol = backendUrl.protocol === "https:" ? "wss:" : "ws:";
    const socket = new WebSocket(`${protocol}//${backendUrl.host}/ws/alerts`);
    state.socket = socket;
    socket.addEventListener("open", () => {
      setConnection(true, "LIVE");
      if (state.pollTimer) { clearInterval(state.pollTimer); state.pollTimer = null; }
    });
    socket.addEventListener("message", (event) => {
      try {
        const message = JSON.parse(event.data);
        if (message.event === "alert_created" || message.event === "alert_reviewed") {
          mergeAlert(message.data);
          if (message.event === "alert_created") showToast("A new event entered the incident queue.");
        }
      } catch (error) {
        console.warn("Ignored malformed alert stream message.", error);
      }
    });
    socket.addEventListener("close", () => {
      setConnection(Boolean(state.health), state.health ? "ONLINE" : "OFFLINE");
      startPolling();
      window.setTimeout(() => {
        if (state.socket === socket) connectSocket();
      }, 5000);
    });
    socket.addEventListener("error", () => socket.close());
  }

  function startPolling() {
    if (state.pollTimer) return;
    state.pollTimer = window.setInterval(async () => {
      try {
        const since = state.lastSeen ? `?since=${encodeURIComponent(state.lastSeen.toISOString())}` : "";
        const result = await api(`/api/alerts/updates${since}`);
        (result.alerts || []).forEach(mergeAlert);
        state.lastSeen = result.server_time ? new Date(result.server_time) : new Date();
        setConnection(Boolean(state.health), state.health ? "ONLINE" : "OFFLINE");
        renderAll();
      } catch (error) {
        setConnection(false, "OFFLINE");
        console.warn("Alert polling failed.", error);
      }
    }, 12000);
  }

  function openAlert(id) {
    const item = state.alerts.find((alert) => String(alert.id) === String(id));
    if (!item) return;
    state.detailAlert = item;
    setModal("Incident review", `Event ${String(item.id).padStart(5, "0")} · ${eventTitle(item)}`, `<div class="loading-state"><span class="loader"></span>Loading evidence and audit history</div>`, "SPECTRIX / HUMAN REVIEW");
    api(`/api/alerts/${encodeURIComponent(id)}`).then((alert) => {
      state.detailAlert = alert;
      renderAlertDetail(alert);
    }).catch((error) => {
      $("#modal-content").innerHTML = `<div class="error-state">${escapeHtml(error.message)}</div>`;
    });
  }

  function renderAlertDetail(alert) {
    const hasFrame = Boolean(alert.frame_media_url);
    const mediaUrl = hasFrame ? alert.frame_media_url : alert.clip_media_url;
    const media = mediaUrl
      ? `<div class="detail-hero"><img src="${escapeHtml(mediaUrl)}" alt="Annotated evidence for ${escapeHtml(eventTitle(alert))}" onerror="this.parentElement.innerHTML='<div class=&quot;detail-hero-empty&quot;>EVIDENCE FILE UNAVAILABLE</div>'"></div>`
      : `<div class="detail-hero"><div class="detail-hero-empty">NO EVIDENCE ATTACHED</div></div>`;
    const status = alert.status || "Potential Event";
    const needsReview = status === "Potential Event" || status === "Under Review";
    $("#modal-title").textContent = eventTitle(alert);
    $("#modal-description").textContent = `${alert.camera_name || alert.camera_id} · ${alert.camera_location || "Location not specified"}`;
    $("#modal-content").innerHTML = `${media}
      <div class="detail-meta"><div><small>CAPTURED</small><strong>${escapeHtml(new Date(alert.timestamp).toLocaleString())}</strong></div><div><small>CONFIDENCE</small><strong>${Math.round((alert.confidence_score || 0) * 100)}%</strong></div><div><small>RULE</small><strong>${escapeHtml(displayRuleName(alert.rule_name))}</strong></div><div><small>STATUS</small><strong>${escapeHtml(status)}</strong></div></div>
      ${needsReview ? `<div class="review-label">HUMAN REVIEW · CHOOSE AN OUTCOME</div>
      <div class="form-field review-notes"><label for="review-notes">REVIEW NOTES (OPTIONAL)</label><textarea id="review-notes" maxlength="2000" placeholder="Add context for the audit trail…"></textarea></div>
      <div class="review-actions"><button class="button" data-review="Under Review">◷ &nbsp;Under review</button><button class="button confirm" data-review="Confirmed / Genuine Incident">✓ &nbsp;Confirm incident</button><button class="button" data-review="False Alert">× &nbsp;False alert</button></div>` : `<div class="review-label">REVIEW HISTORY</div><div class="review-history">${(alert.reviews || []).map((review) => `<p>${escapeHtml(review.new_status)} · ${escapeHtml(review.operator_name || "Operator")} · ${escapeHtml(review.notes || "")}</p>`).join("") || "No review notes."}</div>`}`;
    $$("[data-review]", $("#modal-content")).forEach((button) => button.addEventListener("click", () => submitReview(alert.id, button.dataset.review)));
  }

  async function submitReview(id, status) {
    const notes = $("#review-notes")?.value?.trim() || "";
    const operatorName = state.operator?.full_name || state.operator?.username || "Operator";
    try {
      const reviewed = await api(`/api/alerts/${encodeURIComponent(id)}/review`, {
        method: "PATCH",
        body: JSON.stringify({ status, notes, operator_name: operatorName })
      });
      mergeAlert(reviewed);
      closeModal();
      showToast(`Event marked “${status}”.`);
      await refreshAll();
    } catch (error) {
      showToast(error.message, "error");
    }
  }

  function showAddCamera() {
    setModal("Add a camera", "Register a feed with the existing VisionN camera network.", `
      <form id="camera-form">
        <div class="form-grid">
          <div class="form-field"><label for="camera-id">CAMERA ID</label><input id="camera-id" name="id" placeholder="CAM-001" pattern="[A-Za-z0-9_-]+" required></div>
          <div class="form-field"><label for="camera-status">STATUS</label><select id="camera-status" name="status"><option>Active</option><option>Inactive</option><option>Maintenance</option></select></div>
          <div class="form-field full"><label for="camera-name">CAMERA NAME</label><input id="camera-name" name="name" placeholder="North entrance" required></div>
          <div class="form-field full"><label for="camera-location">LOCATION</label><input id="camera-location" name="location" placeholder="Building · floor · zone" required></div>
          <div class="form-field full"><label for="camera-source">VIDEO SOURCE PATH</label><input id="camera-source" name="source_url" placeholder="uploads/clips/entrance.mp4" required></div>
        </div>
        <p class="form-hint">Use a source path available to the backend. Live stream URLs are stored with the camera; analysis accepts a local video file.</p>
        <p class="modal-error" id="form-error" hidden></p>
        <div class="form-actions"><button class="button button-quiet cancel-modal" type="button">Cancel</button><button class="button button-primary" type="submit">Register camera ↗</button></div>
      </form>`);
    $(".cancel-modal").addEventListener("click", closeModal);
    $("#camera-form").addEventListener("submit", async (event) => {
      event.preventDefault();
      const values = Object.fromEntries(new FormData(event.currentTarget));
      try {
        await api("/api/cameras", { method: "POST", body: JSON.stringify(values) });
        closeModal();
        showToast(`${values.name} added to the camera network.`);
        await refreshAll();
      } catch (error) {
        showFormError(error);
      }
    });
  }

  function showRunAnalysis() {
    if (!state.cameras.length) {
      showToast("Add a camera before starting an analysis.", "error");
      showAddCamera();
      return;
    }
    setModal("Run analysis", "Review a video source with the configured detection and activity rules.", `
      <form id="analysis-form">
        <div class="form-field"><label for="analysis-camera">CAMERA</label><select id="analysis-camera" name="camera_id">${state.cameras.map((camera) => `<option value="${escapeHtml(camera.id)}">${escapeHtml(camera.name)} · ${escapeHtml(camera.id)}</option>`).join("")}</select></div>
        <div class="form-field"><label for="analysis-source">VIDEO PATH</label><input id="analysis-source" name="video_path" placeholder="uploads/clips/demo_restricted_zone.mp4"></div>
        <div class="form-grid">
          <div class="form-field"><label for="analysis-stride">FRAME STRIDE</label><input id="analysis-stride" name="frame_stride" type="number" min="1" max="60" value="3"></div>
          <div class="form-field"><label for="analysis-frames">MAX FRAMES</label><input id="analysis-frames" name="max_frames" type="number" min="1" max="5000" value="300"></div>
        </div>
        <p class="form-hint"><label class="inline-check"><input name="use_mock_detector" type="checkbox"> Use mock detector (offline demo)</label> &nbsp;·&nbsp; Save annotated evidence clip</p>
        <p class="modal-error" id="form-error" hidden></p>
        <div class="form-actions"><button class="button button-quiet cancel-modal" type="button">Cancel</button><button class="button button-primary" type="submit">Start analysis ↗</button></div>
      </form>`);
    $(".cancel-modal").addEventListener("click", closeModal);
    $("#analysis-form").addEventListener("submit", async (event) => {
      event.preventDefault();
      const form = new FormData(event.currentTarget);
      const source = String(form.get("video_path") || "").trim();
      const body = {
        camera_id: form.get("camera_id"),
        video_path: source || null,
        frame_stride: Number(form.get("frame_stride")),
        max_frames: Number(form.get("max_frames")),
        save_clip: true,
        use_mock_detector: form.has("use_mock_detector")
      };
      try {
        const result = await api("/api/detect", { method: "POST", body: JSON.stringify(body) });
        closeModal();
        showToast(`Analysis complete · ${result.events_triggered} event${result.events_triggered === 1 ? "" : "s"} triggered.`);
        (result.alerts_created || []).forEach(mergeAlert);
        await refreshAll();
        if (result.alerts_created?.length) openAlert(result.alerts_created[0].id);
      } catch (error) {
        showFormError(error);
      }
    });
  }

  function showFormError(error) {
    const message = $("#form-error");
    if (message) { message.textContent = error.message; message.hidden = false; }
  }

  function switchView(view) {
    state.activeView = view;
    const labels = { overview: "Overview", cameras: "Cameras", alerts: "Incident queue" };
    $("#breadcrumb-current").textContent = labels[view] || "Overview";
    $$(".nav-item[data-view]").forEach((item) => item.classList.toggle("active", item.dataset.view === view));
    $("#camera-section").classList.toggle("expanded-section", view === "cameras");
    $("#alert-section").classList.toggle("expanded-section", view === "alerts");
    renderCameras();
    renderAlerts();
    if (view === "cameras") $("#camera-section").scrollIntoView({ behavior: "smooth", block: "center" });
    if (view === "alerts") $("#alert-section").scrollIntoView({ behavior: "smooth", block: "center" });
    $("#sidebar").classList.remove("open");
  }

  function initBooks() {
    const art = $("#hero-art");
    $$(".floating-book", art).forEach((book) => {
      book.addEventListener("click", () => {
        const action = { incidents: "Incident queue opened", archive: "Archive volume selected", signals: "Signal journal selected" }[book.dataset.book];
        if (book.dataset.book === "incidents") switchView("alerts");
        else showToast(`${action} · ${state.alerts.length} recorded events.`);
      });
    });
    art.addEventListener("pointermove", (event) => {
      if (window.matchMedia("(prefers-reduced-motion: reduce)").matches || window.innerWidth < 800) return;
      const rect = art.getBoundingClientRect();
      const x = (event.clientX - rect.left) / rect.width - .5;
      const y = (event.clientY - rect.top) / rect.height - .5;
      $$(".floating-book", art).forEach((book, index) => {
        const depth = [9, 15, 6][index];
        book.style.translate = `${x * depth}px ${y * depth}px`;
      });
    });
    art.addEventListener("pointerleave", () => $$(".floating-book", art).forEach((book) => { book.style.translate = ""; }));
  }

  function initialize() {
    renderOperator();
    const today = new Date();
    $("#current-date").textContent = new Intl.DateTimeFormat(undefined, { weekday: "long", month: "long", day: "numeric" }).format(today).toUpperCase();
    $("#current-year").textContent = today.getFullYear();
    $("#clock").textContent = new Intl.DateTimeFormat(undefined, { hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false }).format(new Date());
    window.setInterval(() => {
      $("#clock").textContent = new Intl.DateTimeFormat(undefined, { hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false }).format(new Date());
      $$(".activity-time").forEach((time, index) => {
        const alert = state.alerts[state.activeView === "alerts" ? index : index];
        if (alert) time.textContent = timeAgo(alert.timestamp);
      });
    }, 1000);
    $("#modal-close").addEventListener("click", closeModal);
    $("#modal-backdrop").addEventListener("click", (event) => { if (event.target === $("#modal-backdrop")) closeModal(); });
    document.addEventListener("keydown", (event) => { if (event.key === "Escape") closeModal(); });
    $("#refresh-button").addEventListener("click", refreshAll);
    $("#add-camera-button").addEventListener("click", showAddCamera);
    $("#run-scan-button").addEventListener("click", showRunAnalysis);
    $("#scan-nav").addEventListener("click", showRunAnalysis);
    $("#hero-review-button").addEventListener("click", () => switchView("alerts"));
    $("#mobile-menu").addEventListener("click", () => $("#sidebar").classList.toggle("open"));
    $("#operator-button").addEventListener("click", () => {
      if (state.operator) {
        state.token = "";
        state.operator = null;
        sessionStorage.removeItem("spectrix-token");
        sessionStorage.removeItem("spectrix-operator");
        $("#operator-name").textContent = "Operator";
        $("#operator-role").textContent = "Console access";
        $("#operator-avatar").textContent = "OP";
        showToast("Operator signed out.");
      } else showLogin();
    });
    $$(".nav-item[data-view], [data-view].text-action, .view-all").forEach((button) => button.addEventListener("click", () => switchView(button.dataset.view)));
    $$(".floating-book").forEach((book) => {
      book.addEventListener("focus", () => book.style.animationPlayState = "paused");
      book.addEventListener("blur", () => book.style.animationPlayState = "");
    });
    initBooks();
    refreshAll().then((connected) => {
      if (!connected) startPolling();
      connectSocket();
    });
  }

  initialize();
})();
