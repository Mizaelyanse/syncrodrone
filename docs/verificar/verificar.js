"use strict";
const URL_ = "https://yjfevmsyyynwodtalkfg.supabase.co";
const CHAVE = "sb_publishable_ugVCtLSr64FPNosUqrPIcQ_hrxFAxW0"; // pública: a função só responde se o selo existe e está íntegro
const $ = (s) => document.querySelector(s);
const esc = (t) => String(t ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
const dataHora = (ms) => new Date(Number(ms)).toLocaleString("pt-BR", { dateStyle: "short", timeStyle: "short" });
const pl = (n, um, varios) => `${n} ${n === 1 ? um : varios}`;

async function conferir() {
  const codigo = $("#codigo").value.trim().toUpperCase();
  const r = $("#resultado");
  if (!/^[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}$/.test(codigo)) { r.innerHTML = '<div class="res neutro">Digite o código como está no PDF, por exemplo A4D9-530F-BD8F.</div>'; return; }
  r.innerHTML = '<div class="res neutro">Conferindo…</div>';
  try {
    const resp = await fetch(URL_ + "/rest/v1/rpc/verificar_selo", { method: "POST", headers: { apikey: CHAVE, Authorization: "Bearer " + CHAVE, "Content-Type": "application/json" }, body: JSON.stringify({ p_codigo: codigo }) });
    if (!resp.ok) throw new Error();
    const s = await resp.json();
    if (!s) { r.innerHTML = '<div class="res ruim"><h2>Selo não encontrado</h2>Este código não foi emitido pela SYNCRONAG. O documento não é autêntico ou o código foi digitado errado.</div>'; return; }
    const dados = `<div class="kv"><div>Empresa</div><div>${esc(s.empresa)}</div><div>Período</div><div>${Number(s.de) > 0 ? dataHora(s.de) : "desde o início"} a ${dataHora(s.ate)}</div>
      <div>Registros</div><div>${pl(Number(s.qtd), "registro", "registros")}</div><div>Emitido em</div><div>${dataHora(s.gerado_em)}</div><div>Emitido por</div><div>${esc(s.gerado_por)} · Suporte SYNCRONAG</div>
      <div>SHA-256</div><div class="hash">${esc(s.hash)}</div></div>`;
    r.innerHTML = s.integro
      ? `<div class="res ok"><h2>✓ Autêntica e íntegra</h2>Esta auditoria foi emitida pelo Suporte SYNCRONAG e os registros continuam exatamente iguais aos da emissão.${dados}</div>`
      : `<div class="res ruim"><h2>Atenção: registros diferentes</h2>O selo é autêntico, mas os registros do período não batem mais com os da emissão (hoje: ${pl(Number(s.qtd_atual), "registro", "registros")}). Fale com o Suporte SYNCRONAG.${dados}</div>`;
  } catch { r.innerHTML = '<div class="res ruim">Sem conexão com o servidor. Tente de novo.</div>'; }
}
$("#conferir").onclick = conferir;
$("#codigo").onkeydown = (e) => { if (e.key === "Enter") conferir(); };
const c = new URLSearchParams(location.search).get("c");
if (c) { $("#codigo").value = c; conferir(); }
