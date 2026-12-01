// Trivium · Panel de Padres (Fase B, solo lectura)
// Firebase por CDN (sin build). Requiere dashboard/firebase-config.js (ver example).

import { initializeApp } from "https://www.gstatic.com/firebasejs/10.12.2/firebase-app.js";
import {
  getAuth, onAuthStateChanged, GoogleAuthProvider, signInWithPopup, signOut,
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-auth.js";
import {
  getFirestore, collection, getDocs, doc, getDoc, setDoc, serverTimestamp,
} from "https://www.gstatic.com/firebasejs/10.12.2/firebase-firestore.js";
import { initGuides, openGuidesFor } from "./guides.js";

const $ = (id) => document.getElementById(id);
const show = (id) => $(id).classList.remove("hidden");
const hide = (id) => $(id).classList.add("hidden");
// Todo dato de Firestore puede haber sido escrito por un cliente. Nunca se
// inserta directo en innerHTML: evita que un nombre o una respuesta convierta
// el panel del padre en una página XSS.
const escapeHtml = (value) => String(value ?? "")
  .replace(/&/g, "&amp;")
  .replace(/</g, "&lt;")
  .replace(/>/g, "&gt;")
  .replace(/"/g, "&quot;")
  .replace(/'/g, "&#39;");

// --- Config (si falta, mostrar instrucciones en vez de romper) ---
let firebaseConfig;
try {
  ({ firebaseConfig } = await import("./firebase-config.js"));
} catch (err) {
  // No ocultar la causa real: ayuda muchísimo a diagnosticar (404 del
  // servidor vs. error de sintaxis en el archivo vs. archivo vacío, etc.)
  console.error("No se pudo cargar dashboard/firebase-config.js:", err);
  show("config-missing");
  throw err;
}

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);
initGuides(app, db);

// Solo estas cuentas de Google pueden ver el panel. Edita esta lista para
// agregar/quitar padres autorizados (además, refuerza esto en firestore.rules).
const ALLOWED_PARENT_EMAILS = [
  "fco.quintanar@gmail.com",
  "anaid.torresu@gmail.com",
];

// La clave PREESCOLAR es el valor guardado en Firestore y se conserva por
// compatibilidad; al usuario se le muestra como "1º de primaria".
const GRADE_LABELS = {
  PREESCOLAR: "1º de primaria",
  PRIMARIA: "Primaria (2º a 6º)",
  SECUNDARIA: "Secundaria",
};
let selectedChild = null;

const todayStr = () => {
  const d = new Date();
  const p = (n) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`;
};

const fmtTime = (ts) =>
  ts?.toDate ? ts.toDate().toLocaleTimeString("es-MX", { hour: "2-digit", minute: "2-digit" }) : "—";
const fmtDateTime = (ts) =>
  ts?.toDate ? ts.toDate().toLocaleString("es-MX", { dateStyle: "medium", timeStyle: "short" }) : "—";

// Estado de las protecciones del kiosco que reporta la tablet en days/{hoy}.health.
// La tablet confirma cada ~15 min con la pantalla encendida; si pasa más de una
// hora sin señal se avisa, pero en ámbar: también ocurre con la tablet apagada.
// Rojo solo cuando la propia tablet dice que algo está desactivado.
const HEALTH_STALE_MS = 60 * 60 * 1000;
function kioskHealth(day) {
  const h = day?.health;
  if (!h?.checkedAt?.toDate) {
    return { level: "warn", text: "⚠️ Sin señal del kiosco hoy (apagada, en modo seguro o Trivium desactivado)" };
  }
  const when = fmtTime(h.checkedAt);
  if (h.armed === false) {
    const issues = (h.issues ?? []).filter((i) => !/administrador/i.test(i));
    return { level: "bad", text: `🚨 Kiosco desactivado (${when}): ${issues.join(" · ") || "revisa la tablet"}` };
  }
  const age = Date.now() - h.checkedAt.toDate().getTime();
  if (age > HEALTH_STALE_MS) {
    return { level: "warn", text: `⚠️ Última señal del kiosco a las ${when}` };
  }
  const admin = h.deviceAdmin === false ? " · sin administrador de dispositivo" : "";
  return { level: "ok", text: `🛡️ Kiosco activo (revisado ${when})${admin}` };
}

// --- Sesión ---
onAuthStateChanged(auth, (user) => {
  if (user && !user.isAnonymous && ALLOWED_PARENT_EMAILS.includes(user.email)) {
    hide("login-view"); show("logout-btn"); showChildren();
    return;
  }
  if (user && !user.isAnonymous) {
    // Cuenta de Google válida pero NO autorizada: fuera.
    $("login-error").textContent =
      `La cuenta ${user.email} no está autorizada para ver este panel.`;
    signOut(auth);
    return;
  }
  hide("children-view"); hide("detail-view"); hide("logout-btn"); show("login-view");
});

$("google-login-btn").addEventListener("click", async () => {
  $("login-error").textContent = "";
  try {
    await signInWithPopup(auth, new GoogleAuthProvider());
  } catch (err) {
    console.error(err);
    $("login-error").textContent =
      "No se pudo iniciar sesión con Google (¿el proveedor 'Google' está habilitado en Firebase Authentication?).";
  }
});

$("logout-btn").addEventListener("click", () => signOut(auth));
$("back-btn").addEventListener("click", () => { hide("detail-view"); show("children-view"); });

// Pestañas del detalle. La elegida se conserva al cambiar de hijo: quien
// revisa las guías de uno suele querer ver enseguida las del siguiente.
const detailTabs = [...document.querySelectorAll('#detail-tabs [role="tab"]')];
const selectTab = (tab) => {
  for (const t of detailTabs) {
    const on = t === tab;
    t.setAttribute("aria-selected", String(on));
    t.tabIndex = on ? 0 : -1;
    $(t.getAttribute("aria-controls")).hidden = !on;
  }
};
detailTabs.forEach((tab, i) => {
  tab.addEventListener("click", () => selectTab(tab));
  // Flechas izquierda/derecha para moverse entre pestañas (patrón WAI-ARIA).
  tab.addEventListener("keydown", (e) => {
    const step = { ArrowRight: 1, ArrowLeft: -1 }[e.key];
    if (!step) return;
    const next = detailTabs[(i + step + detailTabs.length) % detailTabs.length];
    selectTab(next);
    next.focus();
  });
});
$("edit-child-btn").addEventListener("click", () => {
  if (!selectedChild) return;
  $("e-name").value = selectedChild.data.name ?? "";
  $("e-grade").value = selectedChild.data.grade ?? "PRIMARIA";
  $("e-email").value = selectedChild.data.authorizedEmail ?? "";
  $("edit-child-error").textContent = "";
  $("edit-child-form").classList.toggle("hidden");
});
$("e-cancel").addEventListener("click", () => hide("edit-child-form"));
async function sendParentControl(action) {
  if (!selectedChild) return;
  const label = action === "UNLOCK_TODAY" ? "desbloquear la tablet hoy" : "bloquear y reactivar las tareas";
  if (!confirm(`¿Confirmas ${label} para ${selectedChild.data.name}?`)) return;
  const message = $("parent-control-msg");
  message.textContent = "Enviando orden a la tablet…";
  try {
    await setDoc(doc(db, "children", selectedChild.id), {
      parentOverride: { action, date: todayStr(), requestedAt: serverTimestamp() },
      updatedAt: serverTimestamp()
    }, { merge: true });
    message.textContent = action === "UNLOCK_TODAY"
      ? "✓ Desbloqueo enviado para hoy. La tablet lo aplicará al conectarse."
      : "✓ Bloqueo enviado. Las tareas volverán a estar activas al conectarse la tablet.";
  } catch (err) {
    console.error(err); message.textContent = "No se pudo enviar la orden.";
  }
}
$("unlock-child-btn").addEventListener("click", () => sendParentControl("UNLOCK_TODAY"));
$("lock-child-btn").addEventListener("click", () => sendParentControl("LOCK_TODAY"));
// Tras reinstalar Trivium la tablet tiene otra identidad anónima y las reglas
// rechazan su progreso (solo escribe la tablet ligada: deviceUid). Esto deja el
// perfil sin tablet ligada para que la primera que lo abra se ligue de nuevo.
// Solo el padre puede hacerlo (las reglas no dejan a una tablet cambiar el
// deviceUid de un perfil que ya tiene dueño).
$("relink-child-btn").addEventListener("click", async () => {
  if (!selectedChild) return;
  const name = selectedChild.data.name ?? "este perfil";
  if (!confirm(`¿Ligar una tablet nueva a ${name}?\n\nÚsalo solo si reinstalaste Trivium. La primera tablet que abra este perfil quedará ligada y la anterior dejará de poder reportar.`)) return;
  const message = $("parent-control-msg");
  try {
    await setDoc(doc(db, "children", selectedChild.id), {
      deviceUid: "", relinkRequestedAt: serverTimestamp(), updatedAt: serverTimestamp()
    }, { merge: true });
    selectedChild.data = { ...selectedChild.data, deviceUid: "" };
    message.textContent = "Listo: abre Trivium en la tablet (o desbloquéala) y quedará ligada a este perfil.";
  } catch (err) {
    console.error(err);
    message.textContent = "No se pudo liberar el perfil. Revisa tu conexión.";
  }
});
$("archive-child-btn").addEventListener("click", async () => {
  if (!selectedChild) return;
  const name = selectedChild.data.name ?? "este perfil";
  if (!confirm(`¿Eliminar «${name}» del panel? Se ocultará y su correo dejará de poder iniciar sesión. El historial se conserva como respaldo.`)) return;
  try {
    await setDoc(doc(db, "children", selectedChild.id), {
      archived: true, active: false, archivedAt: serverTimestamp(), updatedAt: serverTimestamp()
    }, { merge: true });
    hide("detail-view"); showChildren();
  } catch (err) {
    console.error(err); $("parent-control-msg").textContent = "No se pudo eliminar el perfil.";
  }
});
$("edit-child-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  if (!selectedChild) return;
  const error = $("edit-child-error");
  const email = $("e-email").value.trim().toLowerCase();
  error.textContent = "";
  if (ALLOWED_PARENT_EMAILS.includes(email)) {
    error.textContent = "Usa la cuenta del alumno, no la cuenta de padre/madre.";
    return;
  }
  const button = event.submitter;
  button.disabled = true;
  try {
    await setDoc(doc(db, "children", selectedChild.id), {
      name: $("e-name").value.trim(), grade: $("e-grade").value,
      authorizedEmail: email, updatedAt: serverTimestamp()
    }, { merge: true });
    selectedChild.data = { ...selectedChild.data, name: $("e-name").value.trim(), grade: $("e-grade").value, authorizedEmail: email };
    $("detail-name").textContent = selectedChild.data.name;
    $("detail-sub").textContent = `${GRADE_LABELS[selectedChild.data.grade]} · ${email} · Última actividad: ${fmtDateTime(selectedChild.data.lastSeen)}`;
    hide("edit-child-form");
  } catch (err) {
    console.error(err); error.textContent = "No se pudo guardar. Revisa las reglas de Firestore.";
  } finally { button.disabled = false; }
});

$("toggle-child-form").addEventListener("click", () => {
  $("child-form").classList.toggle("hidden");
  $("child-error").textContent = "";
});
$("c-cancel").addEventListener("click", () => {
  $("child-form").reset(); hide("child-form");
});
$("child-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const name = $("c-name").value.trim();
  const email = $("c-email").value.trim().toLowerCase();
  const error = $("child-error");
  error.textContent = "";
  if (!name || !email) return;
  if (ALLOWED_PARENT_EMAILS.includes(email)) {
    error.textContent = "Usa la cuenta Google del alumno, no una cuenta de padre/madre.";
    return;
  }
  const button = event.submitter;
  button.disabled = true;
  try {
    const id = `child_${Date.now()}`;
    await setDoc(doc(db, "children", id), {
      name, grade: $("c-grade").value, authorizedEmail: email,
      createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
      source: "parent-dashboard"
    });
    $("child-form").reset(); hide("child-form"); showChildren();
  } catch (err) {
    console.error(err); error.textContent = "No se pudo crear el perfil. Revisa las reglas de Firestore.";
  } finally { button.disabled = false; }
});

// --- Vista: tarjetas de los hijos ---
async function showChildren() {
  hide("detail-view"); show("children-view");
  const grid = $("children-grid");
  grid.innerHTML = "<p class='muted'>Cargando…</p>";

  const snap = await getDocs(collection(db, "children"));
  const children = snap.docs.filter((child) => child.data().archived !== true);
  grid.innerHTML = "";
  $("children-empty").style.display = children.length === 0 ? "block" : "none";

  for (const child of children) {
    const c = child.data();
    const day = await getDoc(doc(db, "children", child.id, "days", todayStr()));
    const d = day.exists() ? day.data() : null;

    const unlocked = !!d?.unlockedAt;
    const stat = (s) => (s ? `${s.correct ?? 0}/${s.attempts ?? 0}` : "—");
    const evas = d?.evasions?.count ?? 0;
    const health = kioskHealth(d);
    // Etapa en curso (la tablet la envía cada 5 respuestas). Se marca como
    // atorada al pasar de 3 veces lo que pide la etapa sin aprobarla.
    const stuckChips = ["math", "english"].map((stage) => {
      const p = d?.progress?.[stage];
      if (!p || d?.[stage] || !p.attempts) return "";
      const label = stage === "math" ? "Mate" : "Inglés";
      const pct = Math.round((p.correct / p.attempts) * 100);
      // Mate pide al menos 20 respuestas: se marca como atorada a partir de 60.
      const stuck = p.attempts >= Math.max(60, 3 * (p.window || 20));
      const text = stuck
        ? `⚠️ ${label}: ${p.attempts} respuestas sin aprobar · ${pct}% aciertos · últimas ${p.recentHits}/${p.window}`
        : `${label} en curso: ${p.attempts} respuestas · últimas ${p.recentHits}/${p.window}`;
      return `<span class="chip${stuck ? " bad" : ""}">${escapeHtml(text)}</span>`;
    }).join("");
    // En 1º de primaria la tercera etapa es spelling de la B, no lectura.
    const third = c.grade === "PREESCOLAR"
      ? `Spelling: ${stat(d?.spelling)}`
      : `Lectura: ${d?.reading ? (d.reading.score ?? d.reading.correct ?? 0) : "—"}`;

    const el = document.createElement("div");
    el.className = "card child-card";
    el.innerHTML = `
      <h3>${escapeHtml(c.name ?? child.id)}</h3>
      <div class="grade">${escapeHtml(GRADE_LABELS[c.grade] ?? c.grade ?? "")}</div>
      <div class="status ${unlocked ? "unlocked" : "locked"}">
        ${unlocked ? `🔓 Desbloqueada hoy a las ${escapeHtml(fmtTime(d.unlockedAt))}` : "🔒 Tareas pendientes hoy"}
      </div>
      <div class="health ${health.level}">${escapeHtml(health.text)}</div>
      <div class="chips">
        <span class="chip">Mate: ${escapeHtml(stat(d?.math))}</span>
        <span class="chip">Inglés: ${escapeHtml(stat(d?.english))}</span>
        <span class="chip">${escapeHtml(third)}</span>
        <span class="chip">${escapeHtml(evas > 0 ? `⚠️ ${evas} intentos de salir` : "Sin evasiones")}</span>
        ${stuckChips}
      </div>
      <div class="lastseen">Última actividad: ${escapeHtml(fmtDateTime(c.lastSeen))}</div>
      <div class="lastseen">Cuenta autorizada: ${escapeHtml(c.authorizedEmail ?? "Pendiente de configurar")}</div>
    `;
    el.addEventListener("click", () => showDetail(child.id, c));
    grid.appendChild(el);
  }
}

// --- Vista: historial de un hijo (últimos 14 días) ---
async function showDetail(childId, c) {
  selectedChild = { id: childId, data: { ...c } };
  hide("children-view"); show("detail-view");
  hide("edit-child-form");
  openGuidesFor(childId, c.name ?? childId);
  $("detail-name").textContent = c.name ?? childId;
  $("detail-sub").textContent =
    `${GRADE_LABELS[c.grade] ?? ""} · ${c.authorizedEmail ?? "Sin correo autorizado"} · Última actividad: ${fmtDateTime(c.lastSeen)}`;
  const control = c.parentOverride;
  $("parent-control-msg").textContent = control?.date === todayStr()
    ? (control.action === "UNLOCK_TODAY" ? "Estado enviado: desbloqueado por padre hoy." : "Estado enviado: tareas bloqueadas por padre hoy.")
    : "Control remoto: sin orden activa para hoy.";

  // Antes de los días: si el hijo aún no tiene ninguno, la función sale
  // temprano y estas pestañas se quedaban con los datos del hijo anterior.
  renderLearningInsight(childId);
  renderSessions(childId);

  const body = $("days-body");
  body.innerHTML = "<tr><td colspan='6' class='muted'>Cargando…</td></tr>";

  // Sin orderBy/limit en la consulta (evita depender de un índice compuesto
  // de Firestore); con ~365 días/año como mucho, ordenar en el navegador es
  // instantáneo. Los IDs de documento son "yyyy-MM-dd", ordenan bien como texto.
  const snap = await getDocs(collection(db, "children", childId, "days"));
  body.innerHTML = "";
  if (snap.empty) {
    body.innerHTML = "<tr><td colspan='6' class='muted'>Sin registros todavía.</td></tr>";
    return;
  }

  const days = [...snap.docs].sort((a, b) => (a.id < b.id ? 1 : -1)).slice(0, 14);

  for (const day of days) {
    const d = day.data();
    const stat = (s) => (s ? `${s.correct ?? 0}/${s.attempts ?? 0}` : "—");
    // Los días de 1º de primaria traen spelling en lugar de lectura.
    const reading = d.spelling
      ? `Spelling ${stat(d.spelling)}`
      : d.reading ? `${d.reading.score ?? d.reading.correct ?? 0}` : "—";
    const evas = d.evasions?.count ?? 0;
    const tr = document.createElement("tr");
    tr.innerHTML = `
      <td>${escapeHtml(day.id)}</td>
      <td>${escapeHtml(stat(d.math))}</td>
      <td>${escapeHtml(stat(d.english))}</td>
      <td>${escapeHtml(reading)}</td>
      <td class="${d.unlockedAt ? "ok" : "bad"}">${escapeHtml(d.unlockedAt ? fmtTime(d.unlockedAt) : "No desbloqueó")}</td>
      <td class="${evas > 0 ? "warn" : ""}">${escapeHtml(evas > 0 ? `⚠️ ${evas}` : "0")}</td>
    `;
    body.appendChild(tr);
  }
}

function skillLabel(id) {
  return String(id)
    .replace(/^sec1\./, "")
    .replace(/[._]/g, " ")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

async function renderLearningInsight(childId) {
  const box = $("learning-insight");
  try {
    const snap = await getDocs(collection(db, "children", childId, "skills"));
    const practiced = snap.docs.map((d) => ({ id: d.id, ...d.data() }))
      .filter((s) => (s.practices ?? 0) > 0)
      .sort((a, b) => (a.accuracy ?? 0) - (b.accuracy ?? 0));
    if (!practiced.length) {
      box.textContent = "Aún no hay suficientes resultados por habilidad. Trivium empezará a detectar fortalezas y refuerzos conforme practique.";
      return;
    }
    const weak = practiced[0];
    const strong = practiced[practiced.length - 1];
    const weakPct = Math.round((weak.accuracy ?? 0) * 100);
    const strongPct = Math.round((strong.accuracy ?? 0) * 100);
    const action = weakPct < 60
      ? "Conviene practicarlo pronto con ejemplos, ayuda y formatos más visuales."
      : weakPct < 80
        ? "Está en progreso: Trivium debe repetirlo de forma variada antes de espaciarlo."
        : "Va bien: puede espaciarse y presentarse en problemas de aplicación.";
    box.textContent = `Prioridad actual: ${skillLabel(weak.id)} (${weakPct}%). Fortaleza: ${skillLabel(strong.id)} (${strongPct}%). ${action}`;
  } catch (err) {
    console.error(err);
    box.textContent = "No se pudo cargar la memoria de aprendizaje.";
  }
}

async function renderSessions(childId) {
  const box = $("sessions-list");
  box.innerHTML = "<p class='muted' style='font-size:13px'>Cargando…</p>";
  try {
    const days = await getDocs(collection(db, "children", childId, "days"));
    const sessions = [];
    for (const day of days.docs) {
      const nested = await getDocs(collection(db, "children", childId, "days", day.id, "sessions"));
      nested.forEach((s) => sessions.push({ id: s.id, day: day.id, ...s.data() }));
    }
    sessions.sort((a, b) => (b.id > a.id ? 1 : -1));
    box.innerHTML = "";
    if (!sessions.length) {
      box.innerHTML = "<p class='muted' style='font-size:13px'>Aún no hay sesiones terminadas.</p>";
      return;
    }
    sessions.slice(0, 8).forEach((session) => {
      const details = document.createElement("details");
      details.className = "guide";
      const summary = document.createElement("summary");
      const pct = Math.round((session.accuracy ?? 0) * 100);
      summary.textContent = `${session.day} · ${session.stage} · ${session.correct ?? 0}/${session.attempts ?? 0} correctas (${pct}%)`;
      details.appendChild(summary);
      (session.exercises ?? []).forEach((exercise, i) => {
        const row = document.createElement("div");
        row.style.cssText = "border-top:1px solid var(--border); margin-top:10px; padding-top:10px; font-size:13px";
        const question = document.createElement("div"); question.textContent = `${i + 1}. ${exercise.question}`;
        const answer = document.createElement("div"); answer.textContent = `${exercise.correct ? "✓" : "✗"} Eligió: ${exercise.selected} · Correcta: ${exercise.answer}`;
        const explanation = document.createElement("div"); explanation.className = "muted"; explanation.textContent = exercise.explanation || "";
        row.append(question, answer, explanation); details.appendChild(row);
      });
      box.appendChild(details);
    });
  } catch (err) {
    console.error(err);
    box.innerHTML = "<p class='muted' style='font-size:13px'>No se pudieron cargar las sesiones.</p>";
  }
}
