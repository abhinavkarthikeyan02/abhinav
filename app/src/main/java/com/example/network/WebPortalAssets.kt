package com.example.network

/**
 * Self-contained, 100% offline HTML/CSS/JS portal served directly over the local Wi-Fi network.
 *
 * Strictly exposes Student and Teacher login ONLY.
 * Admin login and user account management are never served or accepted over Wi-Fi.
 */
object WebPortalAssets {

    private const val SHARED_CSS = """
:root {
  --navy: #102A43;
  --cobalt: #1D6FEB;
  --cobalt-soft: #E0ECFF;
  --bg: #F4F6FA;
  --card: #FFFFFF;
  --text: #0F172A;
  --muted: #475569;
  --border: #CBD5E1;
  --ok: #059669;
  --ok-bg: #D1FAE5;
  --warn: #D97706;
  --warn-bg: #FEF3C7;
  --bad: #DC2626;
  --bad-bg: #FEE2E2;
  --mono: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  --sans: system-ui, -apple-system, "Segoe UI", Roboto, sans-serif;
}
* { box-sizing: border-box; }
body {
  margin: 0;
  font-family: var(--sans);
  background: var(--bg);
  color: var(--text);
  line-height: 1.45;
  -webkit-font-smoothing: antialiased;
}
.topbar {
  background: var(--navy);
  color: #fff;
  padding: 14px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.brand { display: flex; align-items: center; gap: 10px; font-weight: 700; font-size: 18px; letter-spacing: -0.02em; }
.badge {
  font-family: var(--mono);
  font-size: 11px;
  font-weight: 600;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(110, 231, 183, 0.16);
  color: #6EE7B7;
  letter-spacing: 0.04em;
}
.container { max-width: 960px; margin: 24px auto; padding: 0 16px 40px; }
.narrow { max-width: 520px; }
.card {
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: 16px;
  padding: 20px;
  box-shadow: 0 2px 8px rgba(16, 42, 67, 0.05);
  margin-bottom: 16px;
}
h1, h2, h3 { margin: 0 0 8px; letter-spacing: -0.02em; }
h1 { font-size: 24px; }
h2 { font-size: 18px; }
.muted { color: var(--muted); font-size: 13px; }
.mono { font-family: var(--mono); }
label { display: block; font-size: 13px; font-weight: 600; margin: 12px 0 4px; color: var(--navy); }
input, select, textarea {
  width: 100%;
  padding: 10px 12px;
  font: inherit;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: #fff;
  color: var(--text);
}
input:focus, select:focus, textarea:focus {
  outline: 2px solid var(--cobalt);
  border-color: var(--cobalt);
}
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border: 0;
  border-radius: 10px;
  padding: 10px 16px;
  font: inherit;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
  background: var(--cobalt);
  color: #fff;
  min-height: 42px;
}
.btn:hover { filter: brightness(0.95); }
.btn:disabled { opacity: 0.55; cursor: not-allowed; }
.btn-full { width: 100%; margin-top: 14px; }
.btn-outline { background: #fff; color: var(--navy); border: 1px solid var(--border); }
.btn-ok { background: var(--ok); }
.btn-bad { background: var(--bad); }
.row { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
.between { justify-content: space-between; }
.grid-2 { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; }
.grid-4 { display: grid; grid-template-columns: repeat(auto-fit, minmax(140px, 1fr)); gap: 10px; }
.kpi {
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: 14px;
  padding: 14px;
}
.kpi .label { font-size: 12px; color: var(--muted); }
.kpi .val { font-family: var(--mono); font-size: 24px; font-weight: 700; color: var(--navy); margin-top: 4px; }
.alert {
  padding: 12px 14px;
  border-radius: 12px;
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 14px;
}
.alert-bad { background: var(--bad-bg); color: #991B1B; border: 1px solid #FCA5A5; }
.alert-ok { background: var(--ok-bg); color: #065F46; border: 1px solid #6EE7B7; }
.alert-warn { background: var(--warn-bg); color: #92400E; border: 1px solid #FCD34D; }
.hidden { display: none !important; }
.role-switch {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  background: #E8EEF5;
  padding: 5px;
  border-radius: 12px;
  margin-bottom: 18px;
}
.role-btn {
  border: 0;
  border-radius: 9px;
  padding: 10px;
  font: inherit;
  font-size: 14px;
  font-weight: 700;
  cursor: pointer;
  background: transparent;
  color: var(--muted);
}
.role-btn.active {
  background: #fff;
  color: var(--navy);
  box-shadow: 0 1px 4px rgba(16, 42, 67, 0.12);
}
.tabs { display: flex; gap: 6px; flex-wrap: wrap; margin-bottom: 16px; }
.tab {
  padding: 8px 14px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: #fff;
  color: var(--navy);
  font-weight: 600;
  font-size: 13px;
  cursor: pointer;
}
.tab.active { background: var(--cobalt); color: #fff; border-color: var(--cobalt); }
.pill {
  display: inline-block;
  font-family: var(--mono);
  font-size: 11px;
  font-weight: 700;
  padding: 3px 8px;
  border-radius: 999px;
  background: #E2E8F0;
  color: var(--navy);
}
.pill-ok { background: var(--ok-bg); color: #065F46; }
.pill-warn { background: var(--warn-bg); color: #92400E; }
.pill-bad { background: var(--bad-bg); color: #991B1B; }
.pill-info { background: var(--cobalt-soft); color: #0D2B63; }
table { width: 100%; border-collapse: collapse; font-size: 13px; }
th, td { text-align: left; padding: 10px 8px; border-bottom: 1px solid #E2E8F0; vertical-align: top; }
th { font-size: 11px; text-transform: uppercase; letter-spacing: 0.04em; color: var(--muted); }
.table-wrap { overflow-x: auto; }
.opt {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: 12px;
  border: 1px solid var(--border);
  background: #fff;
  cursor: pointer;
  margin-bottom: 10px;
  user-select: none;
}
.opt.selected { border: 2px solid var(--cobalt); background: var(--cobalt-soft); }
.opt-letter {
  width: 30px; height: 30px;
  border-radius: 999px;
  background: #E2E8F0;
  display: flex; align-items: center; justify-content: center;
  font-family: var(--mono); font-weight: 700; flex-shrink: 0;
}
.opt.selected .opt-letter { background: var(--cobalt); color: #fff; }
.jump-row { display: flex; flex-wrap: wrap; gap: 6px; margin-bottom: 12px; }
.jump-btn {
  width: 38px; height: 38px;
  border-radius: 8px;
  border: 1px solid var(--border);
  background: #fff;
  font-family: var(--mono);
  font-weight: 700;
  cursor: pointer;
}
.jump-btn.answered { background: var(--ok-bg); color: #065F46; border-color: #6EE7B7; }
.jump-btn.current { background: var(--cobalt); color: #fff; border-color: var(--cobalt); }
.timer {
  font-family: var(--mono);
  font-size: 20px;
  font-weight: 700;
  padding: 6px 14px;
  border-radius: 10px;
  background: var(--cobalt-soft);
  color: #0D2B63;
}
.timer.warn { background: var(--warn-bg); color: #92400E; }
.timer.bad { background: var(--bad-bg); color: #991B1B; }
.no-select { user-select: none; -webkit-user-select: none; }
"""

    /**
     * Unified Student & Teacher Wi-Fi login portal.
     * Deliberately excludes any Admin login tab, link, or UI control.
     */
    val PORTAL_HTML: String = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Nexus Exam — Student & Teacher Login</title>
<style>$SHARED_CSS</style>
</head>
<body>
<div class="topbar">
  <div class="brand">Nexus <span class="badge">OFFLINE WI-FI</span></div>
  <button class="btn btn-outline hidden" id="logoutBtn" style="padding:6px 12px;min-height:34px;font-size:12px">Log Out</button>
</div>

<div class="container narrow" id="appRoot">
  <div id="errBox" class="alert alert-bad hidden"></div>
  <div id="okBox" class="alert alert-ok hidden"></div>

  <!-- Unified Student & Teacher Login (NO Admin login on Wi-Fi) -->
  <div class="card" id="authCard">
    <div class="role-switch">
      <button type="button" class="role-btn active" id="roleStudentBtn">Student Login</button>
      <button type="button" class="role-btn" id="roleTeacherBtn">Teacher Login</button>
    </div>

    <div id="studentLoginPane">
      <h1>Student Login</h1>
      <p class="muted">Enter the one-time session token from the host screen and your Student credentials.</p>
      <label for="tokenInput">Session Token</label>
      <input id="tokenInput" class="mono" placeholder="e.g. ABCD1234EFGH" autocomplete="off">
      <label for="userInput">Student Username</label>
      <input id="userInput" placeholder="Username" autocomplete="username">
      <label for="passInput">Password</label>
      <input id="passInput" type="password" placeholder="Password" autocomplete="current-password">
      <button class="btn btn-full" id="studentLoginBtn">Sign In & Join Lobby</button>
    </div>

    <div id="teacherLoginPane" class="hidden">
      <h1>Teacher Login</h1>
      <p class="muted">Monitor live students, view violation alerts, manage questions, and export CSV results.</p>
      <label for="tUser">Teacher Username</label>
      <input id="tUser" placeholder="Username" autocomplete="username">
      <label for="tPass">Password</label>
      <input id="tPass" type="password" placeholder="Password" autocomplete="current-password">
      <button class="btn btn-full" id="teacherLoginBtn">Open Teacher Console</button>
    </div>
  </div>

  <!-- Student Views -->
  <div class="card hidden" id="lobbyCard">
    <span class="pill pill-info" id="lobbyStudentBadge">CONNECTED</span>
    <h1 id="lobbyTitle" style="margin-top:10px">Exam Lobby</h1>
    <p class="muted" id="lobbyMeta"></p>
    <div class="alert alert-warn" style="margin-top:14px">Waiting for the teacher to start the test. Keep this tab open.</div>
    <button class="btn btn-outline btn-full" id="lobbyLeaveBtn">Leave Lobby</button>
  </div>

  <div class="card hidden" id="gateCard">
    <h1>Fullscreen Lock Required</h1>
    <p class="muted">The test has started! Click below to enter fullscreen mode. Exiting fullscreen, switching tabs, or minimizing the window logs a violation, alerts the teacher, and auto-submits immediately.</p>
    <button class="btn btn-full" id="enterExamBtn">Enter Fullscreen & Start Test</button>
  </div>

  <div class="hidden no-select" id="examWrap">
    <div class="card">
      <div class="row between" style="margin-bottom:10px">
        <span class="pill pill-ok">LOCKED</span>
        <span class="muted mono" id="saveStatus"></span>
        <span class="timer" id="timerBadge">00:00</span>
      </div>
      <div class="jump-row" id="jumpRow"></div>
      <p class="muted" id="qCounter"></p>
      <h2 id="qPrompt" style="margin-bottom:14px"></h2>
      <div id="optionsList"></div>
      <div class="row between" style="margin-top:12px">
        <button class="btn btn-outline" id="prevBtn">Previous</button>
        <button class="btn" id="nextBtn">Next</button>
        <button class="btn btn-ok hidden" id="submitBtn">Submit Test</button>
      </div>
    </div>
  </div>

  <div class="card hidden" id="resultCard" style="text-align:center">
    <span class="pill pill-ok" id="resultPill">SUBMITTED</span>
    <h1 id="resultTitle" style="margin-top:12px">Test Submitted</h1>
    <p class="muted" id="resultSubtitle"></p>
    <div id="resultNotice" class="alert alert-bad hidden" style="margin-top:12px"></div>
    <div class="kpi" style="margin:18px 0">
      <div class="label">YOUR SCORE</div>
      <div class="val" id="scoreValue" style="font-size:36px;color:var(--cobalt)">—</div>
      <div class="muted" id="submittedTime"></div>
    </div>
    <button class="btn btn-outline btn-full" id="doneBtn">Sign Out</button>
  </div>

  <!-- Teacher Console (NO Users / Account Management) -->
  <div class="hidden" id="teacherWrap">
    <div id="alertToast" class="alert alert-bad hidden"></div>
    <div class="tabs" id="tTabs">
      <button type="button" class="tab active" data-tab="live">Live Monitor</button>
      <button type="button" class="tab" data-tab="results">Results & CSV</button>
      <button type="button" class="tab" data-tab="questions">Questions</button>
    </div>

    <div id="t-live">
      <div class="grid-4" style="margin-bottom:14px">
        <div class="kpi"><div class="label">Status</div><div class="val" id="liveStatus" style="font-size:18px">—</div></div>
        <div class="kpi"><div class="label">Joined / Max</div><div class="val" id="liveCap">0/61</div></div>
        <div class="kpi"><div class="label">Time Left</div><div class="val" id="liveTimer">—</div></div>
        <div class="kpi"><div class="label">Violations</div><div class="val" id="liveViol" style="color:var(--bad)">0</div></div>
      </div>
      <div class="card">
        <div class="row between">
          <div>
            <h2 id="liveTestTitle">Active Test</h2>
            <p class="muted mono" id="studentShareUrl"></p>
          </div>
          <div class="row">
            <button class="btn btn-ok" id="startTestBtn">Start Test</button>
            <button class="btn btn-bad" id="endTestBtn">End Test</button>
          </div>
        </div>
      </div>
      <div class="card">
        <h2>Connected Students</h2>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Student</th><th>Status</th><th>Answered</th><th>Score</th><th>Alerts</th></tr></thead>
            <tbody id="liveTableBody"></tbody>
          </table>
        </div>
      </div>
    </div>

    <div id="t-results" class="hidden">
      <div class="card">
        <div class="row between" style="margin-bottom:10px">
          <h2>Results & Violations</h2>
          <button class="btn" id="csvBtn">Download CSV</button>
        </div>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Student</th><th>Status</th><th>Score</th><th>Submitted</th><th>Violations</th></tr></thead>
            <tbody id="resultsTableBody"></tbody>
          </table>
        </div>
      </div>
    </div>

    <div id="t-questions" class="hidden">
      <div class="card">
        <h2>Add 1-Mark MCQ Question</h2>
        <label>Question Prompt</label>
        <textarea id="qPromptIn" rows="2"></textarea>
        <div class="grid-2">
          <div><label>Option A</label><input id="optAIn"></div>
          <div><label>Option B</label><input id="optBIn"></div>
          <div><label>Option C</label><input id="optCIn"></div>
          <div><label>Option D</label><input id="optDIn"></div>
        </div>
        <label>Correct Answer</label>
        <select id="correctIn">
          <option value="0">Option A</option>
          <option value="1">Option B</option>
          <option value="2">Option C</option>
          <option value="3">Option D</option>
        </select>
        <button class="btn" id="addQBtn" style="margin-top:12px">Add Question to Bank</button>
      </div>
      <div class="card">
        <h2>Question Bank</h2>
        <div class="table-wrap">
          <table>
            <thead><tr><th>Prompt</th><th>Correct</th></tr></thead>
            <tbody id="qTableBody"></tbody>
          </table>
        </div>
      </div>
    </div>
  </div>
</div>

<script>
(function() {
  "use strict";
  const LETTERS = ["A", "B", "C", "D"];
  const params = new URLSearchParams(window.location.search);
  const el = (id) => document.getElementById(id);

  let mode = window.location.pathname === "/teacher" || params.get("role") === "teacher" ? "teacher" : "student";
  let sState = {
    token: (params.get("token") || "").trim().toUpperCase(),
    bearer: "",
    studentName: "",
    exam: null,
    answers: {},
    qIndex: 0,
    remaining: 0,
    active: false,
    submitting: false,
    violationSent: false,
    pollTimer: null,
    clockTimer: null,
  };
  let tState = { token: "", pollHandle: null, lastViolations: 0 };

  if (sState.token) el("tokenInput").value = sState.token;

  function showErr(msg) {
    const b = el("errBox");
    if (!msg) { b.classList.add("hidden"); b.textContent = ""; return; }
    b.textContent = msg; b.classList.remove("hidden");
  }
  function showOk(msg) {
    const b = el("okBox");
    if (!msg) { b.classList.add("hidden"); b.textContent = ""; return; }
    b.textContent = msg; b.classList.remove("hidden");
    setTimeout(() => b.classList.add("hidden"), 3000);
  }
  function showOnly(id) {
    ["authCard", "lobbyCard", "gateCard", "examWrap", "resultCard", "teacherWrap"].forEach((cid) => {
      el(cid).classList.toggle("hidden", cid !== id);
    });
  }
  function switchRoleTab(target) {
    mode = target;
    showErr("");
    el("roleStudentBtn").classList.toggle("active", target === "student");
    el("roleTeacherBtn").classList.toggle("active", target === "teacher");
    el("studentLoginPane").classList.toggle("hidden", target !== "student");
    el("teacherLoginPane").classList.toggle("hidden", target !== "teacher");
  }
  if (window.location.pathname.indexOf("/teacher") === 0) switchRoleTab("teacher");
  function fmtTime(sec) {
    const s = Math.max(0, Math.floor(sec));
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60;
    const p = (n) => String(n).padStart(2, "0");
    return h > 0 ? h + ":" + p(m) + ":" + p(r) : p(m) + ":" + p(r);
  }
  function addTd(tr, text, cls) {
    const td = document.createElement("td");
    td.textContent = text;
    if (cls) td.className = cls;
    tr.appendChild(td);
    return td;
  }

  // --- Student API ---
  async function studentApi(method, path, body) {
    const headers = { "X-Nexus-Token": sState.token, "Accept": "application/json" };
    if (sState.bearer) headers["Authorization"] = "Bearer " + sState.bearer;
    if (body) headers["Content-Type"] = "application/json";
    const res = await fetch(path, { method, headers, body: body ? JSON.stringify(body) : undefined });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
    return data;
  }

  async function doStudentLogin() {
    showErr("");
    sState.token = el("tokenInput").value.trim().toUpperCase();
    const username = el("userInput").value.trim();
    const password = el("passInput").value;
    if (!sState.token || !username || !password) {
      showErr("Enter session token, username, and password."); return;
    }
    el("studentLoginBtn").disabled = true;
    try {
      const res = await studentApi("POST", "/api/login", { username, password });
      sState.bearer = res.authToken;
      sState.studentName = res.displayName;
      sState.violationSent = false;
      await pollStudentState();
      scheduleStudentPoll();
    } catch (e) {
      showErr(e.message);
    } finally {
      el("studentLoginBtn").disabled = false;
    }
  }

  function scheduleStudentPoll() {
    clearTimeout(sState.pollTimer);
    if (!sState.bearer) return;
    const base = sState.active ? 4500 : 2200;
    const jitter = Math.floor(Math.random() * 1200);
    sState.pollTimer = setTimeout(async () => {
      await pollStudentState();
      if (sState.bearer && el("resultCard").classList.contains("hidden")) scheduleStudentPoll();
    }, base + jitter);
  }

  async function pollStudentState() {
    if (!sState.bearer) return;
    try {
      const remote = await studentApi("GET", "/api/state");
      sState.exam = remote;
      sState.remaining = remote.remainingSeconds || 0;
      const done = remote.participantStatus === "SUBMITTED" || remote.participantStatus === "AUTO_SUBMITTED";
      if (done || remote.status === "ENDED") {
        stopStudentTimers();
        exitFullscreenSafe();
        renderResult(remote);
        return;
      }
      if (remote.savedAnswers) {
        Object.keys(remote.savedAnswers).forEach((k) => {
          if (sState.answers[k] === undefined) sState.answers[k] = remote.savedAnswers[k];
        });
      }
      if (remote.status === "ACTIVE") {
        if (sState.active) {
          el("appRoot").classList.remove("narrow");
          showOnly("examWrap");
          renderQuestion();
        } else {
          showOnly("gateCard");
        }
      } else {
        el("lobbyStudentBadge").textContent = "CONNECTED • " + sState.studentName;
        el("lobbyTitle").textContent = remote.testTitle || "Exam Lobby";
        el("lobbyMeta").textContent = (remote.totalQuestions || 0) + " questions • " + (remote.durationMinutes || 0) + " min limit • 1 mark each";
        showOnly("lobbyCard");
      }
    } catch (e) { showErr(e.message); }
  }

  function startStudentClock() {
    clearInterval(sState.clockTimer);
    sState.clockTimer = setInterval(() => {
      if (!sState.active) return;
      sState.remaining = Math.max(0, sState.remaining - 1);
      updateTimerBadge();
      if (sState.remaining === 0 && !sState.submitting) submitExam(true, "Time limit expired.");
    }, 1000);
  }
  function updateTimerBadge() {
    const t = el("timerBadge");
    t.textContent = fmtTime(sState.remaining);
    t.className = "timer" + (sState.remaining <= 30 ? " bad" : sState.remaining <= 120 ? " warn" : "");
  }
  function stopStudentTimers() {
    clearTimeout(sState.pollTimer);
    clearInterval(sState.clockTimer);
    sState.active = false;
  }

  async function enterExam() {
    showErr("");
    try { if (document.documentElement.requestFullscreen) await document.documentElement.requestFullscreen(); } catch (_) {}
    sState.active = true;
    el("appRoot").classList.remove("narrow");
    showOnly("examWrap");
    renderQuestion();
    startStudentClock();
  }

  function renderQuestion() {
    const qs = (sState.exam && sState.exam.questions) || [];
    if (!qs.length) return;
    if (sState.qIndex >= qs.length) sState.qIndex = qs.length - 1;
    const q = qs[sState.qIndex];
    updateTimerBadge();
    el("qCounter").textContent = "Question " + (sState.qIndex + 1) + " of " + qs.length;
    el("qPrompt").textContent = q.prompt;

    const jump = el("jumpRow"); jump.textContent = "";
    qs.forEach((item, idx) => {
      const b = document.createElement("button");
      b.type = "button";
      b.className = "jump-btn" + (idx === sState.qIndex ? " current" : (sState.answers[item.id] !== undefined ? " answered" : ""));
      b.textContent = String(idx + 1);
      b.addEventListener("click", () => { sState.qIndex = idx; renderQuestion(); });
      jump.appendChild(b);
    });

    const opts = el("optionsList"); opts.textContent = "";
    q.options.forEach((optText, idx) => {
      const row = document.createElement("div");
      row.className = "opt" + (sState.answers[q.id] === idx ? " selected" : "");
      const letter = document.createElement("div");
      letter.className = "opt-letter"; letter.textContent = LETTERS[idx] || "?";
      const text = document.createElement("div");
      text.textContent = optText;
      row.appendChild(letter); row.appendChild(text);
      row.addEventListener("click", () => saveAnswer(q.id, idx));
      opts.appendChild(row);
    });

    el("prevBtn").disabled = sState.qIndex === 0;
    const isLast = sState.qIndex === qs.length - 1;
    el("nextBtn").classList.toggle("hidden", isLast);
    el("submitBtn").classList.toggle("hidden", !isLast);
    const ansCount = qs.filter((it) => sState.answers[it.id] !== undefined).length;
    el("submitBtn").textContent = "Submit (" + ansCount + "/" + qs.length + ")";
  }

  async function saveAnswer(qId, optIdx) {
    sState.answers[qId] = optIdx;
    renderQuestion();
    el("saveStatus").textContent = "Saving...";
    try {
      await studentApi("POST", "/api/answer", { questionId: qId, selectedOptionIndex: optIdx });
      el("saveStatus").textContent = "Saved";
    } catch (e) {
      el("saveStatus").textContent = "Save failed";
      showErr(e.message);
    }
  }

  async function submitExam(auto, reasonMsg) {
    if (sState.submitting) return;
    sState.submitting = true;
    stopStudentTimers();
    exitFullscreenSafe();
    try {
      const res = await studentApi("POST", "/api/submit", { autoSubmitted: !!auto });
      renderResult(res, reasonMsg);
    } catch (e) {
      showErr(e.message);
    } finally {
      sState.submitting = false;
    }
  }

  async function triggerViolation(reason, detail) {
    if (!sState.active || sState.submitting || sState.violationSent) return;
    sState.violationSent = true;
    sState.submitting = true;
    stopStudentTimers();
    exitFullscreenSafe();
    try {
      const res = await studentApi("POST", "/api/violation", { reason, detail });
      renderResult(res, "Violation detected (" + detail + ") — exam auto-submitted and teacher alerted.");
    } catch (e) {
      renderResult({ testTitle: sState.exam?.testTitle || "Exam", participantStatus: "AUTO_SUBMITTED", totalQuestions: 0 }, e.message);
    } finally {
      sState.submitting = false;
    }
  }

  function exitFullscreenSafe() {
    try { if (document.fullscreenElement && document.exitFullscreen) document.exitFullscreen(); } catch (_) {}
  }

  function renderResult(res, notice) {
    el("appRoot").classList.add("narrow");
    showOnly("resultCard");
    const isAuto = res.participantStatus === "AUTO_SUBMITTED" || !!notice;
    const pill = el("resultPill");
    pill.textContent = isAuto ? "AUTO SUBMITTED" : "SUBMITTED";
    pill.className = "pill " + (isAuto ? "pill-warn" : "pill-ok");
    el("resultTitle").textContent = isAuto ? "Test Auto-Submitted" : "Test Submitted";
    el("resultSubtitle").textContent = res.testTitle || "";
    el("scoreValue").textContent = (res.score !== undefined && res.score !== null) ? (res.score + " / " + res.totalQuestions) : "Recorded";
    el("submittedTime").textContent = res.submittedAt ? ("Submitted: " + new Date(res.submittedAt).toLocaleTimeString()) : "";
    const nb = el("resultNotice");
    if (notice) { nb.textContent = notice; nb.classList.remove("hidden"); } else { nb.classList.add("hidden"); }
  }

  // --- Teacher API (NO Admin login or user management allowed over Wi-Fi) ---
  async function teacherApi(method, path, body) {
    const headers = { "Accept": "application/json" };
    if (tState.token) headers["Authorization"] = "Bearer " + tState.token;
    if (body) headers["Content-Type"] = "application/json";
    const res = await fetch(path, { method, headers, body: body ? JSON.stringify(body) : undefined });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) throw new Error(data.error || ("HTTP " + res.status));
    return data;
  }

  async function doTeacherLogin() {
    showErr("");
    el("teacherLoginBtn").disabled = true;
    try {
      const res = await teacherApi("POST", "/api/staff/login", {
        username: el("tUser").value.trim(),
        password: el("tPass").value,
      });
      tState.token = res.authToken;
      el("appRoot").classList.remove("narrow");
      el("logoutBtn").classList.remove("hidden");
      showOnly("teacherWrap");
      await refreshTeacherOverview();
      tState.pollHandle = setInterval(refreshTeacherOverview, 2500);
    } catch (e) {
      showErr(e.message);
    } finally {
      el("teacherLoginBtn").disabled = false;
    }
  }

  async function refreshTeacherOverview() {
    if (!tState.token) return;
    try {
      const data = await teacherApi("GET", "/api/staff/overview");
      el("liveTestTitle").textContent = data.testTitle;
      el("liveStatus").textContent = data.status;
      el("liveCap").textContent = data.connectedCount + "/" + data.maxStudents;
      const isStandby = data.status === "STANDBY" || data.standby === true;
      el("liveTimer").textContent = data.status === "ACTIVE" ? fmtTime(data.remainingSeconds) : (isStandby ? "—" : (data.durationMinutes + "m"));
      el("liveViol").textContent = String(data.violations.length);
      el("studentShareUrl").textContent = isStandby
        ? "Waiting for host phone to launch a test. You can add questions now in the Questions tab."
        : ("Student URL: " + window.location.origin + "/?token=" + data.sessionToken);
      el("startTestBtn").classList.toggle("hidden", isStandby || data.status === "ACTIVE" || data.status === "ENDED");
      el("endTestBtn").classList.toggle("hidden", isStandby || data.status !== "ACTIVE");

      if (data.violations.length > tState.lastViolations) {
        const latest = data.violations[0];
        const toast = el("alertToast");
        toast.textContent = "VIOLATION ALERT: " + latest.studentName + " — " + latest.reason + " (auto-submitted)";
        toast.classList.remove("hidden");
      }
      tState.lastViolations = data.violations.length;

      const lt = el("liveTableBody"); lt.textContent = "";
      const rt = el("resultsTableBody"); rt.textContent = "";
      data.participants.forEach((p) => {
        const tr = document.createElement("tr");
        addTd(tr, p.displayName + " (@" + p.username + ")");
        addTd(tr, p.status, "mono");
        addTd(tr, p.answeredCount + "/" + p.totalQuestions, "mono");
        addTd(tr, p.score !== null && p.score !== undefined ? (p.score + "/" + p.totalQuestions) : "—", "mono");
        addTd(tr, String(p.violationCount), "mono");
        lt.appendChild(tr);

        const rtr = document.createElement("tr");
        addTd(rtr, p.displayName + " (@" + p.username + ")");
        addTd(rtr, p.status, "mono");
        addTd(rtr, p.score !== null && p.score !== undefined ? (p.score + "/" + p.totalQuestions) : "—", "mono");
        addTd(rtr, p.submittedAt ? new Date(p.submittedAt).toLocaleString() : "—");
        addTd(rtr, String(p.violationCount), "mono");
        rt.appendChild(rtr);
      });
    } catch (e) { showErr(e.message); }
  }

  async function refreshQuestions() {
    try {
      const data = await teacherApi("GET", "/api/staff/questions");
      const tb = el("qTableBody"); tb.textContent = "";
      data.questions.forEach((q) => {
        const tr = document.createElement("tr");
        addTd(tr, q.prompt);
        addTd(tr, LETTERS[q.correctOptionIndex] || "?", "mono");
        tb.appendChild(tr);
      });
    } catch (e) { showErr(e.message); }
  }

  async function downloadCsv() {
    try {
      const res = await fetch("/api/staff/results.csv", { headers: { "Authorization": "Bearer " + tState.token } });
      if (!res.ok) throw new Error("Could not export CSV");
      const blob = await res.blob();
      const url = URL.createObjectURL(blob);
      const a = document.createElement("a");
      a.href = url; a.download = "nexus_results.csv"; a.click();
      URL.revokeObjectURL(url);
      showOk("CSV downloaded.");
    } catch (e) { showErr(e.message); }
  }

  function resetAll() {
    stopStudentTimers();
    clearInterval(tState.pollHandle);
    exitFullscreenSafe();
    sState.bearer = ""; sState.exam = null; sState.answers = {}; sState.qIndex = 0; sState.violationSent = false;
    tState.token = ""; tState.pollHandle = null; tState.lastViolations = 0;
    el("logoutBtn").classList.add("hidden");
    el("appRoot").classList.add("narrow");
    showErr("");
    showOnly("authCard");
  }

  // Anti-cheat listeners while student exam is active
  document.addEventListener("visibilitychange", () => {
    if (document.hidden && sState.active) triggerViolation("APP_BACKGROUNDED", "Left browser tab");
  });
  window.addEventListener("blur", () => {
    if (sState.active) triggerViolation("FOCUS_LOST", "Switched browser window");
  });
  document.addEventListener("fullscreenchange", () => {
    if (!document.fullscreenElement && sState.active) triggerViolation("UNPINNED", "Exited fullscreen mode");
  });
  document.addEventListener("contextmenu", (e) => { if (sState.active) e.preventDefault(); });
  document.addEventListener("copy", (e) => { if (sState.active) e.preventDefault(); });

  el("roleStudentBtn").addEventListener("click", () => switchRoleTab("student"));
  el("roleTeacherBtn").addEventListener("click", () => switchRoleTab("teacher"));
  el("studentLoginBtn").addEventListener("click", doStudentLogin);
  el("passInput").addEventListener("keydown", (e) => { if (e.key === "Enter") doStudentLogin(); });
  el("teacherLoginBtn").addEventListener("click", doTeacherLogin);
  el("tPass").addEventListener("keydown", (e) => { if (e.key === "Enter") doTeacherLogin(); });
  el("enterExamBtn").addEventListener("click", enterExam);
  el("prevBtn").addEventListener("click", () => { if (sState.qIndex > 0) { sState.qIndex--; renderQuestion(); } });
  el("nextBtn").addEventListener("click", () => { sState.qIndex++; renderQuestion(); });
  el("submitBtn").addEventListener("click", () => {
    if (window.confirm("Submit your test now? Only one attempt is allowed.")) submitExam(false);
  });
  el("lobbyLeaveBtn").addEventListener("click", resetAll);
  el("doneBtn").addEventListener("click", resetAll);
  el("logoutBtn").addEventListener("click", resetAll);

  el("tTabs").addEventListener("click", (e) => {
    const btn = e.target.closest(".tab");
    if (!btn) return;
    const target = btn.getAttribute("data-tab");
    document.querySelectorAll("#tTabs .tab").forEach((b) => b.classList.toggle("active", b === btn));
    ["live", "results", "questions"].forEach((t) => el("t-" + t).classList.toggle("hidden", t !== target));
    if (target === "questions") refreshQuestions();
    if (target === "live" || target === "results") refreshTeacherOverview();
  });
  el("startTestBtn").addEventListener("click", async () => {
    try { await teacherApi("POST", "/api/staff/start", {}); showOk("Test started!"); refreshTeacherOverview(); } catch (e) { showErr(e.message); }
  });
  el("endTestBtn").addEventListener("click", async () => {
    if (!window.confirm("End the test now and auto-grade unsubmitted students?")) return;
    try { await teacherApi("POST", "/api/staff/end", {}); showOk("Test ended."); refreshTeacherOverview(); } catch (e) { showErr(e.message); }
  });
  el("csvBtn").addEventListener("click", downloadCsv);
  el("addQBtn").addEventListener("click", async () => {
    try {
      await teacherApi("POST", "/api/staff/questions", {
        prompt: el("qPromptIn").value,
        options: [el("optAIn").value, el("optBIn").value, el("optCIn").value, el("optDIn").value],
        correctOptionIndex: Number(el("correctIn").value),
      });
      el("qPromptIn").value = ""; el("optAIn").value = ""; el("optBIn").value = ""; el("optCIn").value = ""; el("optDIn").value = "";
      showOk("Question added.");
      refreshQuestions();
    } catch (e) { showErr(e.message); }
  });

  switchRoleTab(mode);
})();
</script>
</body>
</html>"""
}
